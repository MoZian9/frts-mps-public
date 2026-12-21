-- 0068 — the rights holders of a track: a role and a name each, many of them,
-- saved with the request and shown to the studio.
create table if not exists public.frts_track_writers (
    id uuid primary key default gen_random_uuid(),
    item_id uuid not null references public.frts_track_items(id) on delete cascade,
    position int not null default 1,
    role text not null default 'music_lyrics',
    name text not null,
    created_at timestamptz not null default now()
);
create index if not exists frts_track_writers_item on public.frts_track_writers(item_id);

CREATE OR REPLACE FUNCTION public.frts_order_create_inner(p_key text, p_kind text, p_items jsonb, p_shot text DEFAULT NULL::text, p_note text DEFAULT NULL::text, p_is_album boolean DEFAULT false, p_album_date text DEFAULT NULL::text, p_album_speed text DEFAULT NULL::text, p_lang text DEFAULT NULL::text, p_album_name text DEFAULT NULL::text, p_album_cover text DEFAULT NULL::text, p_album_version text DEFAULT NULL::text, p_album_version_note text DEFAULT NULL::text, p_attested boolean DEFAULT false)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare
    d frts_devices;
    o frts_orders;
    it jsonb;
    i int := 0;
    v_speed text;
    v_price int;
    v_due date;
    v_total int := 0;
    v_pct int := 0;
    v_disc int := 0;
    v_cheap uuid;
    v_cheap_price int;
    v_all_asap boolean;
    v_any_24 boolean;
    v_beat frts_beats;
    v_platforms text[];
    v_pname text;
    v_album boolean := coalesce(p_is_album, false);
    v_album_date date;
    v_days int;
    v_album_name text;
    v_album_cover text;
    v_album_version text;
    v_album_note text;
    v_obj jsonb;
begin
    d := _frts_device(p_key, null);
    if d.blocked then raise exception 'blocked'; end if;

    -- The app sends the items as an array, and these branches read one object:
    -- take the first element when it is an array so both shapes work.
    v_obj := case
        when p_items is null then '{}'::jsonb
        when jsonb_typeof(p_items) = 'array' then coalesce(p_items->0, '{}'::jsonb)
        else p_items end;

    if p_kind = 'track' then
        -- The declarations are recorded with the order. The app already refuses
        -- to send without them; the server keeps the record either way, so a
        -- build that predates the block is never blocked from ordering.
        if p_items is null or jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) = 0 then
            raise exception 'no_items';
        end if;
        -- An album is one release: it carries one date for every track in it.
        if v_album and jsonb_array_length(p_items) > 1 then
            if jsonb_array_length(p_items) > 20 then raise exception 'album_too_many'; end if;
            -- An album carries its own name, artwork and version, separate from
            -- each track's.
            v_album_name := nullif(btrim(coalesce(p_album_name, '')), '');
            v_album_cover := nullif(btrim(coalesce(p_album_cover, '')), '');
            v_album_version := coalesce(nullif(btrim(coalesce(p_album_version, '')), ''), 'standard');
            v_album_note := nullif(btrim(coalesce(p_album_version_note, '')), '');
            if v_album_name is null then raise exception 'album_name_required'; end if;
            if v_album_cover is null then raise exception 'album_cover_required'; end if;
            v_album_date := nullif(btrim(coalesce(p_album_date, '')), '')::date;
            if coalesce(nullif(btrim(coalesce(p_album_speed, '')), ''), '') = 'speed_pick'
               and v_album_date is null then
                raise exception 'album_date_required';
            end if;
            if v_album_date is not null and v_album_date < current_date + 6 then
                raise exception 'date_too_soon';
            end if;
        end if;
        insert into frts_orders (device_id, kind, status, transfer_path, note, is_test, is_album,
                                 album_date, album_name, album_cover_path, album_version, album_version_note,
                                 attested, attested_at)
        values (d.id, 'track', 'pending_review', p_shot, p_note, d.is_test, v_album, v_album_date,
                v_album_name, v_album_cover, v_album_version, v_album_note,
                coalesce(p_attested, false), case when coalesce(p_attested, false) then now() end)
        returning * into o;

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

            -- An album carries one speed and one date for every track in it.
            v_speed := coalesce(nullif(btrim(coalesce(p_album_speed, '')), ''), it->>'speed');

            if v_speed = 'speed_pick' then
                -- He picked the date himself. Settled: a picked date is a flat
                -- 50 from the earliest allowed date onward, not a distance ladder.
                v_due := coalesce(v_album_date, nullif(it->>'due_date', '')::date);
                if v_due is null then raise exception 'date_required'; end if;
                if v_due < current_date + 6 then raise exception 'date_too_soon'; end if;
                v_days := v_due - current_date;
                v_price := coalesce((select amount from frts_prices where key = 'speed_pick'), 50);
                if v_price is null then raise exception 'price_missing'; end if;
            else
                select amount into v_price from frts_prices where key = v_speed;
                if v_price is null then raise exception 'unknown_speed:%', v_speed; end if;
                -- The clock for every tier starts when the studio accepts, not
                -- when the client sends, so nothing is promised here.
                v_due := null;
                if v_album_date is not null then v_due := v_album_date; end if;
            end if;

            insert into frts_track_items (
                order_id, position, track_name, artist_name, explicit, genre, platforms,
                has_profile, spotify_url, apple_url, speed, due_date, price,
                audio_path, cover_path, audio_bytes, cover_bytes, audio_parts,
                audio_language, secondary_genre, instrumental, version_type, version_note,
                featured_artist, songwriter,
                featured_has_profile, featured_spotify_url, featured_apple_url,
                songwriter_role, songwriter_name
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
                coalesce(nullif(btrim(coalesce(it->>'songwriter', '')), ''), 'original'),
                coalesce((it->>'featured_has_profile')::boolean, false),
                nullif(btrim(coalesce(it->>'featured_spotify_url', '')), ''),
                nullif(btrim(coalesce(it->>'featured_apple_url', '')), ''),
                coalesce(nullif(btrim(coalesce(it->>'songwriter_role', '')), ''), 'composer'),
                nullif(btrim(coalesce(it->>'songwriter_name', '')), '')
            );
            -- Every artist on the track: the main one first, then the featured
            -- ones he added, each with his own profile answer and links.
            insert into frts_track_artists (item_id, position, role, name, has_profile, spotify_url, apple_url)
            select ti.id, a.ord, coalesce(nullif(btrim(coalesce(a.obj->>'role', '')), ''), 'main'),
                   btrim(coalesce(a.obj->>'name', '')), coalesce((a.obj->>'has_profile')::boolean, false),
                   nullif(btrim(coalesce(a.obj->>'spotify_url', '')), ''),
                   nullif(btrim(coalesce(a.obj->>'apple_url', '')), '')
            from frts_track_items ti,
                 jsonb_array_elements(coalesce(it->'artists', '[]'::jsonb)) with ordinality as a(obj, ord)
            where ti.order_id = o.id and ti.position = i
              and coalesce(btrim(coalesce(a.obj->>'name', '')), '') <> '';
            -- The rights holders of the track: a role and a name each, as many
            -- as he added, saved in the order he added them.
            insert into frts_track_writers (item_id, position, role, name)
            select ti.id, w.ord, coalesce(nullif(btrim(coalesce(w.obj->>'role', '')), ''), 'music_lyrics'),
                   btrim(coalesce(w.obj->>'name', ''))
            from frts_track_items ti,
                 jsonb_array_elements(coalesce(it->'writers', '[]'::jsonb)) with ordinality as w(obj, ord)
            where ti.order_id = o.id and ti.position = i
              and coalesce(btrim(coalesce(w.obj->>'name', '')), '') <> '';
        end loop;

        select id, price into v_cheap, v_cheap_price
        from frts_track_items where order_id = o.id order by price asc, position asc limit 1;
        select bool_and(speed in ('speed_asap')), bool_or(speed in ('speed_asap'))
        into v_all_asap, v_any_24 from frts_track_items where order_id = o.id;

        -- Settled: two tracks or more get a discount on exactly one track, the
        -- cheapest. 35% when every track is on the 6-to-48-hour option, 25%
        -- otherwise. One track alone pays its own price.
        if (select count(*) from frts_track_items where order_id = o.id) >= 2 then
            if v_all_asap then v_pct := 35; else v_pct := 25; end if;
        end if;

        -- The discount is a multi-track rule: a single track pays its own price.
        if v_pct > 0 and (select count(*) from frts_track_items where order_id = o.id) > 1 then
            v_disc := round(v_cheap_price * v_pct / 100.0);
            update frts_track_items set discount_pct = v_pct, discount_amount = v_disc where id = v_cheap;
        end if;

        select coalesce(sum(price), 0) - coalesce(sum(discount_amount), 0) into v_total
        from frts_track_items where order_id = o.id;
        update frts_orders set total = v_total where id = o.id;

    elsif p_kind = 'mix' then
        -- Mixing and mastering is a service request, the same shape as a custom
        -- beat: the client fills the form and the studio answers him here. No
        -- upload, no per-song list, and nothing charged on a guess.
        if coalesce(btrim(v_obj->>'name'), '') = '' then raise exception 'name_required'; end if;
        if coalesce(btrim(v_obj->>'whatsapp'), '') = '' then raise exception 'whatsapp_required'; end if;
        v_days := coalesce(nullif(btrim(coalesce(v_obj->>'song_count', '')), '')::int, 0);
        if v_days < 1 then raise exception 'song_count_required'; end if;
        insert into frts_orders (device_id, kind, status, note, total, is_test)
        values (d.id, 'mix', 'pending_review', p_note, 0, d.is_test) returning * into o;
        insert into frts_service_requests (order_id, name, whatsapp, song_count, notes)
        values (o.id, btrim(v_obj->>'name'), btrim(v_obj->>'whatsapp'), v_days, p_note);

    elsif p_kind = 'beat' then
        select * into v_beat from frts_beats where id = (v_obj->>'beat_id')::uuid;
        if v_beat.id is null or not v_beat.active then raise exception 'beat_not_found'; end if;
        if v_beat.sold then raise exception 'beat_sold'; end if;
        select amount into v_price from frts_prices where key = 'beat_ready';
        insert into frts_orders (device_id, kind, status, transfer_path, note, total, is_test)
        values (d.id, 'beat', 'pending_review', p_shot, p_note, v_price, d.is_test) returning * into o;
        insert into frts_beat_items (order_id, beat_id, price) values (o.id, v_beat.id, v_price);

    elsif p_kind = 'package' then
        -- A package always carries the beat and the mix and master, and he adds
        -- at least one more. The per-item price is never shown to him, only the
        -- running total.
        v_platforms := array(select jsonb_array_elements_text(coalesce(v_obj->'services', '[]'::jsonb)));
        if coalesce(array_length(v_platforms, 1), 0) < 2 then raise exception 'fixed_services_required'; end if;
        if array_length(v_platforms, 1) > 5 then raise exception 'too_many_services'; end if;
        if not ('beat' = any(v_platforms)) or not ('mix' = any(v_platforms)) then
            raise exception 'fixed_services_required';
        end if;
        foreach v_pname in array v_platforms loop
            if v_pname not in ('beat', 'recording', 'mix', 'poster', 'platform') then
                raise exception 'unknown_service:%', v_pname;
            end if;
        end loop;
        if coalesce(btrim(v_obj->>'name'), '') = '' then raise exception 'name_required'; end if;
        if coalesce(btrim(v_obj->>'whatsapp'), '') = '' then raise exception 'whatsapp_required'; end if;
        insert into frts_orders (device_id, kind, status, note, total, is_test)
        values (d.id, 'package', 'pending_review', p_note, 0, d.is_test) returning * into o;
        insert into frts_package_requests (order_id, name, whatsapp, notes)
        values (o.id, btrim(v_obj->>'name'), btrim(v_obj->>'whatsapp'), p_note);
        -- The beat and the mix and master are one bundle at one server-side
        -- price; anything else he adds is charged on top of it.
        select amount into v_price from frts_prices where key = 'pkg_pair';
        if v_price is null then raise exception 'price_missing:pkg_pair'; end if;
        insert into frts_package_items (order_id, service_key, price)
        values (o.id, 'beat', v_price / 2), (o.id, 'mix', v_price - (v_price / 2));
        foreach v_pname in array v_platforms loop
            continue when v_pname in ('beat', 'mix');
            select amount into v_price from frts_prices where key = 'pkg_' || v_pname;
            if v_price is null then raise exception 'price_missing:%', v_pname; end if;
            insert into frts_package_items (order_id, service_key, price)
            values (o.id, v_pname, v_price);
        end loop;
        select coalesce(sum(price), 0) into v_total from frts_package_items where order_id = o.id;
        update frts_orders set total = v_total where id = o.id;

    elsif p_kind = 'custom' then
        if coalesce(btrim(v_obj->>'name'), '') = '' then raise exception 'name_required'; end if;
        if coalesce(btrim(v_obj->>'whatsapp'), '') = '' then raise exception 'whatsapp_required'; end if;
        select amount into v_price from frts_prices where key = 'custom_beat';
        insert into frts_orders (device_id, kind, status, note, total, is_test)
        values (d.id, 'custom', 'pending_review', p_note, v_price, d.is_test) returning * into o;
        insert into frts_beat_items (order_id, custom_name, custom_whatsapp, price)
        values (o.id, btrim(v_obj->>'name'), btrim(v_obj->>'whatsapp'), v_price);
    else
        raise exception 'bad_kind';
    end if;

    -- The acknowledgement goes out the moment any order lands: the same words
    -- in the client's thread and in the admin app, so he can see it went out.
    insert into frts_messages (device_id, order_id, body, is_system)
    select d.id, o.id, case when lower(coalesce(p_lang, 'ar')) like 'en%' then
        'Your order is in, thank you. We are reviewing it and will reply within an hour. If you want to add anything, write to us here and we will answer in the same place.'
    else
        'وصلنا طلبك، وشكراً لثقتك. بنراجعه وهنرد عليك خلال ساعة. لو عندك أي تفاصيل تحب تضيفها، اكتب لنا من هنا وهنرد عليك في نفس المكان.'
    end, true
    where not exists (select 1 from frts_messages m2 where m2.order_id = o.id and m2.is_system);
    -- The row is the truth for the total: a beat or custom order never goes
    -- through the track total, and it used to answer 0.
    return jsonb_build_object(
        'order_id', o.id,
        'total', (select total from frts_orders where id = o.id),
        'discount', v_disc, 'is_album', o.is_album);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_order(p_key text, p_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; o frts_orders;
begin
    d := _frts_device(p_key, null);
    select * into o from frts_orders where id = p_id and device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id));
    if o.id is null then raise exception 'not_found'; end if;
    return jsonb_build_object(
        'id', o.id, 'kind', o.kind, 'status', o.status, 'total', o.total, 'note', o.note,
        'created_at', o.created_at, 'decided_at', o.decided_at, 'reject_reason', o.reject_reason,
        'transfer_path', o.transfer_path,
        'is_album', o.is_album, 'album_date', o.album_date,
        'album_name', o.album_name, 'album_cover_path', o.album_cover_path,
        'album_version', o.album_version, 'album_version_note', o.album_version_note,
        'timing_note', o.timing_note, 'timing_set_at', o.timing_set_at,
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
                'cover_path', t.cover_path,
                'featured_has_profile', t.featured_has_profile,
                'featured_spotify_url', t.featured_spotify_url,
                'featured_apple_url', t.featured_apple_url,
                'songwriter_role', t.songwriter_role,
                'songwriter_name', t.songwriter_name,
                'writers', coalesce((select jsonb_agg(jsonb_build_object(
                        'role', w.role, 'name', w.name) order by w.position)
                        from frts_track_writers w where w.item_id = t.id), '[]'::jsonb))
                order by t.position) from frts_track_items t where t.order_id = o.id), '[]'::jsonb),
        'artists', coalesce((select jsonb_agg(jsonb_build_object(
                'item_position', ti.position, 'role', ta.role, 'name', ta.name,
                'has_profile', ta.has_profile, 'spotify_url', ta.spotify_url,
                'apple_url', ta.apple_url) order by ti.position, ta.position)
                from frts_track_artists ta join frts_track_items ti on ti.id = ta.item_id
                where ti.order_id = o.id), '[]'::jsonb),
        'service', (select jsonb_build_object('name', sr.name, 'whatsapp', sr.whatsapp,
                'song_count', sr.song_count, 'notes', sr.notes)
                from frts_service_requests sr where sr.order_id = o.id),
        'package', coalesce((select jsonb_agg(jsonb_build_object('key', pi.service_key, 'price', pi.price)
                order by pi.service_key) from frts_package_items pi where pi.order_id = o.id), '[]'::jsonb),
        'package_request', (select jsonb_build_object('name', pr.name, 'whatsapp', pr.whatsapp, 'notes', pr.notes)
                from frts_package_requests pr where pr.order_id = o.id),
        'beat', (select jsonb_build_object('id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key,
                                           'genre', b.genre, 'wav_path', b.wav_path, 'stems_path', b.stems_path)
                 from frts_beat_items bi join frts_beats b on b.id = bi.beat_id where bi.order_id = o.id),
        'custom', (select jsonb_build_object('name', bi.custom_name, 'whatsapp', bi.custom_whatsapp)
                   from frts_beat_items bi where bi.order_id = o.id),
        'messages', coalesce((select jsonb_agg(jsonb_build_object('id', m.id, 'body', m.body,
                'created_at', m.created_at, 'read_at', m.read_at) order by m.created_at)
                from frts_messages m where m.order_id = o.id), '[]'::jsonb)
    );
end $function$;

CREATE OR REPLACE FUNCTION public.frts_admin_order(p_token text, p_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare a frts_admins; o frts_orders; d frts_devices;
begin
    a := _frts_admin(p_token);
    select * into o from frts_orders where id = p_id;
    if o.id is null then raise exception 'not_found'; end if;
    select * into d from frts_devices where id = o.device_id;
    return jsonb_build_object(
        'id', o.id, 'kind', o.kind, 'status', o.status, 'total', o.total, 'note', o.note,
        'created_at', o.created_at, 'decided_at', o.decided_at, 'reject_reason', o.reject_reason,
        'decided_by', (select name from frts_admins where id = o.decided_by),
        'transfer_path', o.transfer_path,
        'device', jsonb_build_object('id', d.id, 'phone', d.phone, 'key', left(d.device_key, 8),
                                     'key_full', d.device_key,
                                     'created_at', d.created_at, 'last_seen_at', d.last_seen_at),
        'tracks', coalesce((select jsonb_agg(jsonb_build_object(
                'id', t.id, 'position', t.position,
                'track_name', coalesce(t.final_track_name, t.track_name),
                'artist_name', coalesce(t.final_artist_name, t.artist_name),
                'explicit', coalesce(t.final_explicit, t.explicit),
                'genre', coalesce(t.final_genre, t.genre),
                'platforms', coalesce(t.final_platforms, t.platforms),
                'has_profile', coalesce(t.final_has_profile, t.has_profile),
                'spotify_url', coalesce(t.final_spotify_url, t.spotify_url),
                'apple_url', coalesce(t.final_apple_url, t.apple_url),
                'release_date', coalesce(t.final_release_date, t.due_date),
                'language', t.audio_language, 'secondary_genre', t.secondary_genre,
                'instrumental', t.instrumental, 'version_type', t.version_type,
                'version_note', t.version_note, 'featured_artist', t.featured_artist,
                'songwriter', t.songwriter,
                'featured_has_profile', t.featured_has_profile,
                'featured_spotify_url', t.featured_spotify_url,
                'featured_apple_url', t.featured_apple_url,
                'songwriter_role', t.songwriter_role,
                'songwriter_name', t.songwriter_name,
                'writers', coalesce((select jsonb_agg(jsonb_build_object(
                        'role', w.role, 'name', w.name) order by w.position)
                        from frts_track_writers w where w.item_id = t.id), '[]'::jsonb),
                'speed', t.speed, 'due_date', t.due_date,
                'price', t.price, 'discount_pct', t.discount_pct, 'discount_amount', t.discount_amount,
                'audio_path', t.audio_path, 'cover_path', t.cover_path,
                'audio_bytes', t.audio_bytes, 'cover_bytes', t.cover_bytes, 'audio_parts', t.audio_parts,
                'status', t.status, 'upload_state', t.upload_state, 'upload_error', t.upload_error,
                'uploaded_at', t.uploaded_at, 'isrc', t.isrc, 'upc', t.upc,
                'store_links', t.store_links, 'live_at', t.live_at, 'meta_note', t.meta_note,
                'edited', (t.final_track_name is not null and t.final_track_name <> t.track_name)
                          or (t.final_artist_name is not null and t.final_artist_name <> t.artist_name))
                order by t.position) from frts_track_items t where t.order_id = o.id), '[]'::jsonb),
        'artists', coalesce((select jsonb_agg(jsonb_build_object(
                'item_position', ti.position, 'role', ta.role, 'name', ta.name,
                'has_profile', ta.has_profile, 'spotify_url', ta.spotify_url,
                'apple_url', ta.apple_url) order by ti.position, ta.position)
                from frts_track_artists ta join frts_track_items ti on ti.id = ta.item_id
                where ti.order_id = o.id), '[]'::jsonb),
        'service', (select jsonb_build_object('name', sr.name, 'whatsapp', sr.whatsapp,
                'song_count', sr.song_count, 'notes', sr.notes)
                from frts_service_requests sr where sr.order_id = o.id),
        'package', coalesce((select jsonb_agg(jsonb_build_object('key', pi.service_key, 'price', pi.price)
                order by pi.service_key) from frts_package_items pi where pi.order_id = o.id), '[]'::jsonb),
        'package_request', (select jsonb_build_object('name', pr.name, 'whatsapp', pr.whatsapp, 'notes', pr.notes)
                from frts_package_requests pr where pr.order_id = o.id),
        'beat', (select jsonb_build_object('id', b.id, 'title', b.title, 'wav_path', b.wav_path,
                                           'stems_path', b.stems_path, 'bpm', b.bpm)
                 from frts_beat_items bi join frts_beats b on b.id = bi.beat_id where bi.order_id = o.id),
        'custom', (select jsonb_build_object('name', bi.custom_name, 'whatsapp', bi.custom_whatsapp)
                   from frts_beat_items bi where bi.order_id = o.id),
        'messages', coalesce((select jsonb_agg(jsonb_build_object('id', m.id, 'body', m.body,
                'created_at', m.created_at, 'admin', (select name from frts_admins where id = m.admin_id))
                order by m.created_at) from frts_messages m where m.order_id = o.id and m.body <> 'received'), '[]'::jsonb)
    );
end $function$;
