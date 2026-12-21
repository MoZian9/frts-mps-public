-- 0073: the Spotify confirmation code that has to sit in the artist's bio
-- while the distributor verifies ownership. One set per track, because the
-- artist belongs to the track, and only meaningful when that artist already
-- has a Spotify profile.

alter table frts_track_items add column if not exists spotify_confirm_code text;
alter table frts_track_items add column if not exists spotify_confirm_expires_at timestamptz;
alter table frts_track_items add column if not exists spotify_confirm_artist_uri text;

create or replace function frts_admin_item_edit(p_token text, p_item_id uuid, p_patch jsonb)
returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare a frts_admins; t frts_track_items;
begin
    a := _frts_admin(p_token);
    select * into t from frts_track_items where id = p_item_id;
    if t.id is null then raise exception 'not_found'; end if;
    update frts_track_items set
        final_track_name   = coalesce(nullif(btrim(coalesce(p_patch->>'track_name', '')), ''), coalesce(final_track_name, track_name)),
        final_artist_name  = coalesce(nullif(btrim(coalesce(p_patch->>'artist_name', '')), ''), coalesce(final_artist_name, artist_name)),
        final_explicit     = coalesce((p_patch->>'explicit')::boolean, coalesce(final_explicit, explicit)),
        final_genre        = coalesce(nullif(btrim(coalesce(p_patch->>'genre', '')), ''), coalesce(final_genre, genre)),
        final_platforms    = coalesce((select array_agg(value) from jsonb_array_elements_text(p_patch->'platforms')),
                                      coalesce(final_platforms, platforms)),
        final_has_profile  = coalesce((p_patch->>'has_profile')::boolean, coalesce(final_has_profile, has_profile)),
        final_spotify_url  = coalesce(nullif(btrim(coalesce(p_patch->>'spotify_url', '')), ''), coalesce(final_spotify_url, spotify_url)),
        final_apple_url    = coalesce(nullif(btrim(coalesce(p_patch->>'apple_url', '')), ''), coalesce(final_apple_url, apple_url)),
        final_release_date = coalesce(nullif(p_patch->>'release_date', '')::date, coalesce(final_release_date, due_date)),
        audio_language = coalesce(nullif(btrim(coalesce(p_patch->>'language', '')), ''), audio_language),
        secondary_genre = coalesce(nullif(btrim(coalesce(p_patch->>'secondary_genre', '')), ''), secondary_genre),
        instrumental = coalesce((p_patch->>'instrumental')::boolean, instrumental),
        version_type = coalesce(nullif(btrim(coalesce(p_patch->>'version_type', '')), ''), version_type),
        version_note = coalesce(nullif(btrim(coalesce(p_patch->>'version_note', '')), ''), version_note),
        featured_artist = coalesce(nullif(btrim(coalesce(p_patch->>'featured_artist', '')), ''), featured_artist),
        songwriter = coalesce(nullif(btrim(coalesce(p_patch->>'songwriter', '')), ''), songwriter),
        -- These three can be cleared, so an explicit empty value wins.
        spotify_confirm_code = case when p_patch ? 'spotify_confirm_code'
                                    then nullif(btrim(coalesce(p_patch->>'spotify_confirm_code', '')), '') else spotify_confirm_code end,
        spotify_confirm_expires_at = case when p_patch ? 'spotify_confirm_expires_at'
                                    then nullif(p_patch->>'spotify_confirm_expires_at', '')::timestamptz else spotify_confirm_expires_at end,
        spotify_confirm_artist_uri = case when p_patch ? 'spotify_confirm_artist_uri'
                                    then nullif(btrim(coalesce(p_patch->>'spotify_confirm_artist_uri', '')), '') else spotify_confirm_artist_uri end,
        updated_at = now()
    where id = p_item_id returning * into t;
    return jsonb_build_object('ok', true, 'item_id', t.id);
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
                'spotify_confirm_code', t.spotify_confirm_code, 'spotify_confirm_expires_at', t.spotify_confirm_expires_at, 'spotify_confirm_artist_uri', t.spotify_confirm_artist_uri, 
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
end $function$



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
                'spotify_confirm_code', t.spotify_confirm_code, 'spotify_confirm_expires_at', t.spotify_confirm_expires_at, 'spotify_confirm_artist_uri', t.spotify_confirm_artist_uri, 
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
end $function$


