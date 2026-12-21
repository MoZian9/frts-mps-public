-- 0009: the admin can find conversations without hunting, and a beat can be
-- deleted for real.

alter table frts_messages add column if not exists admin_read_at timestamptz;

-- One row per client that has ever written or been written to, newest first,
-- with what was last said and how much of it the admin has not read.
create or replace function frts_admin_threads(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'device_id', d.id,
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
            where m.device_id = d.id and m.body <> 'received'
            order by m.created_at desc limit 1
        ) last_msg on true
        left join lateral (
            select count(*) n from frts_messages m
            where m.device_id = d.id and m.admin_id is null
              and m.admin_read_at is null and m.body <> 'received'
        ) unread on true
        left join lateral (
            select count(*) n from frts_messages m
            where m.device_id = d.id and m.body <> 'received'
        ) total on true
    ), '[]'::jsonb);
end $$;

create or replace function frts_admin_mark_read(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; n int;
begin
    a := _frts_admin(p_token);
    update frts_messages set admin_read_at = now()
    where device_id = p_device_id and admin_id is null and admin_read_at is null;
    get diagnostics n = row_count;
    return jsonb_build_object('read', n);
end $$;

-- Deleting a beat is a real delete; the app removes the files right after.
create or replace function frts_admin_beat_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    delete from frts_beats where id = p_id;
    return jsonb_build_object('ok', true);
end $$;

grant execute on function frts_admin_threads(text) to anon, authenticated;
grant execute on function frts_admin_mark_read(text, uuid) to anon, authenticated;
grant execute on function frts_admin_beat_delete(text, uuid) to anon, authenticated;
