-- Client-facing API. Every function is SECURITY DEFINER and takes the device key.

create or replace function _frts_device(p_key text, p_version text default null)
returns frts_devices language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    if p_key is null or length(btrim(p_key)) < 8 then raise exception 'bad_device_key'; end if;
    insert into frts_devices (device_key, app_version) values (btrim(p_key), p_version)
    on conflict (device_key) do update
        set last_seen_at = now(),
            app_version = coalesce(p_version, frts_devices.app_version)
    returning * into d;
    return d;
end $$;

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
    if d.blocked then raise exception 'blocked'; end if;
    return jsonb_build_object('device_id', d.id, 'phone', d.phone, 'created_at', d.created_at);
end $$;

create or replace function frts_config(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; pr jsonb; s jsonb;
begin
    d := _frts_device(p_key, null);
    select coalesce(jsonb_object_agg(key, amount), '{}'::jsonb) into pr from frts_prices;
    select coalesce(jsonb_object_agg(key, value), '{}'::jsonb) into s from frts_settings;
    return jsonb_build_object(
        'prices', pr,
        'settings', s,
        'platforms', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'name', name) order by sort, name)
                               from frts_platforms where active), '[]'::jsonb),
        'genres', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'name', name) order by sort, name)
                            from frts_genres where active), '[]'::jsonb)
    );
end $$;

-- One call creates the whole order and returns what the client must pay.
create or replace function frts_order_create(p_key text, p_kind text, p_items jsonb,
                                             p_shot text default null, p_note text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare
    d frts_devices;
    o frts_orders;
    it jsonb;
    i int := 0;
    v_speed text;
    v_price int;
    v_due date;
    v_item_id uuid;
    v_total int := 0;
    v_pct int := 0;
    v_disc int := 0;
    v_cheap uuid;
    v_cheap_price int;
    v_all_fast boolean;
    v_any_24 boolean;
    v_beat frts_beats;
    v_platforms text[];
    v_pname text;
begin
    d := _frts_device(p_key, null);
    if d.blocked then raise exception 'blocked'; end if;

    if p_kind = 'track' then
        if p_items is null or jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) = 0 then
            raise exception 'no_items';
        end if;
        insert into frts_orders (device_id, kind, status, transfer_path, note, is_test)
        values (d.id, 'track', 'pending_review', p_shot, p_note, d.is_test) returning * into o;

        for it in select * from jsonb_array_elements(p_items) loop
            i := i + 1;
            if coalesce(btrim(it->>'track_name'), '') = '' then raise exception 'track_name_required'; end if;
            if coalesce(btrim(it->>'artist_name'), '') = '' then raise exception 'artist_name_required'; end if;
            if coalesce(it->>'audio_path', '') = '' then raise exception 'audio_required'; end if;
            if coalesce(it->>'cover_path', '') = '' then raise exception 'cover_required'; end if;

            v_platforms := array(select jsonb_array_elements_text(coalesce(it->'platforms', '[]'::jsonb)));
            if coalesce(array_length(v_platforms, 1), 0) = 0 then raise exception 'platforms_required'; end if;
            foreach v_pname in array v_platforms loop
                if not exists (select 1 from frts_platforms where name = v_pname and active) then
                    raise exception 'unknown_platform:%', v_pname;
                end if;
            end loop;

            if coalesce((it->>'has_profile')::boolean, false)
               and coalesce(btrim(it->>'spotify_url'), '') = '' then
                raise exception 'spotify_required';
            end if;

            v_speed := it->>'speed';
            select amount into v_price from frts_prices where key = v_speed;
            if v_price is null then raise exception 'unknown_speed:%', v_speed; end if;

            v_due := case v_speed
                        when 'speed_24h' then current_date + 1
                        when 'speed_2d'  then current_date + 2
                        when 'speed_3d'  then current_date + 3
                        else null end;
            if v_speed = 'speed_5d' then
                v_due := coalesce(nullif(it->>'due_date', '')::date, current_date + 5);
                if v_due < current_date + 5 then raise exception 'date_too_soon'; end if;
            end if;

            insert into frts_track_items (
                order_id, position, track_name, artist_name, explicit, genre, platforms,
                has_profile, spotify_url, apple_url, speed, due_date, price,
                audio_path, cover_path, audio_bytes, cover_bytes, audio_parts,
                audio_language, secondary_genre, instrumental, version_type, version_note,
                featured_artist, songwriter
            ) values (
                o.id, i, btrim(it->>'track_name'), btrim(it->>'artist_name'),
                coalesce((it->>'explicit')::boolean, false), nullif(btrim(it->>'genre'), ''),
                v_platforms, coalesce((it->>'has_profile')::boolean, false),
                nullif(btrim(it->>'spotify_url'), ''), nullif(btrim(it->>'apple_url'), ''),
                v_speed, v_due, v_price,
                it->>'audio_path', it->>'cover_path',
                nullif(it->>'audio_bytes', '')::bigint, nullif(it->>'cover_bytes', '')::bigint,
                coalesce(nullif(it->>'audio_parts', '')::int, 1),
                nullif(btrim(coalesce(it->>'language', '')), ''),
                nullif(btrim(coalesce(it->>'secondary_genre', '')), ''),
                coalesce((it->>'instrumental')::boolean, false),
                coalesce(nullif(btrim(coalesce(it->>'version_type', '')), ''), 'standard'),
                nullif(btrim(coalesce(it->>'version_note', '')), ''),
                nullif(btrim(coalesce(it->>'featured_artist', '')), ''),
                coalesce(nullif(btrim(coalesce(it->>'songwriter', '')), ''), 'original')
            );
        end loop;

        select id, price into v_cheap, v_cheap_price
        from frts_track_items where order_id = o.id order by price asc, position asc limit 1;
        select bool_and(speed in ('speed_24h', 'speed_2d')), bool_or(speed = 'speed_24h')
        into v_all_fast, v_any_24 from frts_track_items where order_id = o.id;

        if v_any_24 then v_pct := 35;
        elsif v_all_fast then v_pct := 25; end if;

        -- The discount is a multi-track rule: a single track pays its own price.
        if v_pct > 0 and (select count(*) from frts_track_items where order_id = o.id) > 1 then
            v_disc := round(v_cheap_price * v_pct / 100.0);
            update frts_track_items set discount_pct = v_pct, discount_amount = v_disc where id = v_cheap;
        end if;

        select coalesce(sum(price), 0) - coalesce(sum(discount_amount), 0) into v_total
        from frts_track_items where order_id = o.id;
        update frts_orders set total = v_total where id = o.id;

    elsif p_kind = 'beat' then
        select * into v_beat from frts_beats where id = (p_items->>'beat_id')::uuid;
        if v_beat.id is null or not v_beat.active then raise exception 'beat_not_found'; end if;
        if v_beat.sold then raise exception 'beat_sold'; end if;
        select amount into v_price from frts_prices where key = 'beat_ready';
        insert into frts_orders (device_id, kind, status, transfer_path, note, total, is_test)
        values (d.id, 'beat', 'pending_review', p_shot, p_note, v_price, d.is_test) returning * into o;
        insert into frts_beat_items (order_id, beat_id, price) values (o.id, v_beat.id, v_price);

    elsif p_kind = 'custom' then
        if coalesce(btrim(p_items->>'name'), '') = '' then raise exception 'name_required'; end if;
        if coalesce(btrim(p_items->>'whatsapp'), '') = '' then raise exception 'whatsapp_required'; end if;
        select amount into v_price from frts_prices where key = 'custom_beat';
        insert into frts_orders (device_id, kind, status, note, total, is_test)
        values (d.id, 'custom', 'pending_review', p_note, v_price, d.is_test) returning * into o;
        insert into frts_beat_items (order_id, custom_name, custom_whatsapp, price)
        values (o.id, btrim(p_items->>'name'), btrim(p_items->>'whatsapp'), v_price);
    else
        raise exception 'bad_kind';
    end if;

    insert into frts_messages (device_id, order_id, body)
    values (d.id, o.id, 'received');
    return jsonb_build_object('order_id', o.id, 'total', coalesce(v_total, v_price), 'discount', v_disc);
end $$;

create or replace function frts_orders(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((
        select jsonb_agg(x order by x->>'created_at' desc) from (
            select jsonb_build_object(
                'id', o.id, 'kind', o.kind, 'status', o.status, 'total', o.total,
                'created_at', o.created_at, 'reject_reason', o.reject_reason,
                'tracks', coalesce((select jsonb_agg(jsonb_build_object(
                        'id', t.id, 'track_name', coalesce(t.final_track_name, t.track_name),
                        'artist_name', coalesce(t.final_artist_name, t.artist_name),
                        'status', t.status, 'speed', t.speed, 'due_date', t.due_date,
                        'price', t.price, 'discount_pct', t.discount_pct, 'discount_amount', t.discount_amount,
                        'store_links', t.store_links, 'live_at', t.live_at)
                        order by t.position) from frts_track_items t where t.order_id = o.id), '[]'::jsonb),
                'beat', (select jsonb_build_object('id', b.id, 'title', b.title)
                         from frts_beat_items bi join frts_beats b on b.id = bi.beat_id where bi.order_id = o.id),
                'custom', (select jsonb_build_object('name', bi.custom_name, 'whatsapp', bi.custom_whatsapp)
                           from frts_beat_items bi where bi.order_id = o.id)
            ) as x
            from frts_orders o where o.device_id = d.id
        ) s), '[]'::jsonb);
end $$;

create or replace function frts_order(p_key text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; o frts_orders;
begin
    d := _frts_device(p_key, null);
    select * into o from frts_orders where id = p_id and device_id = d.id;
    if o.id is null then raise exception 'not_found'; end if;
    return jsonb_build_object(
        'id', o.id, 'kind', o.kind, 'status', o.status, 'total', o.total, 'note', o.note,
        'created_at', o.created_at, 'decided_at', o.decided_at, 'reject_reason', o.reject_reason,
        'transfer_path', o.transfer_path,
        'tracks', coalesce((select jsonb_agg(jsonb_build_object(
                'id', t.id, 'position', t.position,
                'track_name', coalesce(t.final_track_name, t.track_name),
                'artist_name', coalesce(t.final_artist_name, t.artist_name),
                'explicit', coalesce(t.final_explicit, t.explicit),
                'genre', coalesce(t.final_genre, t.genre),
                'platforms', coalesce(t.final_platforms, t.platforms),
                'speed', t.speed, 'due_date', coalesce(t.final_release_date, t.due_date),
                'price', t.price, 'discount_pct', t.discount_pct, 'discount_amount', t.discount_amount,
                'status', t.status, 'upload_state', t.upload_state,
                'store_links', t.store_links, 'live_at', t.live_at,
                'isrc', t.isrc, 'upc', t.upc, 'meta_note', t.meta_note,
                'cover_path', t.cover_path)
                order by t.position) from frts_track_items t where t.order_id = o.id), '[]'::jsonb),
        'beat', (select jsonb_build_object('id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key,
                                           'genre', b.genre, 'wav_path', b.wav_path, 'stems_path', b.stems_path)
                 from frts_beat_items bi join frts_beats b on b.id = bi.beat_id where bi.order_id = o.id),
        'custom', (select jsonb_build_object('name', bi.custom_name, 'whatsapp', bi.custom_whatsapp)
                   from frts_beat_items bi where bi.order_id = o.id),
        'messages', coalesce((select jsonb_agg(jsonb_build_object('id', m.id, 'body', m.body,
                'created_at', m.created_at, 'read_at', m.read_at) order by m.created_at)
                from frts_messages m where m.order_id = o.id), '[]'::jsonb)
    );
end $$;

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
        from frts_beats b where b.active), '[]'::jsonb);
end $$;

create or replace function frts_purchases(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', p.id, 'beat_id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key,
        'genre', b.genre, 'wav_path', b.wav_path, 'stems_path', b.stems_path,
        'delivered_at', p.delivered_at) order by p.delivered_at desc)
        from frts_purchases p join frts_beats b on b.id = p.beat_id
        where p.device_id = d.id), '[]'::jsonb);
end $$;

create or replace function frts_messages(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'order_id', m.order_id, 'body', m.body, 'created_at', m.created_at,
        'read_at', m.read_at) order by m.created_at desc)
        from frts_messages m where m.device_id = d.id and m.body <> 'received'), '[]'::jsonb);
end $$;

create or replace function frts_messages_read(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; n int;
begin
    d := _frts_device(p_key, null);
    update frts_messages set read_at = now() where device_id = d.id and read_at is null;
    get diagnostics n = row_count;
    return jsonb_build_object('read', n);
end $$;

create or replace function frts_artist_list(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object('id', a.id, 'artist_name', a.artist_name,
        'spotify_url', a.spotify_url, 'apple_url', a.apple_url) order by a.created_at desc)
        from frts_artist_profiles a where a.device_id = d.id), '[]'::jsonb);
end $$;

create or replace function frts_artist_save(p_key text, p_name text, p_spotify text default null, p_apple text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; a frts_artist_profiles;
begin
    d := _frts_device(p_key, null);
    if coalesce(btrim(p_name), '') = '' then raise exception 'name_required'; end if;
    insert into frts_artist_profiles (device_id, artist_name, spotify_url, apple_url)
    values (d.id, btrim(p_name), nullif(btrim(coalesce(p_spotify, '')), ''), nullif(btrim(coalesce(p_apple, '')), ''))
    returning * into a;
    return jsonb_build_object('id', a.id);
end $$;

create or replace function frts_latest_release(p_app text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare r frts_releases;
begin
    select * into r from frts_releases where app = p_app order by version_code desc limit 1;
    if r.id is null then return '{}'::jsonb; end if;
    return jsonb_build_object('version_code', r.version_code, 'version_name', r.version_name,
        'apk_url', r.apk_url, 'sha256', r.sha256, 'notes', r.notes);
end $$;
