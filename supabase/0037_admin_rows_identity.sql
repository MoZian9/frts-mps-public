-- 0037: the studio sees a person, not a device key, and the order list carries
-- what the client actually asked for.

-- The newest name and number a client typed into any order form, so a device
-- that was never named in Settings still has a name in the studio.
create or replace function _frts_contact(p_device uuid)
returns table (c_name text, c_phone text)
language sql security definer set search_path = public, extensions as $$
    with known as (
        select nullif(btrim(pr.name), '') as who, nullif(btrim(pr.whatsapp), '') as num,
               pr.created_at as at
          from frts_package_requests pr
          join frts_orders o on o.id = pr.order_id
         where o.device_id = p_device
        union all
        select nullif(btrim(bi.custom_name), ''), nullif(btrim(bi.custom_whatsapp), ''), o.created_at
          from frts_beat_items bi
          join frts_orders o on o.id = bi.order_id
         where o.device_id = p_device
        union all
        select nullif(btrim(sr.name), ''), nullif(btrim(sr.whatsapp), ''), sr.created_at
          from frts_service_requests sr
          join frts_orders o on o.id = sr.order_id
         where o.device_id = p_device
    )
    select who, num from known
     where who is not null
     order by at desc nulls last
     limit 1
$$;

-- Existing devices get the name and number they already gave on an order.
update frts_devices d
   set name = coalesce(nullif(btrim(coalesce(d.name, '')), ''), k.c_name),
       phone = coalesce(nullif(btrim(coalesce(d.phone, '')), ''), k.c_phone)
  from (select d2.id as id, c.c_name, c.c_phone
          from frts_devices d2
          left join lateral _frts_contact(d2.id) c on true) k
 where k.id = d.id
   and ((d.name is null or btrim(d.name) = '') or (d.phone is null or btrim(d.phone) = ''));

-- Every conversation row: his name, else his number, else his short key.
create or replace function frts_admin_threads(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'device_id', d.id,
            'name', coalesce(nullif(btrim(coalesce(d.name, '')), ''), c.c_name, ''),
            'phone', coalesce(nullif(btrim(coalesce(d.phone, '')), ''), c.c_phone, ''),
            'key', left(d.device_key, 8),
            'last_body', coalesce(last_msg.body, ''),
            'last_at', last_msg.created_at,
            'last_from_client', (last_msg.admin_id is null),
            'last_attachment', last_msg.attachment_path,
            'unread', coalesce(unread.n, 0),
            'total', coalesce(total.n, 0))
            order by last_msg.created_at desc nulls last)
        from frts_devices d
        left join lateral _frts_contact(d.id) c on true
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

-- The clients screen, with the same fallback.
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
        'orders', (select count(*) from frts_orders o where o.device_id = d.id),
        'purchases', (select count(*) from frts_purchases p where p.device_id = d.id))
        order by d.last_seen_at desc)
        from frts_devices d
        left join lateral _frts_contact(d.id) c on true), '[]'::jsonb);
end $$;

-- The order list: who it is, and what he asked for, as values the app can read.
create or replace function frts_admin_orders(p_token text, p_kind text default null, p_status text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(x order by x->>'created_at' desc) from (
            select jsonb_build_object(
                'id', o.id, 'kind', o.kind, 'status', o.status, 'total', o.total,
                'created_at', o.created_at, 'decided_at', o.decided_at, 'reject_reason', o.reject_reason,
                'device_id', o.device_id,
                'name', coalesce(nullif(btrim(coalesce(d.name, '')), ''), c.c_name, ''),
                'phone', coalesce(nullif(btrim(coalesce(d.phone, '')), ''), c.c_phone, ''),
                'device_key', left(d.device_key, 8),
                'is_album', o.is_album, 'timing_note', o.timing_note,
                'tracks', coalesce((select jsonb_agg(jsonb_build_object(
                        'id', t.id, 'track_name', t.track_name, 'artist_name', t.artist_name,
                        'status', t.status, 'speed', t.speed, 'due_date', t.due_date,
                        'upload_state', t.upload_state, 'price', t.price)
                        order by t.position) from frts_track_items t where t.order_id = o.id), '[]'::jsonb),
                'beat', (select jsonb_build_object('title', b.title)
                           from frts_beat_items bi join frts_beats b on b.id = bi.beat_id
                          where bi.order_id = o.id),
                'custom', (select jsonb_build_object('name', bi.custom_name, 'whatsapp', bi.custom_whatsapp)
                             from frts_beat_items bi
                            where bi.order_id = o.id and nullif(btrim(coalesce(bi.custom_name, '')), '') is not null),
                'service', (select jsonb_build_object('name', sr.name, 'whatsapp', sr.whatsapp,
                                                      'song_count', sr.song_count)
                              from frts_service_requests sr where sr.order_id = o.id),
                'package', coalesce((select jsonb_agg(jsonb_build_object('key', pi.service_key, 'price', pi.price)
                                                      order by pi.service_key)
                                       from frts_package_items pi where pi.order_id = o.id), '[]'::jsonb)
            ) as x
            from frts_orders o
            join frts_devices d on d.id = o.device_id
            left join lateral _frts_contact(d.id) c on true
            where (p_kind is null or o.kind = p_kind)
              and (p_status is null or o.status = p_status)
            order by o.created_at desc limit 300
        ) s), '[]'::jsonb);
end $$;

grant execute on function _frts_contact(uuid) to anon, authenticated;
grant execute on function frts_admin_threads(text) to anon, authenticated;
grant execute on function frts_admin_clients(text) to anon, authenticated;
grant execute on function frts_admin_orders(text, text, text) to anon, authenticated;
