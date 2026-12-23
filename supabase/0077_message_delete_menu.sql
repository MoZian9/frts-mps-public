-- 0077 delete for me / delete for everyone
-- WhatsApp's two answers on the message menu. Until now the client's delete
-- removed the row for both sides and the admin's delete removed it for both,
-- so there was no way to clear a message on your own screen only.
--
-- A message is hidden per side: hidden_for_device for the client's screen,
-- hidden_for_admin for the studio's screen. Delete for everyone hides it on
-- both, and only for a message you sent yourself.

-- client side
create or replace function public.frts_message_delete(p_key text, p_id uuid, p_all boolean default false)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare d frts_devices; v_acct uuid; m frts_messages;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    select * into m from frts_messages
     where id = p_id
       and device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = v_acct);
    if m.id is null then raise exception 'not_found'; end if;
    if p_all and not (m.admin_id is null and not coalesce(m.is_system, false)) then
        raise exception 'not_yours';
    end if;
    if p_all then
        update frts_messages set hidden_for_device = true, hidden_for_admin = true where id = p_id;
    else
        update frts_messages set hidden_for_device = true where id = p_id;
    end if;
    return jsonb_build_object('ok', true, 'everyone', p_all);
end $function$;

-- admin side
create or replace function public.frts_admin_message_delete(p_token text, p_id uuid, p_all boolean default false)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare a frts_admins; m frts_messages;
begin
    a := _frts_admin(p_token);
    select * into m from frts_messages where id = p_id;
    if m.id is null then raise exception 'not_found'; end if;
    if p_all and (m.admin_id is null or coalesce(m.is_system, false)) then
        raise exception 'not_yours';
    end if;
    if p_all then
        update frts_messages set hidden_for_device = true, hidden_for_admin = true where id = p_id;
    else
        update frts_messages set hidden_for_admin = true where id = p_id;
    end if;
    return jsonb_build_object('ok', true, 'everyone', p_all);
end $function$;

grant execute on function public.frts_message_delete(text, uuid, boolean) to anon, authenticated, service_role;
grant execute on function public.frts_admin_message_delete(text, uuid, boolean) to anon, authenticated, service_role;

-- the admin's own thread must honour its own hidden flag
create or replace function public.frts_admin_thread(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'delivered_at', m.delivered_at,
        'admin_read_at', m.admin_read_at, 'admin_delivered_at', m.admin_delivered_at,
        'admin', (select name from frts_admins where id = m.admin_id),
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes,
        'attachment_duration_ms', m.attachment_duration_ms,
        'is_system', coalesce(m.is_system, false),
        'from_client', (m.admin_id is null and not coalesce(m.is_system, false))
        ) order by m.created_at)
        from frts_messages m
        where m.device_id = p_device_id and not coalesce(m.hidden_for_admin, false)), '[]'::jsonb);
end $function$;

grant execute on function public.frts_admin_thread(text, uuid) to anon, authenticated, service_role;
