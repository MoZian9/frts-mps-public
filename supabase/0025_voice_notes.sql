-- 0025: a voice note carries its own length, so the chat can show how long it is
-- before anything plays, the way a messenger does.

alter table frts_messages add column if not exists attachment_duration_ms int;

drop function if exists frts_client_message(text, text, text, text, text, bigint);
drop function if exists frts_admin_message(text, uuid, text, uuid, text, text, text, bigint);
CREATE OR REPLACE FUNCTION public.frts_client_message(p_key text, p_body text DEFAULT NULL::text, p_attachment_path text DEFAULT NULL::text, p_attachment_name text DEFAULT NULL::text, p_attachment_mime text DEFAULT NULL::text, p_attachment_bytes bigint DEFAULT NULL::bigint, p_attachment_duration_ms int DEFAULT NULL)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; m frts_messages; b text; ap text; obj text;
begin
    d := _frts_device(p_key, null);
    b := btrim(coalesce(p_body, ''));
    ap := nullif(btrim(coalesce(p_attachment_path, '')), '');
    if b = '' and ap is null then raise exception 'empty_message'; end if;
    if ap is not null then
        obj := substring(ap from position('/' in ap) + 1);
        if split_part(obj, '/', 1) <> d.device_key and split_part(obj, '/', 1) <> d.id::text then
            raise exception 'bad_path';
        end if;
    end if;
    perform _frts_revive_thread(d.id);
    insert into frts_messages (device_id, body, attachment_path, attachment_name, attachment_mime, attachment_bytes, attachment_duration_ms)
    values (d.id, b, ap, nullif(btrim(coalesce(p_attachment_name, '')), ''),
            nullif(btrim(coalesce(p_attachment_mime, '')), ''), p_attachment_bytes, p_attachment_duration_ms)
    returning * into m;
    return jsonb_build_object('id', m.id);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_admin_message(p_token text, p_device_id uuid, p_body text, p_order_id uuid DEFAULT NULL::uuid, p_attachment_path text DEFAULT NULL::text, p_attachment_name text DEFAULT NULL::text, p_attachment_mime text DEFAULT NULL::text, p_attachment_bytes bigint DEFAULT NULL::bigint, p_attachment_duration_ms int DEFAULT NULL)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare a frts_admins; m frts_messages; b text; ap text;
begin
    a := _frts_admin(p_token);
    b := btrim(coalesce(p_body, ''));
    ap := nullif(btrim(coalesce(p_attachment_path, '')), '');
    if b = '' and ap is null then raise exception 'empty_message'; end if;
    perform _frts_revive_thread(p_device_id);
    insert into frts_messages (device_id, order_id, admin_id, body,
                               attachment_path, attachment_name, attachment_mime, attachment_bytes,
                               attachment_duration_ms)
    values (p_device_id, p_order_id, a.id, b, ap,
            nullif(btrim(coalesce(p_attachment_name, '')), ''),
            nullif(btrim(coalesce(p_attachment_mime, '')), ''), p_attachment_bytes,
            p_attachment_duration_ms)
    returning * into m;
    return jsonb_build_object('id', m.id);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_messages(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes,
        'attachment_duration_ms', m.attachment_duration_ms,
        'is_system', coalesce(m.is_system, false),
        'from_client', (m.admin_id is null and not coalesce(m.is_system, false))
        ) order by m.created_at) from frts_messages m where m.device_id = d.id), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_admin_thread(p_token text, p_device_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'admin', (select name from frts_admins where id = m.admin_id),
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes,
        'attachment_duration_ms', m.attachment_duration_ms,
        'is_system', coalesce(m.is_system, false),
        'from_client', (m.admin_id is null and not coalesce(m.is_system, false))
        ) order by m.created_at) from frts_messages m where m.device_id = p_device_id), '[]'::jsonb);
end $function$;
