-- 0042: five things the studio asked for in one update.
--   1. a public library of mixed and mastered tracks, listen only;
--   2. a track sent from the studio to one client, landing in his مشترياتي;
--   3. notices from the studio to one device or to every device;
--   4. a counter of people, not visits - linked devices are one person;
--   5. a block that closes everything except listening and what he already bought.
--
-- The block already existed as a flag that made every write fail. It becomes a
-- real state here: a blocked client still opens the app, still listens, still
-- downloads what he bought, and can no longer write a word to the studio.

alter table frts_devices add column if not exists platform text;

create table if not exists frts_mixes (
    id          uuid primary key default gen_random_uuid(),
    title       text not null,
    artist      text,
    cover_path  text,
    audio_path  text not null,
    active      boolean not null default true,
    sort        int not null default 0,
    created_by  uuid references frts_admins(id),
    created_at  timestamptz not null default now()
);
alter table frts_mixes enable row level security;
revoke all on frts_mixes from anon, authenticated;

create table if not exists frts_notices (
    id          uuid primary key default gen_random_uuid(),
    title       text not null,
    body        text not null,
    target      text not null check (target in ('all', 'device')),
    device_id   uuid references frts_devices(id) on delete set null,
    admin_id    uuid references frts_admins(id),
    reached     int not null default 0,
    created_at  timestamptz not null default now()
);
alter table frts_notices enable row level security;
revoke all on frts_notices from anon, authenticated;

-- A purchase is either a beat he bought or a finished track the studio sent
-- him. Same list, same card, one download each.
alter table frts_purchases add column if not exists kind text not null default 'beat';
alter table frts_purchases add column if not exists title text;
alter table frts_purchases add column if not exists file_path text;
alter table frts_purchases add column if not exists cover_path text;
alter table frts_purchases add column if not exists note text;
alter table frts_purchases add column if not exists sent_by uuid references frts_admins(id);

-- ---------------------------------------------------------------- platform
-- Which door he came in through. Written once by each client at boot.
create or replace function frts_set_platform(p_key text, p_platform text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v text;
begin
    v := lower(btrim(coalesce(p_platform, '')));
    if v not in ('android', 'windows', 'web') then raise exception 'bad_platform'; end if;
    d := _frts_device(p_key, null);
    update frts_devices set platform = v where id = d.id and coalesce(platform, '') <> v;
    return jsonb_build_object('ok', true, 'platform', v);
end $$;

-- ---------------------------------------------------------------- public mixes
create or replace function frts_mixes(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'title', m.title, 'artist', m.artist,
        'cover_path', m.cover_path, 'audio_path', m.audio_path,
        'created_at', m.created_at) order by m.sort, m.created_at desc)
        from frts_mixes m where m.active), '[]'::jsonb);
end $$;

-- ---------------------------------------------------------------- purchases
create or replace function frts_purchases(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(row order by row->>'delivered_at' desc) from (
        select jsonb_build_object(
            'id', p.id, 'kind', coalesce(p.kind, 'beat'),
            'title', coalesce(p.title, b.title),
            'bpm', b.bpm, 'music_key', b.music_key, 'genre', b.genre,
            'wav_path', b.wav_path, 'stems_path', b.stems_path,
            'file_path', p.file_path, 'cover_path', p.cover_path, 'note', p.note,
            'delivered_at', p.delivered_at) as row
        from frts_purchases p
        left join frts_beats b on b.id = p.beat_id
        where p.device_id in (select dv.id from frts_devices dv
                              where coalesce(dv.account_id, dv.id) = coalesce(d.account_id, d.id))
    ) s), '[]'::jsonb);
end $$;

-- ---------------------------------------------------------------- block
-- Registration no longer fails for a blocked client: the app has to open, so it
-- can hear what is public and reach what it already bought.
create or replace function frts_register(p_key text, p_phone text default null,
                                         p_version text default null, p_push text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, p_version);
    update frts_devices set
        phone = coalesce(nullif(btrim(coalesce(p_phone, '')), ''), phone),
        push_token = coalesce(nullif(btrim(coalesce(p_push, '')), ''), push_token),
        last_seen_at = now()
    where id = d.id returning * into d;
    return jsonb_build_object('device_id', d.id, 'phone', d.phone,
        'created_at', d.created_at, 'blocked', d.blocked);
end $$;

create or replace function frts_client_message(
    p_key text, p_body text default null,
    p_attachment_path text default null, p_attachment_name text default null,
    p_attachment_mime text default null, p_attachment_bytes bigint default null,
    p_attachment_duration_ms int default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; m frts_messages; b text; ap text; obj text;
begin
    d := _frts_device(p_key, null);
    -- A blocked client writes nothing: not a word to the studio.
    if d.blocked then raise exception 'blocked'; end if;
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
end $$;

create or replace function frts_admin_client_block(p_token text, p_device_id uuid, p_blocked boolean)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; d frts_devices;
begin
    a := _frts_admin(p_token);
    select * into d from frts_devices where id = p_device_id;
    if d.id is null then raise exception 'not_found'; end if;
    update frts_devices set blocked = coalesce(p_blocked, true) where id = d.id;
    return jsonb_build_object('ok', true, 'blocked', coalesce(p_blocked, true));
end $$;

-- ---------------------------------------------------------------- admin mixes
create or replace function frts_admin_mixes(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'title', m.title, 'artist', m.artist, 'cover_path', m.cover_path,
        'audio_path', m.audio_path, 'active', m.active, 'sort', m.sort,
        'created_at', m.created_at) order by m.sort, m.created_at desc)
        from frts_mixes m), '[]'::jsonb);
end $$;

create or replace function frts_admin_mix_save(p_token text, p_mix jsonb)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; m frts_mixes; v_id uuid;
begin
    a := _frts_admin(p_token);
    v_id := nullif(btrim(coalesce(p_mix->>'id', '')), '')::uuid;
    if coalesce(btrim(p_mix->>'title'), '') = '' then raise exception 'title_required'; end if;
    if v_id is null and coalesce(btrim(p_mix->>'audio_path'), '') = '' then
        raise exception 'audio_required';
    end if;

    if v_id is null then
        insert into frts_mixes (title, artist, cover_path, audio_path, active, sort, created_by)
        values (btrim(p_mix->>'title'),
                nullif(btrim(coalesce(p_mix->>'artist', '')), ''),
                nullif(btrim(coalesce(p_mix->>'cover_path', '')), ''),
                btrim(p_mix->>'audio_path'),
                coalesce((p_mix->>'active')::boolean, true),
                coalesce((p_mix->>'sort')::int, 0),
                a.id)
        returning * into m;
    else
        update frts_mixes set
            title = btrim(p_mix->>'title'),
            artist = nullif(btrim(coalesce(p_mix->>'artist', '')), ''),
            cover_path = coalesce(nullif(btrim(coalesce(p_mix->>'cover_path', '')), ''), cover_path),
            audio_path = coalesce(nullif(btrim(coalesce(p_mix->>'audio_path', '')), ''), audio_path),
            active = coalesce((p_mix->>'active')::boolean, active),
            sort = coalesce((p_mix->>'sort')::int, sort)
        where id = v_id
        returning * into m;
        if m.id is null then raise exception 'not_found'; end if;
    end if;
    return jsonb_build_object('ok', true, 'id', m.id);
end $$;

create or replace function frts_admin_mix_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    delete from frts_mixes where id = p_id;
    return jsonb_build_object('ok', true);
end $$;

-- ---------------------------------------------------------------- send to one client
create or replace function frts_admin_send_track(p_token text, p_device_id uuid, p_title text,
                                                 p_path text, p_cover text default null,
                                                 p_note text default null, p_notify boolean default true)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; d frts_devices; p frts_purchases;
begin
    a := _frts_admin(p_token);
    select * into d from frts_devices where id = p_device_id;
    if d.id is null then raise exception 'unknown_device'; end if;
    if coalesce(btrim(p_title), '') = '' then raise exception 'title_required'; end if;
    if coalesce(btrim(p_path), '') = '' then raise exception 'file_required'; end if;

    insert into frts_purchases (device_id, kind, title, file_path, cover_path, note, sent_by)
    values (d.id, 'mix', btrim(p_title), btrim(p_path),
            nullif(btrim(coalesce(p_cover, '')), ''),
            nullif(btrim(coalesce(p_note, '')), ''), a.id)
    returning * into p;

    if coalesce(p_notify, true) then
        insert into frts_messages (device_id, admin_id, body)
        values (d.id, a.id, 'وصل في مشترياتي: ' || btrim(p_title));
    end if;

    return jsonb_build_object('ok', true, 'id', p.id);
end $$;

-- ---------------------------------------------------------------- notices
create or replace function frts_admin_notice(p_token text, p_target text, p_device_id uuid,
                                             p_title text, p_body text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare
    a frts_admins; n frts_notices; d record; v_url text; v_secret text; v_reached int := 0;
begin
    a := _frts_admin(p_token);
    if coalesce(btrim(p_title), '') = '' then raise exception 'title_required'; end if;
    if coalesce(btrim(p_body), '') = '' then raise exception 'body_required'; end if;
    if p_target not in ('all', 'device') then raise exception 'bad_target'; end if;
    if p_target = 'device' and p_device_id is null then raise exception 'device_required'; end if;

    select value #>> '{}' into v_url from frts_settings where key = 'project_url';
    select value #>> '{}' into v_secret from frts_settings where key = 'push_secret';

    if p_target = 'device' then
        -- One client: the notice also lands in his conversation, so he has it later.
        insert into frts_messages (device_id, admin_id, body)
        values (p_device_id, a.id, btrim(p_title) || E'\n' || btrim(p_body));
        v_reached := 1;
    elsif coalesce(v_url, '') <> '' and coalesce(v_secret, '') <> '' then
        for d in select id from frts_devices
                  where push_token is not null and btrim(push_token) <> ''
                    and not coalesce(is_test, false) loop
            perform net.http_post(
                url := v_url || '/functions/v1/frts_push',
                headers := jsonb_build_object('Content-Type', 'application/json',
                                              'x-frts-push', v_secret),
                body := jsonb_build_object('device_id', d.id,
                                           'title', btrim(p_title), 'body', btrim(p_body)),
                timeout_milliseconds := 5000);
            v_reached := v_reached + 1;
        end loop;
    end if;

    insert into frts_notices (title, body, target, device_id, admin_id, reached)
    values (btrim(p_title), btrim(p_body), p_target,
            case when p_target = 'device' then p_device_id else null end, a.id, v_reached)
    returning * into n;

    return jsonb_build_object('ok', true, 'id', n.id, 'reached', v_reached);
end $$;

create or replace function frts_admin_notices(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', n.id, 'title', n.title, 'body', n.body, 'target', n.target,
        'reached', n.reached, 'created_at', n.created_at,
        'device_name', coalesce((select coalesce(nullif(btrim(coalesce(x.name, '')), ''), x.phone, left(x.device_key, 8))
                                 from frts_devices x where x.id = n.device_id), ''))
        order by n.created_at desc)
        from (select * from frts_notices order by created_at desc limit 30) n), '[]'::jsonb);
end $$;

-- ---------------------------------------------------------------- people, not visits
create or replace function frts_admin_people(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return (
        with live as (
            select coalesce(d.account_id, d.id) as acct,
                   min(d.created_at) as first_seen,
                   max(d.last_seen_at) as last_seen,
                   array_agg(distinct coalesce(d.platform, '')) as plats,
                   (array_agg(d.id order by d.last_seen_at desc))[1] as top_device
            from frts_devices d
            where not coalesce(d.is_test, false)
            group by 1
        ), days as (
            select generate_series(current_date - 6, current_date, interval '1 day')::date as d
        )
        select jsonb_build_object(
            'people', (select count(*) from live),
            'android', (select count(*) from live where 'android' = any(plats)),
            'windows', (select count(*) from live where 'windows' = any(plats)),
            'web', (select count(*) from live where 'web' = any(plats)),
            'unknown', (select count(*) from live where not ('android' = any(plats) or 'windows' = any(plats) or 'web' = any(plats))),
            'new7', (select count(*) from live where first_seen >= now() - interval '7 days'),
            'series', coalesce((select jsonb_agg(jsonb_build_object(
                        'day', days.d, 'n', (select count(*) from live where first_seen::date = days.d))
                        order by days.d) from days), '[]'::jsonb),
            'recent', coalesce((select jsonb_agg(jsonb_build_object(
                        'name', coalesce(nullif(btrim(coalesce(dv.name, '')), ''), c.c_name, ''),
                        'phone', coalesce(nullif(btrim(coalesce(dv.phone, '')), ''), c.c_phone, ''),
                        'platforms', l.plats, 'devices', (select count(*) from frts_devices z
                                     where coalesce(z.account_id, z.id) = l.acct),
                        'last_seen', l.last_seen)
                        order by l.last_seen desc)
                    from (select * from live order by last_seen desc limit 12) l
                    join frts_devices dv on dv.id = l.top_device
                    left join lateral _frts_contact(dv.id) c on true), '[]'::jsonb)
        )
    );
end $$;

create or replace function frts_admin_stats(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return jsonb_build_object(
        'pending', (select count(*) from frts_orders where status = 'pending_review'),
        'tracks_pending', (select count(*) from frts_track_items where status = 'pending_review'),
        'queue', (select count(*) from frts_track_items where status = 'approved' and coalesce(upload_state, 'queued') in ('queued', 'failed')),
        'live', (select count(*) from frts_track_items where status = 'released'),
        'devices', (select count(*) from frts_devices),
        'people', (select count(distinct coalesce(account_id, id)) from frts_devices where not coalesce(is_test, false)),
        'blocked', (select count(distinct coalesce(account_id, id)) from frts_devices where blocked),
        'mixes', (select count(*) from frts_mixes where active),
        'unread_messages', (select count(*) from frts_messages where body <> 'received' and read_at is null)
    );
end $$;

-- ---------------------------------------------------------------- config carries the block
-- Reading the config still never creates anything, and the push secret still
-- never leaves the database. It now also says whether this device is blocked.
create or replace function frts_config(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; pr jsonb; s jsonb;
begin
    select * into d from frts_devices where device_key = btrim(coalesce(p_key, '')) limit 1;
    select coalesce(jsonb_object_agg(key, amount), '{}'::jsonb) into pr from frts_prices;
    select coalesce(jsonb_object_agg(key, value), '{}'::jsonb) into s
      from frts_settings where key <> 'push_secret';
    return jsonb_build_object(
        'prices', pr, 'settings', s,
        'platforms', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'name', name) order by sort, name)
                               from frts_platforms where active), '[]'::jsonb),
        'genres', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'name', name) order by sort, name)
                            from frts_genres where active), '[]'::jsonb),
        'blocked', coalesce(d.blocked, false)
    );
end $$;

grant execute on function frts_set_platform(text, text) to anon, authenticated;
grant execute on function frts_mixes(text) to anon, authenticated;
grant execute on function frts_admin_mixes(text) to anon, authenticated;
grant execute on function frts_admin_mix_save(text, jsonb) to anon, authenticated;
grant execute on function frts_admin_mix_delete(text, uuid) to anon, authenticated;
grant execute on function frts_admin_send_track(text, uuid, text, text, text, text, boolean) to anon, authenticated;
grant execute on function frts_admin_notice(text, text, uuid, text, text) to anon, authenticated;
grant execute on function frts_admin_notices(text) to anon, authenticated;
grant execute on function frts_admin_people(text) to anon, authenticated;
grant execute on function frts_admin_client_block(text, uuid, boolean) to anon, authenticated;
