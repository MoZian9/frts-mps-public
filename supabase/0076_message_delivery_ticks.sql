-- 0076 message delivery ticks
-- Real sent / delivered / read state for the chat, WhatsApp style.
-- A row in frts_messages is "sent". Delivery and read are separate stamps,
-- one pair per direction:
--   delivered_at      client device fetched an admin message
--   read_at           client opened an admin message
--   admin_delivered_at admin device fetched a client message
--   admin_read_at     admin opened a client message

alter table frts_messages add column if not exists delivered_at timestamptz;
alter table frts_messages add column if not exists admin_delivered_at timestamptz;

-- reading implies delivery
create or replace function public.frts_messages_read(p_key text)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare d frts_devices; n int;
begin
    d := _frts_device_peek(p_key, null);
    update frts_messages set delivered_at = coalesce(delivered_at, now()), read_at = now()
     where device_id = d.id and admin_id is not null and read_at is null;
    get diagnostics n = row_count;
    return jsonb_build_object('read', n);
end $function$;

create or replace function public.frts_admin_mark_read(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare a frts_admins; n int;
begin
    a := _frts_admin(p_token);
    update frts_messages set admin_delivered_at = coalesce(admin_delivered_at, now()), admin_read_at = now()
     where device_id = p_device_id and admin_id is null and admin_read_at is null;
    get diagnostics n = row_count;
    return jsonb_build_object('read', n);
end $function$;

-- client device says: I have these messages now (delivered, not read)
create or replace function public.frts_messages_delivered(p_key text)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare d frts_devices; n int;
begin
    d := _frts_device_peek(p_key, null);
    update frts_messages set delivered_at = now()
     where device_id in (select x.id from frts_devices x
                          where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id))
       and admin_id is not null and delivered_at is null;
    get diagnostics n = row_count;
    return jsonb_build_object('delivered', n);
end $function$;

-- admin device says: I have these messages now (delivered, not read)
create or replace function public.frts_admin_delivered(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare a frts_admins; n int;
begin
    a := _frts_admin(p_token);
    update frts_messages set admin_delivered_at = now()
     where device_id = p_device_id and admin_id is null and admin_delivered_at is null;
    get diagnostics n = row_count;
    return jsonb_build_object('delivered', n);
end $function$;

grant execute on function public.frts_messages_read(text) to anon, authenticated, service_role;
grant execute on function public.frts_admin_mark_read(text, uuid) to anon, authenticated, service_role;
grant execute on function public.frts_messages_delivered(text) to anon, authenticated, service_role;
grant execute on function public.frts_admin_delivered(text, uuid) to anon, authenticated, service_role;

-- payloads carry both directions; the clients pick by who sent the message
create or replace function public.frts_messages(p_key text)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare d frts_devices;
begin
    d := _frts_device_peek(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'delivered_at', m.delivered_at,
        'admin_read_at', m.admin_read_at, 'admin_delivered_at', m.admin_delivered_at,
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes,
        'attachment_duration_ms', m.attachment_duration_ms,
        'is_system', coalesce(m.is_system, false),
        'from_client', (m.admin_id is null and not coalesce(m.is_system, false))
        ) order by m.created_at)
        from frts_messages m
        where m.device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id))
          and not coalesce(m.hidden_for_device, false)), '[]'::jsonb);
end $function$;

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
        ) order by m.created_at) from frts_messages m where m.device_id = p_device_id), '[]'::jsonb);
end $function$;

grant execute on function public.frts_messages(text) to anon, authenticated, service_role;
grant execute on function public.frts_admin_thread(text, uuid) to anon, authenticated, service_role;
