-- 0027: the admin side needs the full device key to tell that client's phone
-- something changed on the live channel; the short key stays for display.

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
        'mix', coalesce((select jsonb_agg(jsonb_build_object(
                'id', mi.id, 'position', mi.position, 'song_name', mi.song_name,
                'audio_path', mi.audio_path, 'audio_parts', mi.audio_parts,
                'price', mi.price) order by mi.position)
                from frts_mix_items mi where mi.order_id = o.id), '[]'::jsonb),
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
