-- 1.2: what the admin screens need to show, and nothing more than the studio sees.

-- The notices list is also the record of payment requests: the studio has to see
-- which one is still waiting, what the customer owes on it, and the receipt he
-- uploaded. Editing and deleting are only allowed before «تم», which the
-- functions already enforce; the screen needs the flag to know when to hide them.
create or replace function frts_admin_notices(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', n.id, 'title', n.title, 'body', n.body, 'target', n.target,
        'reached', n.reached, 'created_at', n.created_at, 'kind', n.kind,
        'service', n.service, 'total', n.amount_total, 'requested', n.amount_requested,
        'discount', n.discount, 'pay', n.pay_amount, 'screenshot', n.screenshot_path,
        'confirmed_at', n.confirmed_at, 'device_id', n.device_id,
        'device_name', coalesce((select coalesce(nullif(btrim(coalesce(x.name, '')), ''), x.phone, left(x.device_key, 8))
                                 from frts_devices x where x.id = n.device_id), ''))
        order by n.created_at desc)
        from (select * from frts_notices order by created_at desc limit 60) n), '[]'::jsonb);
end $$;

-- A transfer row needs the customer it belongs to, so the screen can open his
-- balance and the receipt from the same card, and the code it was discounted by.
create or replace function frts_admin_transfers(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', n.id, 'device_id', dv.id,
        'name', coalesce(nullif(btrim(coalesce(dv.name,'')),''), dv.phone, left(dv.device_key,8)),
        'service', n.service, 'total', n.amount_total, 'requested', n.amount_requested,
        'discount', n.discount, 'pay', n.pay_amount, 'screenshot', n.screenshot_path,
        'confirmed_at', n.confirmed_at, 'created_at', n.created_at,
        'code', coalesce((select c.code from frts_promo_codes c where c.id = n.code_id), ''),
        'owed', coalesce((select b.owed from frts_balances b
                          where b.account_id = coalesce(dv.account_id, dv.id)), 0))
        order by n.created_at desc)
        from frts_notices n left join frts_devices dv on dv.id = n.device_id
        where n.kind = 'payment'), '[]'::jsonb);
end $$;

-- The customer row carries the code he activated and what it still covers, so the
-- transfer form can say «معاه ZIEN10 — 10% · فاضل 2» before anything is sent.
create or replace function frts_admin_clients(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'device_id', d.id,
        'name', coalesce(nullif(btrim(coalesce(d.name, '')), ''), c.c_name, ''),
        'phone', coalesce(nullif(btrim(coalesce(d.phone, '')), ''), c.c_phone, ''),
        'key', left(d.device_key, 8),
        'created_at', d.created_at, 'last_seen_at', d.last_seen_at, 'blocked', d.blocked,
        'owed', coalesce((select b.owed from frts_balances b
                          where b.account_id = coalesce(d.account_id, d.id)), 0),
        'promo', (select jsonb_build_object(
                     'code', pc.code, 'pct', pc.pct,
                     'uses_left', greatest(pc.uses_per_customer -
                        (select count(*) from frts_promo_uses u
                          where u.code_id = pc.id and u.account_id = coalesce(d.account_id, d.id)), 0),
                     'services', coalesce(to_jsonb(pc.services), '[]'::jsonb),
                     'expires_at', pc.expires_at)
                    from frts_customer_codes cc join frts_promo_codes pc on pc.id = cc.code_id
                   where cc.account_id = coalesce(d.account_id, d.id) and pc.active
                     and (pc.expires_at is null or pc.expires_at >= current_date)
                   order by cc.activated_at desc limit 1),
        'orders', (select count(*) from frts_orders o where o.device_id = d.id),
        'purchases', (select count(*) from frts_purchases p where p.device_id = d.id))
        order by d.last_seen_at desc)
        from frts_devices d
        left join lateral _frts_contact(d.id) c on true), '[]'::jsonb);
end $$;

grant execute on function frts_admin_notices(text) to anon, authenticated;
grant execute on function frts_admin_transfers(text) to anon, authenticated;
grant execute on function frts_admin_clients(text) to anon, authenticated;
