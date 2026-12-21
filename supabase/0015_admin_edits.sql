-- 0015: the admin can correct a client, remove a client, and remove a platform.

-- A platform that any track already used can only be switched off: removing the
-- row would leave an order pointing at a name that no longer exists.
create or replace function frts_admin_platform_delete(p_token text, p_id int)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; v_name text; v_used boolean;
begin
    a := _frts_admin(p_token);
    select name into v_name from frts_platforms where id = p_id;
    if v_name is null then raise exception 'not_found'; end if;
    select exists(
        select 1 from frts_track_items t
        where v_name = any(coalesce(t.platforms, '{}'))
           or v_name = any(coalesce(t.final_platforms, '{}'))
    ) into v_used;
    if v_used then
        update frts_platforms set active = false where id = p_id;
        return jsonb_build_object('ok', true, 'deleted', false, 'deactivated', true);
    end if;
    delete from frts_platforms where id = p_id;
    return jsonb_build_object('ok', true, 'deleted', true, 'deactivated', false);
end $$;

create or replace function frts_admin_client_save(p_token text, p_device_id uuid,
                                                  p_name text, p_phone text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; d frts_devices;
begin
    a := _frts_admin(p_token);
    update frts_devices set
        name = nullif(btrim(coalesce(p_name, '')), ''),
        phone = nullif(btrim(coalesce(p_phone, '')), '')
    where id = p_device_id returning * into d;
    if d.id is null then raise exception 'not_found'; end if;
    return jsonb_build_object('name', coalesce(d.name, ''), 'phone', coalesce(d.phone, ''));
end $$;

-- Every stored file this client owns, so removing the client removes the files
-- too and not only the rows.
create or replace function frts_admin_client_files(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(p) from (
            select t.audio_path as p from frts_track_items t join frts_orders o on o.id = t.order_id
            where o.device_id = p_device_id and coalesce(t.audio_path, '') <> ''
            union
            select t.cover_path from frts_track_items t join frts_orders o on o.id = t.order_id
            where o.device_id = p_device_id and coalesce(t.cover_path, '') <> ''
            union
            select o.transfer_path from frts_orders o
            where o.device_id = p_device_id and coalesce(o.transfer_path, '') <> ''
            union
            select m.attachment_path from frts_messages m
            where m.device_id = p_device_id and coalesce(m.attachment_path, '') <> ''
        ) x), '[]'::jsonb);
end $$;

create or replace function frts_admin_client_delete(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; n int;
begin
    a := _frts_admin(p_token);
    delete from frts_devices where id = p_device_id;
    get diagnostics n = row_count;
    if n = 0 then raise exception 'not_found'; end if;
    return jsonb_build_object('ok', true);
end $$;

grant execute on function frts_admin_platform_delete(text, int) to anon, authenticated;
grant execute on function frts_admin_client_save(text, uuid, text, text) to anon, authenticated;
grant execute on function frts_admin_client_files(text, uuid) to anon, authenticated;
grant execute on function frts_admin_client_delete(text, uuid) to anon, authenticated;
