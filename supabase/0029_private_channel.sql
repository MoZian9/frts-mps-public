-- 0029: the live channel becomes private, and the server decides who may listen.
--
-- Each app signs in anonymously, which gives it a real Supabase identity, and
-- then binds that identity to its own device key (or, for the admin app, to its
-- admin account). A subscription is allowed only when the identity on the socket
-- matches the topic it is asking for. Knowing a topic name is no longer enough.

alter table frts_devices add column if not exists auth_uid uuid;

create table if not exists frts_admin_uids (
    uid uuid primary key,
    admin_id uuid not null references frts_admins(id) on delete cascade,
    created_at timestamptz not null default now()
);

-- The app proves who it is with its token; the server reads that identity, never
-- a claim the app makes about itself.
create or replace function frts_device_bind(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_uid uuid;
begin
    v_uid := auth.uid();
    if v_uid is null then raise exception 'not_signed_in'; end if;
    select * into d from frts_devices where device_key = btrim(coalesce(p_key, ''));
    if d.id is null then raise exception 'device_unknown'; end if;
    update frts_devices set auth_uid = v_uid where id = d.id;
    return jsonb_build_object('bound', true);
end $$;

create or replace function frts_admin_bind(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; v_uid uuid;
begin
    v_uid := auth.uid();
    if v_uid is null then raise exception 'not_signed_in'; end if;
    a := _frts_admin(p_token);
    insert into frts_admin_uids (uid, admin_id) values (v_uid, a.id)
    on conflict (uid) do update set admin_id = excluded.admin_id;
    return jsonb_build_object('bound', true);
end $$;

/** May the identity on this socket listen on this topic? */
create or replace function frts_can_read_topic(p_topic text)
returns boolean language plpgsql stable security definer set search_path = public, extensions as $$
declare v_uid uuid; k text;
begin
    v_uid := auth.uid();
    if v_uid is null then return false; end if;
    if p_topic = 'frts:admin' then
        return exists (select 1 from frts_admin_uids where uid = v_uid);
    end if;
    if p_topic like 'frts:device:%' then
        k := substr(p_topic, length('frts:device:') + 1);
        return exists (select 1 from frts_devices where device_key = k and auth_uid = v_uid);
    end if;
    return false;
end $$;

drop policy if exists frts_realtime_read on realtime.messages;
create policy frts_realtime_read on realtime.messages
    for select to anon, authenticated
    using (frts_can_read_topic(realtime.topic()));

drop policy if exists frts_realtime_write on realtime.messages;
create policy frts_realtime_write on realtime.messages
    for insert to anon, authenticated
    with check (frts_can_read_topic(realtime.topic()));
