-- 1.1.1: promo codes on the account, payment notices, and transfers proved by the customer.

create table if not exists frts_promo_codes (
    id uuid primary key default gen_random_uuid(),
    code text not null unique,
    pct int not null check (pct between 1 and 100),
    max_customers int not null default 0,          -- 0 = no limit
    uses_per_customer int not null default 1,
    expires_at date,
    active boolean not null default true,
    created_at timestamptz not null default now()
);

create table if not exists frts_customer_codes (
    id uuid primary key default gen_random_uuid(),
    account_id uuid not null,
    code_id uuid not null references frts_promo_codes(id) on delete cascade,
    activated_at timestamptz not null default now(),
    unique (account_id, code_id)
);

-- One row per notice that spent a use: the unique notice_id is what makes a
-- second «تم» from another device a no-op instead of a second spend.
create table if not exists frts_promo_uses (
    id uuid primary key default gen_random_uuid(),
    code_id uuid not null references frts_promo_codes(id) on delete cascade,
    account_id uuid not null,
    notice_id uuid not null unique,
    used_at timestamptz not null default now()
);

alter table frts_notices add column if not exists kind text not null default 'notice';
alter table frts_notices add column if not exists service text;
alter table frts_notices add column if not exists amount_total int;
alter table frts_notices add column if not exists amount_requested int;
alter table frts_notices add column if not exists code_id uuid references frts_promo_codes(id) on delete set null;
alter table frts_notices add column if not exists discount int not null default 0;
alter table frts_notices add column if not exists pay_amount int;
alter table frts_notices add column if not exists screenshot_path text;
alter table frts_notices add column if not exists confirmed_at timestamptz;
alter table frts_notices add column if not exists read_at timestamptz;
alter table frts_notices add column if not exists hidden_for_device boolean not null default false;

-- ---------------------------------------------------------------- promo, client side
create or replace function frts_promo_activate(p_key text, p_code text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; c frts_promo_codes; v_acct uuid; n int;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    select * into c from frts_promo_codes where upper(btrim(code)) = upper(btrim(coalesce(p_code, ''))) and active;
    if c.id is null then raise exception 'code_wrong'; end if;
    if c.expires_at is not null and c.expires_at < current_date then raise exception 'code_expired'; end if;
    if c.max_customers > 0 then
        select count(*) into n from frts_customer_codes where code_id = c.id;
        if n >= c.max_customers and not exists (select 1 from frts_customer_codes
                                                where code_id = c.id and account_id = v_acct) then
            raise exception 'code_full';
        end if;
    end if;
    insert into frts_customer_codes (account_id, code_id) values (v_acct, c.id)
        on conflict (account_id, code_id) do nothing;
    return jsonb_build_object('ok', true, 'code', c.code, 'pct', c.pct,
        'uses_left', greatest(c.uses_per_customer - (select count(*) from frts_promo_uses u
                                                     where u.code_id = c.id and u.account_id = v_acct), 0),
        'expires_at', c.expires_at);
end $$;

create or replace function frts_promo_my(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid; r jsonb;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    select jsonb_build_object('code', c.code, 'pct', c.pct,
               'uses_left', greatest(c.uses_per_customer - (select count(*) from frts_promo_uses u
                                                            where u.code_id = c.id and u.account_id = v_acct), 0),
               'expires_at', c.expires_at)
      into r
      from frts_customer_codes cc join frts_promo_codes c on c.id = cc.code_id
     where cc.account_id = v_acct and c.active
       and (c.expires_at is null or c.expires_at >= current_date)
     order by cc.activated_at desc limit 1;
    return coalesce(r, '{}'::jsonb);
end $$;

create or replace function frts_promo_clear(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    delete from frts_customer_codes where account_id = coalesce(d.account_id, d.id);
    return jsonb_build_object('ok', true);
end $$;

-- ---------------------------------------------------------------- promo, admin side
create or replace function frts_admin_promos(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', c.id, 'code', c.code, 'pct', c.pct, 'max_customers', c.max_customers,
        'uses_per_customer', c.uses_per_customer, 'expires_at', c.expires_at, 'active', c.active,
        'taken', (select count(*) from frts_customer_codes cc where cc.code_id = c.id),
        'used', (select count(*) from frts_promo_uses u where u.code_id = c.id))
        order by c.created_at desc) from frts_promo_codes c), '[]'::jsonb);
end $$;

create or replace function frts_admin_promo_save(p_token text, p_promo jsonb)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; c frts_promo_codes; v_id uuid;
begin
    a := _frts_admin(p_token);
    v_id := nullif(btrim(coalesce(p_promo->>'id', '')), '')::uuid;
    if coalesce(btrim(p_promo->>'code'), '') = '' then raise exception 'code_required'; end if;
    if v_id is null then
        insert into frts_promo_codes (code, pct, max_customers, uses_per_customer, expires_at, active)
        values (upper(btrim(p_promo->>'code')), (p_promo->>'pct')::int,
                coalesce((p_promo->>'max_customers')::int, 0),
                coalesce((p_promo->>'uses_per_customer')::int, 1),
                nullif(btrim(coalesce(p_promo->>'expires_at', '')), '')::date,
                coalesce((p_promo->>'active')::boolean, true))
        returning * into c;
    else
        update frts_promo_codes set
            code = upper(btrim(p_promo->>'code')),
            pct = coalesce((p_promo->>'pct')::int, pct),
            max_customers = coalesce((p_promo->>'max_customers')::int, max_customers),
            uses_per_customer = coalesce((p_promo->>'uses_per_customer')::int, uses_per_customer),
            expires_at = coalesce(nullif(btrim(coalesce(p_promo->>'expires_at', '')), '')::date, expires_at),
            active = coalesce((p_promo->>'active')::boolean, active)
        where id = v_id returning * into c;
        if c.id is null then raise exception 'not_found'; end if;
    end if;
    return jsonb_build_object('ok', true, 'id', c.id);
end $$;

create or replace function frts_admin_promo_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    delete from frts_promo_codes where id = p_id;
    return jsonb_build_object('ok', true);
end $$;

-- ---------------------------------------------------------------- the payment notice
create or replace function frts_admin_transfer_send(p_token text, p_device_id uuid, p_service text,
                                                    p_total int, p_requested int, p_note text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare
    a frts_admins; d frts_devices; v_acct uuid; c frts_promo_codes; v_used int; v_pct int := 0;
    v_disc int := 0; v_pay int; n frts_notices; v_title text;
begin
    a := _frts_admin(p_token);
    select * into d from frts_devices where id = p_device_id;
    if d.id is null then raise exception 'unknown_device'; end if;
    if coalesce(p_requested, 0) <= 0 then raise exception 'amount_required'; end if;
    if coalesce(p_total, 0) < p_requested then raise exception 'amount_over_total'; end if;
    v_acct := coalesce(d.account_id, d.id);

    -- The customer's activated code, if it still has a use left today.
    select c2.* into c
      from frts_customer_codes cc join frts_promo_codes c2 on c2.id = cc.code_id
     where cc.account_id = v_acct and c2.active
       and (c2.expires_at is null or c2.expires_at >= current_date)
     order by cc.activated_at desc limit 1;
    if c.id is not null then
        select count(*) into v_used from frts_promo_uses u where u.code_id = c.id and u.account_id = v_acct;
        if v_used < c.uses_per_customer then v_pct := c.pct; end if;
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

    return jsonb_build_object('ok', true, 'id', n.id, 'discount', v_disc, 'pay', v_pay, 'pct', v_pct);
end $$;

create or replace function frts_admin_notice_edit(p_token text, p_id uuid, p_title text, p_body text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    update frts_notices set title = coalesce(nullif(btrim(coalesce(p_title,'')),''), title),
                            body  = coalesce(nullif(btrim(coalesce(p_body,'')),''), body)
     where id = p_id and confirmed_at is null;
    return jsonb_build_object('ok', true);
end $$;

create or replace function frts_admin_notice_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    delete from frts_notices where id = p_id and confirmed_at is null;
    return jsonb_build_object('ok', true);
end $$;

-- ---------------------------------------------------------------- the customer answers it
create or replace function frts_client_notices(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', n.id, 'title', n.title, 'body', n.body, 'kind', n.kind, 'service', n.service,
        'amount_total', n.amount_total, 'amount_requested', n.amount_requested,
        'discount', n.discount, 'pay_amount', n.pay_amount, 'confirmed_at', n.confirmed_at,
        'created_at', n.created_at, 'read_at', n.read_at, 'hidden', n.hidden_for_device)
        order by n.created_at desc)
        from frts_notices n
        where n.target = 'all' or n.device_id in (select dv.id from frts_devices dv
              where coalesce(dv.account_id, dv.id) = v_acct)), '[]'::jsonb);
end $$;

create or replace function frts_client_notice_confirm(p_key text, p_notice_id uuid, p_shot text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid; n frts_notices; v_used int;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    select * into n from frts_notices where id = p_notice_id for update;
    if n.id is null then raise exception 'not_found'; end if;
    if n.device_id is not null and n.device_id not in (select dv.id from frts_devices dv
            where coalesce(dv.account_id, dv.id) = v_acct) then raise exception 'not_yours'; end if;
    -- Already answered: the second «تم» from another device changes nothing.
    if n.confirmed_at is not null then
        return jsonb_build_object('ok', true, 'already', true);
    end if;
    if coalesce(n.pay_amount, 0) > 0 and coalesce(btrim(coalesce(p_shot, '')), '') = '' then
        raise exception 'shot_required';
    end if;
    -- The use is spent here, once, and only if the notice carried the code.
    if n.code_id is not null then
        select count(*) into v_used from frts_promo_uses u
         where u.code_id = n.code_id and u.account_id = v_acct;
        if v_used < (select uses_per_customer from frts_promo_codes where id = n.code_id) then
            insert into frts_promo_uses (code_id, account_id, notice_id)
            values (n.code_id, v_acct, n.id) on conflict (notice_id) do nothing;
        else
            -- The code was already spent on an earlier notice: this one is paid
            -- in full, and the customer is told so rather than quietly charged.
            update frts_notices
               set discount = 0, pay_amount = amount_requested,
                   title = 'مطلوب تحويل ' || amount_requested || ' ج.م',
                   body = coalesce(body, '') || E'\n' || 'كود الخصم استُخدم قبل كده، فالمبلغ ده بدون خصم.'
             where id = n.id
            returning * into n;
            if coalesce(n.pay_amount, 0) > 0 and coalesce(btrim(coalesce(p_shot, '')), '') = '' then
                raise exception 'shot_required';
            end if;
            update frts_notices set confirmed_at = now(),
                   screenshot_path = nullif(btrim(coalesce(p_shot, '')), '') where id = n.id;
            return jsonb_build_object('ok', true, 'already', false, 'discount_withdrawn', true,
                                      'pay', n.pay_amount);
        end if;
    end if;
    update frts_notices set confirmed_at = now(), screenshot_path = nullif(btrim(coalesce(p_shot, '')), '')
     where id = n.id;
    return jsonb_build_object('ok', true, 'already', false);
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
        'confirmed_at', n.confirmed_at, 'created_at', n.created_at)
        order by n.created_at desc)
        from frts_notices n left join frts_devices dv on dv.id = n.device_id
        where n.kind = 'payment'), '[]'::jsonb);
end $$;

grant execute on function frts_promo_activate(text, text) to anon, authenticated;
grant execute on function frts_promo_my(text) to anon, authenticated;
grant execute on function frts_promo_clear(text) to anon, authenticated;
grant execute on function frts_admin_promos(text) to anon, authenticated;
grant execute on function frts_admin_promo_save(text, jsonb) to anon, authenticated;
grant execute on function frts_admin_promo_delete(text, uuid) to anon, authenticated;
grant execute on function frts_admin_transfer_send(text, uuid, text, int, int, text) to anon, authenticated;
grant execute on function frts_admin_notice_edit(text, uuid, text, text) to anon, authenticated;
grant execute on function frts_admin_notice_delete(text, uuid) to anon, authenticated;
grant execute on function frts_client_notices(text) to anon, authenticated;
grant execute on function frts_client_notice_confirm(text, uuid, text) to anon, authenticated;
grant execute on function frts_admin_transfers(text) to anon, authenticated;
