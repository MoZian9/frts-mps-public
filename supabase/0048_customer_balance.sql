-- 1.1.1: what a customer still owes, kept on the customer.

create table if not exists frts_balances (
    account_id uuid primary key,
    owed int not null default 0,
    updated_at timestamptz not null default now()
);

create or replace function frts_admin_transfer_send(p_token text, p_device_id uuid, p_service text,
                                                    p_total int, p_requested int, p_note text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare
    a frts_admins; d frts_devices; v_acct uuid; c frts_promo_codes; v_used int; v_pct int := 0;
    v_disc int := 0; v_pay int; n frts_notices; v_title text; v_owed int;
begin
    a := _frts_admin(p_token);
    select * into d from frts_devices where id = p_device_id;
    if d.id is null then raise exception 'unknown_device'; end if;
    if coalesce(p_requested, 0) <= 0 then raise exception 'amount_required'; end if;
    if coalesce(p_total, 0) < p_requested then raise exception 'amount_over_total'; end if;
    v_acct := coalesce(d.account_id, d.id);

    select c2.* into c
      from frts_customer_codes cc join frts_promo_codes c2 on c2.id = cc.code_id
     where cc.account_id = v_acct and c2.active
       and (c2.expires_at is null or c2.expires_at >= current_date)
     order by cc.activated_at desc limit 1;
    if c.id is not null then
        select count(*) into v_used from frts_promo_uses u where u.code_id = c.id and u.account_id = v_acct;
        if v_used < c.uses_per_customer
           and (c.services is null or coalesce(array_length(c.services, 1), 0) = 0
                or coalesce(btrim(p_service), '') = any (c.services)) then
            v_pct := c.pct;
        end if;
    end if;
    v_disc := round(p_requested * v_pct / 100.0);
    v_pay := greatest(p_requested - v_disc, 0);
    v_title := 'مطلوب تحويل ' || v_pay || ' ج.م';

    insert into frts_notices (title, body, target, device_id, admin_id, reached, kind, service,
                              amount_total, amount_requested, code_id, discount, pay_amount)
    values (v_title, coalesce(nullif(btrim(coalesce(p_note, '')), ''), 'حوّل المبلغ على رقم الاستوديو وارفع صورة التحويل.'),
            'device', d.id, a.id, 1, 'payment', nullif(btrim(coalesce(p_service, '')), ''),
            p_total, p_requested, case when v_pct > 0 then c.id else null end, v_disc, v_pay)
    returning * into n;

    select coalesce(owed, 0) into v_owed from frts_balances where account_id = v_acct;
    return jsonb_build_object('ok', true, 'id', n.id, 'discount', v_disc, 'pay', v_pay, 'pct', v_pct,
        'covered', (c.id is not null and v_pct > 0), 'owed_now', coalesce(v_owed, 0),
        'remaining_after', greatest(p_total - v_pay, 0));
end $$;

create or replace function frts_client_notice_confirm(p_key text, p_notice_id uuid, p_shot text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid; n frts_notices; v_used int; v_paid int; v_owed int;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    select * into n from frts_notices where id = p_notice_id for update;
    if n.id is null then raise exception 'not_found'; end if;
    if n.device_id is not null and n.device_id not in (select dv.id from frts_devices dv
            where coalesce(dv.account_id, dv.id) = v_acct) then raise exception 'not_yours'; end if;
    if n.confirmed_at is not null then
        return jsonb_build_object('ok', true, 'already', true);
    end if;
    if coalesce(n.pay_amount, 0) > 0 and coalesce(btrim(coalesce(p_shot, '')), '') = '' then
        raise exception 'shot_required';
    end if;
    if n.code_id is not null then
        select count(*) into v_used from frts_promo_uses u
         where u.code_id = n.code_id and u.account_id = v_acct;
        if v_used < (select uses_per_customer from frts_promo_codes where id = n.code_id) then
            insert into frts_promo_uses (code_id, account_id, notice_id)
            values (n.code_id, v_acct, n.id) on conflict (notice_id) do nothing;
        else
            update frts_notices
               set discount = 0, pay_amount = amount_requested,
                   title = 'مطلوب تحويل ' || amount_requested || ' ج.م',
                   body = coalesce(body, '') || E'\n' || 'كود الخصم استُخدم قبل كده، فالمبلغ ده بدون خصم.'
             where id = n.id
            returning * into n;
            if coalesce(n.pay_amount, 0) > 0 and coalesce(btrim(coalesce(p_shot, '')), '') = '' then
                raise exception 'shot_required';
            end if;
        end if;
    end if;

    update frts_notices set confirmed_at = now(), screenshot_path = nullif(btrim(coalesce(p_shot, '')), '')
     where id = n.id;

    -- What is still owed, on the customer: the full amount of the work minus
    -- everything he has actually paid and had confirmed.
    select coalesce(sum(pay_amount), 0) into v_paid
      from frts_notices
     where kind = 'payment' and confirmed_at is not null
       and (device_id in (select dv.id from frts_devices dv where coalesce(dv.account_id, dv.id) = v_acct)
            or target = 'all' and device_id is null and false);
    v_owed := greatest(coalesce(n.amount_total, 0) - v_paid, 0);
    insert into frts_balances (account_id, owed, updated_at) values (v_acct, v_owed, now())
        on conflict (account_id) do update set owed = excluded.owed, updated_at = now();

    return jsonb_build_object('ok', true, 'already', false, 'owed', v_owed);
end $$;

create or replace function frts_balance_my(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v int;
begin
    d := _frts_device(p_key, null);
    select coalesce(owed, 0) into v from frts_balances where account_id = coalesce(d.account_id, d.id);
    return jsonb_build_object('owed', coalesce(v, 0));
end $$;

create or replace function frts_admin_transfers(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', n.id, 'name', coalesce(nullif(btrim(coalesce(dv.name,'')),''), dv.phone, left(dv.device_key,8)),
        'service', n.service, 'total', n.amount_total, 'requested', n.amount_requested,
        'discount', n.discount, 'pay', n.pay_amount, 'screenshot', n.screenshot_path,
        'confirmed_at', n.confirmed_at, 'created_at', n.created_at,
        'owed', coalesce((select b.owed from frts_balances b
                          where b.account_id = coalesce(dv.account_id, dv.id)), 0))
        order by n.created_at desc)
        from frts_notices n left join frts_devices dv on dv.id = n.device_id
        where n.kind = 'payment'), '[]'::jsonb);
end $$;

grant execute on function frts_balance_my(text) to anon, authenticated;
