-- 0012: a client has a name as well as a number, each saved on its own, and the
-- name is what the admin sees.

alter table frts_devices add column if not exists name text;

create or replace function frts_client_profile(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return jsonb_build_object(
        'name', coalesce(d.name, ''),
        'phone', coalesce(d.phone, '')
    );
end $$;

create or replace function frts_set_name(p_key text, p_name text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    update frts_devices set name = nullif(btrim(coalesce(p_name, '')), '') where id = d.id
    returning * into d;
    return jsonb_build_object('name', coalesce(d.name, ''));
end $$;

create or replace function frts_set_phone(p_key text, p_phone text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    update frts_devices set phone = nullif(btrim(coalesce(p_phone, '')), '') where id = d.id
    returning * into d;
    return jsonb_build_object('phone', coalesce(d.phone, ''));
end $$;

-- the admin sees the name first, then the number, then the device key
create or replace function frts_admin_clients(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'device_id', d.id, 'name', coalesce(d.name, ''), 'phone', coalesce(d.phone, ''),
        'key', left(d.device_key, 8),
        'created_at', d.created_at, 'last_seen_at', d.last_seen_at, 'blocked', d.blocked,
        'orders', (select count(*) from frts_orders o where o.device_id = d.id),
        'purchases', (select count(*) from frts_purchases p where p.device_id = d.id))
        order by d.last_seen_at desc) from frts_devices d), '[]'::jsonb);
end $$;

create or replace function frts_admin_threads(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'device_id', d.id,
            'name', coalesce(d.name, ''),
            'phone', coalesce(nullif(btrim(coalesce(d.phone, '')), ''), ''),
            'key', left(d.device_key, 8),
            'last_body', coalesce(last_msg.body, ''),
            'last_at', last_msg.created_at,
            'last_from_client', (last_msg.admin_id is null),
            'last_attachment', last_msg.attachment_path,
            'unread', coalesce(unread.n, 0),
            'total', coalesce(total.n, 0))
            order by last_msg.created_at desc nulls last)
        from frts_devices d
        join lateral (
            select m.body, m.created_at, m.admin_id, m.attachment_path
            from frts_messages m
            where m.device_id = d.id and m.body <> 'received' and not m.hidden_for_admin
            order by m.created_at desc limit 1
        ) last_msg on true
        left join lateral (
            select count(*) n from frts_messages m
            where m.device_id = d.id and m.admin_id is null
              and m.admin_read_at is null and m.body <> 'received' and not m.hidden_for_admin
        ) unread on true
        left join lateral (
            select count(*) n from frts_messages m
            where m.device_id = d.id and m.body <> 'received' and not m.hidden_for_admin
        ) total on true
    ), '[]'::jsonb);
end $$;

grant execute on function frts_client_profile(text) to anon, authenticated;
grant execute on function frts_set_name(text, text) to anon, authenticated;
grant execute on function frts_set_phone(text, text) to anon, authenticated;
