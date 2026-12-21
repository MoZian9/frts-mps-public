-- 0014: the two things the admin sets when an order is approved.
--   * timing_note: a plain timing line the admin writes at approval and the
--     client sees on the order. The client can read it and never writes it.
--   * is_album: the client says whether several tracks are one album release or
--     separate singles. It rides on the order, and the uploader keeps the
--     client's track order for an album.

alter table frts_orders add column if not exists timing_note   text;
alter table frts_orders add column if not exists timing_set_at timestamptz;
alter table frts_orders add column if not exists is_album      boolean not null default false;

-- ------------------------------------------------------------------ client
drop function if exists frts_order_create(text, text, jsonb, text, text);

create or replace function frts_order_create(p_key text, p_kind text, p_items jsonb,
                                             p_shot text default null, p_note text default null,
                                             p_is_album boolean default false)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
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
    v_all_fast boolean;
    v_any_24 boolean;
    v_beat frts_beats;
    v_platforms text[];
    v_pname text;
    v_album boolean := coalesce(p_is_album, false);
begin
    d := _frts_device(p_key, null);
    if d.blocked then raise exception 'blocked'; end if;

    if p_kind = 'track' then
        if p_items is null or jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) = 0 then
            raise exception 'no_items';
        end if;
        insert into frts_orders (device_id, kind, status, transfer_path, note, is_test, is_album)
        values (d.id, 'track', 'pending_review', p_shot, p_note, d.is_test, v_album) returning * into o;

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
    return jsonb_build_object('order_id', o.id, 'total', coalesce(v_total, v_price),
                              'discount', v_disc, 'is_album', o.is_album);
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
                'is_album', o.is_album, 'timing_note', o.timing_note,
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
        'is_album', o.is_album, 'timing_note', o.timing_note, 'timing_set_at', o.timing_set_at,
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

-- ------------------------------------------------------------------ admin
drop function if exists frts_admin_decide(text, uuid, text, text);

create or replace function frts_admin_decide(p_token text, p_order_id uuid, p_decision text,
                                             p_reason text default null, p_timing text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; o frts_orders; n int := 0; b frts_beat_items; v_timing text;
begin
    a := _frts_admin(p_token);
    select * into o from frts_orders where id = p_order_id for update;
    if o.id is null then raise exception 'not_found'; end if;
    if o.status <> 'pending_review' then raise exception 'already_handled'; end if;

    if p_decision = 'approve' then
        v_timing := nullif(btrim(coalesce(p_timing, '')), '');
        if o.kind = 'track' then
            update frts_track_items set
                final_track_name   = coalesce(final_track_name, track_name),
                final_artist_name  = coalesce(final_artist_name, artist_name),
                final_explicit     = coalesce(final_explicit, explicit),
                final_genre        = coalesce(final_genre, genre),
                final_platforms    = coalesce(final_platforms, platforms),
                final_has_profile  = coalesce(final_has_profile, has_profile),
                final_spotify_url  = coalesce(final_spotify_url, spotify_url),
                final_apple_url    = coalesce(final_apple_url, apple_url),
                final_release_date = coalesce(final_release_date, due_date),
                status = 'approved', upload_state = 'queued', updated_at = now()
            where order_id = o.id and status = 'pending_review';
            get diagnostics n = row_count;
        elsif o.kind = 'beat' then
            select * into b from frts_beat_items where order_id = o.id;
            if b.beat_id is not null then
                update frts_beats set sold = true, sold_order_id = o.id, sold_device_id = o.device_id
                where id = b.beat_id;
                insert into frts_purchases (device_id, order_id, beat_id)
                values (o.device_id, o.id, b.beat_id);
            end if;
        end if;
        update frts_orders set status = 'approved', decided_by = a.id, decided_at = now(),
            timing_note = v_timing,
            timing_set_at = case when v_timing is null then timing_set_at else now() end,
            updated_at = now()
        where id = o.id;
        insert into frts_messages (device_id, order_id, admin_id, body)
        values (o.device_id, o.id, a.id, 'approved');
        return jsonb_build_object('ok', true, 'queued', n, 'timing_note', v_timing);
    elsif p_decision = 'reject' then
        if coalesce(btrim(coalesce(p_reason, '')), '') = '' then raise exception 'reason_required'; end if;
        update frts_track_items set status = 'rejected', updated_at = now()
        where order_id = o.id and status = 'pending_review';
        update frts_orders set status = 'rejected', reject_reason = btrim(p_reason),
            decided_by = a.id, decided_at = now(), updated_at = now() where id = o.id;
        insert into frts_messages (device_id, order_id, admin_id, body)
        values (o.device_id, o.id, a.id, btrim(p_reason));
        return jsonb_build_object('ok', true);
    else
        raise exception 'bad_decision';
    end if;
end $$;

-- The admin owns the timing line: it can be written at approval or corrected
-- later from the order screen. The client only ever reads it.
create or replace function frts_admin_set_timing(p_token text, p_order_id uuid, p_timing text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; o frts_orders; v_timing text;
begin
    a := _frts_admin(p_token);
    select * into o from frts_orders where id = p_order_id;
    if o.id is null then raise exception 'not_found'; end if;
    v_timing := nullif(btrim(coalesce(p_timing, '')), '');
    update frts_orders set timing_note = v_timing,
        timing_set_at = case when v_timing is null then null else now() end,
        updated_at = now()
    where id = o.id;
    return jsonb_build_object('ok', true, 'timing_note', v_timing);
end $$;

create or replace function frts_admin_orders(p_token text, p_kind text default null, p_status text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(x order by x->>'created_at' desc) from (
            select jsonb_build_object(
                'id', o.id, 'kind', o.kind, 'status', o.status, 'total', o.total,
                'created_at', o.created_at, 'decided_at', o.decided_at, 'reject_reason', o.reject_reason,
                'device_id', o.device_id, 'phone', d.phone,
                'device_key', left(d.device_key, 8),
                'is_album', o.is_album, 'timing_note', o.timing_note,
                'tracks', coalesce((select jsonb_agg(jsonb_build_object(
                        'id', t.id, 'track_name', t.track_name, 'artist_name', t.artist_name,
                        'status', t.status, 'speed', t.speed, 'due_date', t.due_date,
                        'upload_state', t.upload_state, 'price', t.price)
                        order by t.position) from frts_track_items t where t.order_id = o.id), '[]'::jsonb),
                'beat', (select b.title from frts_beat_items bi join frts_beats b on b.id = bi.beat_id where bi.order_id = o.id),
                'custom', (select bi.custom_name from frts_beat_items bi where bi.order_id = o.id)
            ) as x
            from frts_orders o join frts_devices d on d.id = o.device_id
            where (p_kind is null or o.kind = p_kind)
              and (p_status is null or o.status = p_status)
            order by o.created_at desc limit 300
        ) s), '[]'::jsonb);
end $$;

create or replace function frts_admin_order(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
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
        'is_album', o.is_album, 'timing_note', o.timing_note, 'timing_set_at', o.timing_set_at,
        'device', jsonb_build_object('id', d.id, 'phone', d.phone, 'key', left(d.device_key, 8),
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
        'beat', (select jsonb_build_object('id', b.id, 'title', b.title, 'wav_path', b.wav_path,
                                           'stems_path', b.stems_path, 'bpm', b.bpm)
                 from frts_beat_items bi join frts_beats b on b.id = bi.beat_id where bi.order_id = o.id),
        'custom', (select jsonb_build_object('name', bi.custom_name, 'whatsapp', bi.custom_whatsapp)
                   from frts_beat_items bi where bi.order_id = o.id),
        'messages', coalesce((select jsonb_agg(jsonb_build_object('id', m.id, 'body', m.body,
                'created_at', m.created_at, 'admin', (select name from frts_admins where id = m.admin_id))
                order by m.created_at) from frts_messages m where m.order_id = o.id and m.body <> 'received'), '[]'::jsonb)
    );
end $$;

create or replace function frts_admin_queue(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'item_id', t.id, 'order_id', o.id, 'position', t.position,
            'track_name', coalesce(t.final_track_name, t.track_name),
            'artist_name', coalesce(t.final_artist_name, t.artist_name),
            'explicit', coalesce(t.final_explicit, t.explicit),
            'genre', coalesce(t.final_genre, t.genre),
            'platforms', coalesce(t.final_platforms, t.platforms),
            'has_profile', coalesce(t.final_has_profile, t.has_profile),
            'spotify_url', coalesce(t.final_spotify_url, t.spotify_url),
            'apple_url', coalesce(t.final_apple_url, t.apple_url),
            'release_date', coalesce(t.final_release_date, t.due_date),
            'audio_path', t.audio_path, 'cover_path', t.cover_path, 'audio_parts', t.audio_parts,
            'language', t.audio_language, 'secondary_genre', t.secondary_genre,
            'instrumental', t.instrumental, 'version_type', t.version_type,
            'version_note', t.version_note, 'featured_artist', t.featured_artist,
            'songwriter', t.songwriter,
            'approved_at', o.decided_at,
            'timing_note', o.timing_note,
            'is_album', o.is_album,
            'album_position', t.position,
            'album_count', (select count(*) from frts_track_items x where x.order_id = o.id),
            'status', t.status,
            'upload_state', coalesce(t.upload_state, 'queued'),
            'uploaded_at', t.uploaded_at, 'live_at', t.live_at,
            'isrc', t.isrc, 'upc', t.upc, 'store_links', t.store_links,
            'upload_error', t.upload_error, 'meta_note', t.meta_note)
            order by case when coalesce(t.upload_state, 'queued') in ('queued', 'failed') then 0 else 1 end,
                     coalesce(t.uploaded_at, o.decided_at) desc)
        from frts_track_items t join frts_orders o on o.id = t.order_id
        where t.status in ('approved', 'in_review', 'platforms_approved', 'released')
          and not coalesce(o.is_test, false)
    ), '[]'::jsonb);
end $$;

-- An album is one release: the UPC belongs to the album, so writing it on one
-- track writes it on every track of that album. ISRC stays per track.
create or replace function frts_admin_writeback(p_token text, p_item_id uuid, p_state text,
    p_isrc text default null, p_upc text default null, p_links jsonb default null,
    p_error text default null, p_note text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; t frts_track_items; o frts_orders; v_upc text;
begin
    a := _frts_admin(p_token);
    select * into t from frts_track_items where id = p_item_id;
    if t.id is null then raise exception 'not_found'; end if;
    v_upc := nullif(btrim(coalesce(p_upc, '')), '');
    update frts_track_items set
        upload_state = case when p_state = 'failed' then 'failed' else 'uploaded' end,
        status = case p_state
                    when 'in_review' then 'in_review'
                    when 'platforms_approved' then 'platforms_approved'
                    when 'released' then 'released'
                    else t.status end,
        uploaded_at = case when p_state = 'failed' then uploaded_at else coalesce(uploaded_at, now()) end,
        isrc = coalesce(nullif(btrim(coalesce(p_isrc, '')), ''), isrc),
        upc = coalesce(v_upc, upc),
        store_links = coalesce(p_links, store_links),
        live_at = case when p_state = 'released' then coalesce(live_at, now()) else live_at end,
        upload_error = case when p_state = 'failed' then nullif(btrim(coalesce(p_error, '')), '') else null end,
        meta_note = coalesce(nullif(btrim(coalesce(p_note, '')), ''), meta_note),
        updated_at = now()
    where id = p_item_id returning * into t;

    if v_upc is not null then
        select * into o from frts_orders where id = t.order_id;
        if o.id is not null and o.is_album then
            update frts_track_items set upc = v_upc, updated_at = now()
            where order_id = o.id and id <> t.id;
        end if;
    end if;
    return jsonb_build_object('ok', true, 'is_album', coalesce(o.is_album, false));
end $$;

grant execute on function frts_admin_set_timing(text, uuid, text) to anon, authenticated;
