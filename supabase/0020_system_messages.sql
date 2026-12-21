-- 0020: the automatic acknowledgement is a system message. It must never read
-- as if the client wrote it.

alter table frts_messages add column if not exists is_system boolean not null default false;

update frts_messages set is_system = true
where admin_id is null
  and (body like 'وصلنا طلبك%' or body like 'Your order is in%' or body = 'received');

-- both sides read the flag, and a system row is never "from the client"
create or replace function frts_messages(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes,
        'is_system', coalesce(m.is_system, false),
        'from_client', (m.admin_id is null and not coalesce(m.is_system, false))
        ) order by m.created_at) from frts_messages m where m.device_id = d.id), '[]'::jsonb);
end $$;

create or replace function frts_admin_thread(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'admin', (select name from frts_admins where id = m.admin_id),
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes,
        'is_system', coalesce(m.is_system, false),
        'from_client', (m.admin_id is null and not coalesce(m.is_system, false))
        ) order by m.created_at) from frts_messages m where m.device_id = p_device_id), '[]'::jsonb);
end $$;
