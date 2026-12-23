-- 0075: a visitor is not a client. Reading no longer creates a device row;
-- the row is written on the first real action (a message, an order, a name).
create or replace function public._frts_device_peek(p_key text)
returns frts_devices
language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    if p_key is null or length(btrim(p_key)) < 8 then raise exception 'bad_device_key'; end if;
    select * into d from frts_devices where device_key = btrim(p_key);
    if d.id is null then
        -- a stand-in that is never written: the reads below return nothing for it
        d.device_key := btrim(p_key);
        d.blocked := false;
        d.created_at := now();
        d.last_seen_at := now();
    end if;
    return d;
end $$;


CREATE OR REPLACE FUNCTION public.frts_artist_list(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device_peek(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    return coalesce((select jsonb_agg(jsonb_build_object('id', a.id, 'artist_name', a.artist_name,
        'spotify_url', a.spotify_url, 'apple_url', a.apple_url) order by a.created_at desc)
        from frts_artist_profiles a
        join frts_devices dv on dv.id = a.device_id
        where coalesce(dv.account_id, dv.id) = v_acct), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_balance_my(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; v int;
begin
    d := _frts_device_peek(p_key, null);
    select coalesce(owed, 0) into v from frts_balances where account_id = coalesce(d.account_id, d.id);
    return jsonb_build_object('owed', coalesce(v, 0));
end $function$;

CREATE OR REPLACE FUNCTION public.frts_beats(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; v_price int;
begin
    d := _frts_device_peek(p_key, null);
    select amount into v_price from frts_prices where key = 'beat_ready';
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key, 'genre', b.genre,
        'sample_path', b.sample_path, 'wav_path', b.wav_path, 'stems_path', b.stems_path,
        'sold', b.sold, 'price', v_price, 'sort', b.sort)
        order by b.sort, b.created_at desc)
        from frts_beats b where b.active and coalesce(b.is_public, true)), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_client_devices(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device_peek(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', x.id,
        'key', left(x.device_key, 12),
        'name', coalesce(nullif(btrim(coalesce(x.name, '')), ''), x.phone, left(x.device_key, 8)),
        'platform', coalesce(x.platform, ''),
        'last_seen_at', x.last_seen_at,
        'current', x.id = d.id,
        'since', x.created_at)
        order by x.created_at)
        from frts_devices x where coalesce(x.account_id, x.id) = v_acct), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_client_notices(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device_peek(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', n.id, 'title', n.title, 'body', n.body, 'kind', n.kind, 'service', n.service,
        'amount_total', n.amount_total, 'amount_requested', n.amount_requested,
        'discount', n.discount, 'pay_amount', n.pay_amount, 'confirmed_at', n.confirmed_at,
        'created_at', n.created_at, 'read_at', n.read_at, 'hidden', n.hidden_for_device)
        order by n.created_at desc)
        from frts_notices n
        where n.target = 'all' or n.device_id in (select dv.id from frts_devices dv
              where coalesce(dv.account_id, dv.id) = v_acct)), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_client_pair_state(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; acct uuid; n int;
begin
    d := _frts_device_peek(p_key, null);
    acct := coalesce(d.account_id, d.id);
    select count(*) into n from frts_devices x where coalesce(x.account_id, x.id) = acct;
    return jsonb_build_object('devices', n, 'code', (select code from frts_client_codes
        where device_id = d.id and used_at is null and expires_at > now()
        order by created_at desc limit 1));
end $function$;

CREATE OR REPLACE FUNCTION public.frts_client_profile(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device_peek(p_key, null);
    return jsonb_build_object(
        'name', coalesce(d.name, ''),
        'phone', coalesce(d.phone, '')
    );
end $function$;

CREATE OR REPLACE FUNCTION public.frts_messages(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device_peek(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes,
        'attachment_duration_ms', m.attachment_duration_ms,
        'is_system', coalesce(m.is_system, false),
        'from_client', (m.admin_id is null and not coalesce(m.is_system, false))
        ) order by m.created_at)
        from frts_messages m
        where m.device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id)) and not coalesce(m.hidden_for_device, false)), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_mixes(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device_peek(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'title', m.title, 'artist', m.artist,
        'cover_path', m.cover_path, 'audio_path', m.audio_path,
        'created_at', m.created_at) order by m.sort, m.created_at desc)
        from frts_mixes m where m.active and coalesce(m.is_public, true)), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_order(p_key text, p_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; o frts_orders;
begin
    d := _frts_device_peek(p_key, null);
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
                'spotify_confirm_code', t.spotify_confirm_code, 'spotify_confirm_expires_at', t.spotify_confirm_expires_at, 'spotify_confirm_artist_uri', t.spotify_confirm_artist_uri, 'spotify_control_state', t.spotify_control_state, 'spotify_control_at', t.spotify_control_at, 'spotify_confirm_error', t.spotify_confirm_error, 'spotify_confirm_pressed_at', t.spotify_confirm_pressed_at, 'artist_google_email', t.artist_google_email, 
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

CREATE OR REPLACE FUNCTION public.frts_orders(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device_peek(p_key, null);
    return coalesce((
        select jsonb_agg(x order by x->>'created_at' desc) from (
            select jsonb_build_object(
                'id', o.id, 'kind', o.kind, 'status', o.status, 'total', o.total,
                'created_at', o.created_at, 'reject_reason', o.reject_reason,
                'is_album', o.is_album, 'timing_note', o.timing_note, 'album_date', o.album_date,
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
            from frts_orders o where o.device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id))
        ) s), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_pair_status(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; a frts_admins;
begin
    d := _frts_device_peek(p_key, null);
    if d.linked_admin_id is null then return jsonb_build_object('linked', false); end if;
    select * into a from frts_admins where id = d.linked_admin_id;
    return jsonb_build_object('linked', true, 'admin', a.name, 'linked_at', d.linked_at);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_promo_my(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; v_acct uuid; r jsonb;
begin
    d := _frts_device_peek(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    select jsonb_build_object('code', c.code, 'pct', c.pct,
               'uses_left', greatest(c.uses_per_customer - (select count(*) from frts_promo_uses u
                                                            where u.code_id = c.id and u.account_id = v_acct), 0),
               'expires_at', c.expires_at)
      into r
      from frts_customer_codes cc join frts_promo_codes c on c.id = cc.code_id
     where cc.account_id = v_acct and c.active
       and (c.expires_at is null or c.expires_at >= current_date)
     order by cc.activated_at desc limit 1;
    return coalesce(r, '{}'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.frts_purchases(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device_peek(p_key, null);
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
end $function$;
