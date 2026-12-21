-- 0006: audio in messages, both directions.

alter table frts_messages
    add column if not exists attachment_path text,
    add column if not exists attachment_name text,
    add column if not exists attachment_mime text,
    add column if not exists attachment_bytes bigint;

-- one private bucket for chat files
insert into storage.buckets (id, name, public)
values ('frts-chat', 'frts-chat', false)
on conflict (id) do nothing;

drop policy if exists frts_chat_insert on storage.objects;
create policy frts_chat_insert on storage.objects
    for insert to anon, authenticated
    with check (bucket_id = 'frts-chat');

-- The client's message list, now with the file it carries.
create or replace function frts_messages(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'order_id', m.order_id, 'body', m.body, 'created_at', m.created_at,
        'read_at', m.read_at, 'from_client', (m.admin_id is null),
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes)
        order by m.created_at desc)
        from frts_messages m where m.device_id = d.id and m.body <> 'received'), '[]'::jsonb);
end $$;

-- A client sends a message, with or without a file. Text alone and file alone
-- are both allowed; the path has to live under the device's own folder.
create or replace function frts_client_message(
    p_key text, p_body text default null, p_attachment_path text default null,
    p_attachment_name text default null, p_attachment_mime text default null,
    p_attachment_bytes bigint default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; m frts_messages; b text; ap text; obj text;
begin
    d := _frts_device(p_key, null);
    b := btrim(coalesce(p_body, ''));
    ap := nullif(btrim(coalesce(p_attachment_path, '')), '');
    if b = '' and ap is null then raise exception 'empty_message'; end if;
    if ap is not null then
        -- stored as bucket/folder/file; the folder has to be this device's own
        obj := substring(ap from position('/' in ap) + 1);
        if split_part(obj, '/', 1) <> d.device_key and split_part(obj, '/', 1) <> d.id::text then
            raise exception 'bad_path';
        end if;
    end if;
    insert into frts_messages (device_id, body, attachment_path, attachment_name, attachment_mime, attachment_bytes)
    values (d.id, b, ap, nullif(btrim(coalesce(p_attachment_name, '')), ''),
            nullif(btrim(coalesce(p_attachment_mime, '')), ''), p_attachment_bytes)
    returning * into m;
    return jsonb_build_object('id', m.id);
end $$;

-- The admin side: same message call, now able to carry a file too.
drop function if exists frts_admin_message(text, uuid, text, uuid);
create or replace function frts_admin_message(
    p_token text, p_device_id uuid, p_body text, p_order_id uuid default null,
    p_attachment_path text default null, p_attachment_name text default null,
    p_attachment_mime text default null, p_attachment_bytes bigint default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; m frts_messages; b text; ap text;
begin
    a := _frts_admin(p_token);
    b := btrim(coalesce(p_body, ''));
    ap := nullif(btrim(coalesce(p_attachment_path, '')), '');
    if b = '' and ap is null then raise exception 'empty_message'; end if;
    insert into frts_messages (device_id, order_id, admin_id, body,
                               attachment_path, attachment_name, attachment_mime, attachment_bytes)
    values (p_device_id, p_order_id, a.id, b, ap,
            nullif(btrim(coalesce(p_attachment_name, '')), ''),
            nullif(btrim(coalesce(p_attachment_mime, '')), ''), p_attachment_bytes)
    returning * into m;
    return jsonb_build_object('id', m.id);
end $$;

-- One client's whole conversation, both directions, newest last.
create or replace function frts_admin_thread(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'from_client', (m.admin_id is null),
        'admin_name', (select ad.name from frts_admins ad where ad.id = m.admin_id),
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes)
        order by m.created_at)
        from frts_messages m where m.device_id = p_device_id and m.body <> 'received'), '[]'::jsonb);
end $$;

grant execute on function frts_messages(text) to anon, authenticated;
grant execute on function frts_client_message(text, text, text, text, text, bigint) to anon, authenticated;
grant execute on function frts_admin_message(text, uuid, text, uuid, text, text, text, bigint) to anon, authenticated;
grant execute on function frts_admin_thread(text, uuid) to anon, authenticated;
