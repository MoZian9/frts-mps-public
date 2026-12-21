-- 1.1.1: public or private for what the studio publishes, and editing what it sent.

alter table frts_beats add column if not exists is_public boolean not null default true;
alter table frts_mixes add column if not exists is_public boolean not null default true;

-- ---------------------------------------------------------------- client side
-- A private beat or mix is off the public list until it is set back.
create or replace function frts_beats(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_price int;
begin
    d := _frts_device(p_key, null);
    select amount into v_price from frts_prices where key = 'beat_ready';
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key, 'genre', b.genre,
        'sample_path', b.sample_path, 'sold', b.sold, 'price', v_price, 'sort', b.sort)
        order by b.sort, b.created_at desc)
        from frts_beats b where b.active and coalesce(b.is_public, true)), '[]'::jsonb);
end $$;

create or replace function frts_mixes(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'title', m.title, 'artist', m.artist,
        'cover_path', m.cover_path, 'audio_path', m.audio_path,
        'created_at', m.created_at) order by m.sort, m.created_at desc)
        from frts_mixes m where m.active and coalesce(m.is_public, true)), '[]'::jsonb);
end $$;

-- ---------------------------------------------------------------- admin lists
create or replace function frts_admin_beats(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key, 'genre', b.genre,
        'sample_path', b.sample_path, 'wav_path', b.wav_path, 'stems_path', b.stems_path,
        'active', b.active, 'is_public', coalesce(b.is_public, true), 'sold', b.sold,
        'sort', b.sort, 'created_at', b.created_at)
        order by b.sort, b.created_at desc) from frts_beats b), '[]'::jsonb);
end $$;

create or replace function frts_admin_mixes(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'title', m.title, 'artist', m.artist, 'cover_path', m.cover_path,
        'audio_path', m.audio_path, 'active', m.active, 'is_public', coalesce(m.is_public, true),
        'sort', m.sort, 'created_at', m.created_at) order by m.sort, m.created_at desc)
        from frts_mixes m), '[]'::jsonb);
end $$;

-- ---------------------------------------------------------------- admin saves
create or replace function frts_admin_beat_save(p_token text, p_beat jsonb)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; b frts_beats;
begin
    a := _frts_admin(p_token);
    if coalesce(p_beat->>'id', '') <> '' then
        update frts_beats set
            title = coalesce(nullif(btrim(coalesce(p_beat->>'title', '')), ''), title),
            bpm = coalesce(nullif(p_beat->>'bpm', '')::int, bpm),
            music_key = coalesce(nullif(btrim(coalesce(p_beat->>'music_key', '')), ''), music_key),
            genre = coalesce(nullif(btrim(coalesce(p_beat->>'genre', '')), ''), genre),
            sample_path = coalesce(nullif(btrim(coalesce(p_beat->>'sample_path', '')), ''), sample_path),
            wav_path = coalesce(nullif(btrim(coalesce(p_beat->>'wav_path', '')), ''), wav_path),
            stems_path = coalesce(nullif(btrim(coalesce(p_beat->>'stems_path', '')), ''), stems_path),
            active = coalesce((p_beat->>'active')::boolean, active),
            is_public = coalesce((p_beat->>'is_public')::boolean, is_public),
            sold = coalesce((p_beat->>'sold')::boolean, sold),
            sort = coalesce(nullif(p_beat->>'sort', '')::int, sort)
        where id = (p_beat->>'id')::uuid returning * into b;
    else
        if coalesce(btrim(coalesce(p_beat->>'title', '')), '') = '' then raise exception 'title_required'; end if;
        insert into frts_beats (title, bpm, music_key, genre, sample_path, wav_path, stems_path, is_public, sort)
        values (btrim(p_beat->>'title'), nullif(p_beat->>'bpm', '')::int,
                nullif(btrim(coalesce(p_beat->>'music_key', '')), ''),
                nullif(btrim(coalesce(p_beat->>'genre', '')), ''),
                nullif(btrim(coalesce(p_beat->>'sample_path', '')), ''),
                nullif(btrim(coalesce(p_beat->>'wav_path', '')), ''),
                nullif(btrim(coalesce(p_beat->>'stems_path', '')), ''),
                coalesce((p_beat->>'is_public')::boolean, true),
                coalesce(nullif(p_beat->>'sort', '')::int, 0))
        returning * into b;
    end if;
    return jsonb_build_object('id', b.id);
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
        insert into frts_mixes (title, artist, cover_path, audio_path, active, is_public, sort, created_by)
        values (btrim(p_mix->>'title'),
                nullif(btrim(coalesce(p_mix->>'artist', '')), ''),
                nullif(btrim(coalesce(p_mix->>'cover_path', '')), ''),
                btrim(p_mix->>'audio_path'),
                coalesce((p_mix->>'active')::boolean, true),
                coalesce((p_mix->>'is_public')::boolean, true),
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
            is_public = coalesce((p_mix->>'is_public')::boolean, is_public),
            sort = coalesce((p_mix->>'sort')::int, sort)
        where id = v_id
        returning * into m;
        if m.id is null then raise exception 'not_found'; end if;
    end if;
    return jsonb_build_object('ok', true, 'id', m.id);
end $$;

-- ---------------------------------------------------------------- what was sent, edited later
create or replace function frts_admin_purchases(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', p.id, 'kind', coalesce(p.kind, 'beat'), 'title', coalesce(p.title, b.title),
        'file_path', p.file_path, 'cover_path', p.cover_path, 'note', p.note,
        'beat_id', p.beat_id, 'wav_path', b.wav_path, 'stems_path', b.stems_path,
        'delivered_at', p.delivered_at) order by p.delivered_at desc)
        from frts_purchases p left join frts_beats b on b.id = p.beat_id
        where p.device_id = p_device_id), '[]'::jsonb);
end $$;

create or replace function frts_admin_purchase_update(p_token text, p_id uuid,
                                                      p_title text default null,
                                                      p_path text default null,
                                                      p_note text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; p frts_purchases;
begin
    a := _frts_admin(p_token);
    update frts_purchases set
        title = coalesce(nullif(btrim(coalesce(p_title, '')), ''), title),
        file_path = coalesce(nullif(btrim(coalesce(p_path, '')), ''), file_path),
        note = coalesce(nullif(btrim(coalesce(p_note, '')), ''), note)
    where id = p_id
    returning * into p;
    if p.id is null then raise exception 'not_found'; end if;
    return jsonb_build_object('ok', true, 'id', p.id);
end $$;

-- ---------------------------------------------------------------- people: numbers, no names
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
                   array_agg(distinct coalesce(d.platform, '')) as plats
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
                        order by days.d) from days), '[]'::jsonb)
        )
    );
end $$;

grant execute on function frts_admin_purchases(text, uuid) to anon, authenticated;
grant execute on function frts_admin_purchase_update(text, uuid, text, text, text) to anon, authenticated;
