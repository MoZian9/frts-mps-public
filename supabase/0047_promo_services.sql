-- 1.1.1: a code can cover all services or only the ones the studio picks.

alter table frts_promo_codes add column if not exists services text[];

CREATE OR REPLACE FUNCTION public.frts_admin_promo_save(p_token text, p_promo jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare a frts_admins; c frts_promo_codes; v_id uuid;
begin
    a := _frts_admin(p_token);
    v_id := nullif(btrim(coalesce(p_promo->>'id', '')), '')::uuid;
    if coalesce(btrim(p_promo->>'code'), '') = '' then raise exception 'code_required'; end if;
    if v_id is null then
        insert into frts_promo_codes (code, pct, max_customers, uses_per_customer, expires_at, active, services)
        values (upper(btrim(p_promo->>'code')), (p_promo->>'pct')::int,
                coalesce((p_promo->>'max_customers')::int, 0),
                coalesce((p_promo->>'uses_per_customer')::int, 1),
                nullif(btrim(coalesce(p_promo->>'expires_at', '')), '')::date,
                coalesce((p_promo->>'active')::boolean, true),
                (select array_agg(x) from jsonb_array_elements_text(coalesce(p_promo->'services', '[]'::jsonb)) x))
        returning * into c;
    else
        update frts_promo_codes set
            code = upper(btrim(p_promo->>'code')),
            pct = coalesce((p_promo->>'pct')::int, pct),
            max_customers = coalesce((p_promo->>'max_customers')::int, max_customers),
            uses_per_customer = coalesce((p_promo->>'uses_per_customer')::int, uses_per_customer),
            expires_at = coalesce(nullif(btrim(coalesce(p_promo->>'expires_at', '')), '')::date, expires_at),
            active = coalesce((p_promo->>'active')::boolean, active),
            services = coalesce((select array_agg(x) from jsonb_array_elements_text(coalesce(p_promo->'services', '[]'::jsonb)) x), services)
        where id = v_id returning * into c;
        if c.id is null then raise exception 'not_found'; end if;
    end if;
    return jsonb_build_object('ok', true, 'id', c.id);
end $function$
;

CREATE OR REPLACE FUNCTION public.frts_admin_promos(p_token text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', c.id, 'code', c.code, 'pct', c.pct, 'max_customers', c.max_customers,
        'uses_per_customer', c.uses_per_customer, 'expires_at', c.expires_at, 'active', c.active,
        'services', coalesce(to_jsonb(c.services), '[]'::jsonb),
        'taken', (select count(*) from frts_customer_codes cc where cc.code_id = c.id),
        'used', (select count(*) from frts_promo_uses u where u.code_id = c.id))
        order by c.created_at desc) from frts_promo_codes c), '[]'::jsonb);
end $function$
;

CREATE OR REPLACE FUNCTION public.frts_admin_transfer_send(p_token text, p_device_id uuid, p_service text, p_total integer, p_requested integer, p_note text DEFAULT NULL::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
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
        -- A code can be limited to some services: off the ones it does not cover.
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

    return jsonb_build_object('ok', true, 'id', n.id, 'discount', v_disc, 'pay', v_pay, 'pct', v_pct,
        'covered', (c.id is not null and v_pct > 0));
end $function$
;
