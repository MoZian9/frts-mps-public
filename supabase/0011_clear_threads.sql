-- 0011: each side can clear a conversation from its own view. Nothing is
-- removed for the other side, and a new message brings it back.

alter table frts_messages add column if not exists hidden_for_admin boolean not null default false;
alter table frts_messages add column if not exists hidden_for_device boolean not null default false;

-- the client's list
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
        from frts_messages m
        where m.device_id = d.id and m.body <> 'received' and not m.hidden_for_device), '[]'::jsonb);
end $$;

-- the admin's thread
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
        from frts_messages m
        where m.device_id = p_device_id and m.body <> 'received' and not m.hidden_for_admin), '[]'::jsonb);
end $$;

-- the admin's conversation list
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

-- clearing a conversation from one side only
create or replace function frts_client_delete_thread(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; n int;
begin
    d := _frts_device(p_key, null);
    update frts_messages set hidden_for_device = true where device_id = d.id;
    get diagnostics n = row_count;
    return jsonb_build_object('cleared', n);
end $$;

create or replace function frts_admin_delete_thread(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; n int;
begin
    a := _frts_admin(p_token);
    update frts_messages set hidden_for_admin = true where device_id = p_device_id;
    get diagnostics n = row_count;
    return jsonb_build_object('cleared', n);
end $$;

-- a new message brings the conversation back on both sides
create or replace function _frts_revive_thread(p_device_id uuid)
returns void language sql security definer set search_path = public, extensions as $$
    update frts_messages set hidden_for_admin = false, hidden_for_device = false
    where device_id = p_device_id and (hidden_for_admin or hidden_for_device);
$$;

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
        obj := substring(ap from position('/' in ap) + 1);
        if split_part(obj, '/', 1) <> d.device_key and split_part(obj, '/', 1) <> d.id::text then
            raise exception 'bad_path';
        end if;
    end if;
    perform _frts_revive_thread(d.id);
    insert into frts_messages (device_id, body, attachment_path, attachment_name, attachment_mime, attachment_bytes)
    values (d.id, b, ap, nullif(btrim(coalesce(p_attachment_name, '')), ''),
            nullif(btrim(coalesce(p_attachment_mime, '')), ''), p_attachment_bytes)
    returning * into m;
    return jsonb_build_object('id', m.id);
end $$;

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
    perform _frts_revive_thread(p_device_id);
    insert into frts_messages (device_id, order_id, admin_id, body,
                               attachment_path, attachment_name, attachment_mime, attachment_bytes)
    values (p_device_id, p_order_id, a.id, b, ap,
            nullif(btrim(coalesce(p_attachment_name, '')), ''),
            nullif(btrim(coalesce(p_attachment_mime, '')), ''), p_attachment_bytes)
    returning * into m;
    return jsonb_build_object('id', m.id);
end $$;

grant execute on function frts_client_delete_thread(text) to anon, authenticated;
grant execute on function frts_admin_delete_thread(text, uuid) to anon, authenticated;
