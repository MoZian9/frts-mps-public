-- 0033: the client links his own devices. The studio no longer issues anything.
alter table frts_devices add column if not exists account_id uuid;
update frts_devices set account_id = id where account_id is null;

create table if not exists frts_client_codes (
    code text primary key,
    device_id uuid not null references frts_devices(id) on delete cascade,
    account_id uuid not null,
    created_at timestamptz not null default now(),
    expires_at timestamptz not null,
    used_at timestamptz
);
alter table frts_client_codes enable row level security;

-- His own code, for his own other device. Six digits, ten minutes, one use.
create or replace function frts_client_pair_code(p_key text)
returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $$
declare d frts_devices; v_code text; i int := 0;
begin
    d := _frts_device(p_key, null);
    delete from frts_client_codes where device_id = d.id and (used_at is not null or expires_at < now());
    select code into v_code from frts_client_codes
      where device_id = d.id and used_at is null and expires_at > now()
      order by created_at desc limit 1;
    if v_code is null then
        loop
            v_code := lpad((floor(random() * 900000) + 100000)::int::text, 6, '0');
            begin
                insert into frts_client_codes (code, device_id, account_id, expires_at)
                values (v_code, d.id, coalesce(d.account_id, d.id), now() + interval '10 minutes');
                exit;
            exception when unique_violation then
                i := i + 1;
                if i > 20 then raise exception 'code_failed'; end if;
            end;
        end loop;
    end if;
    return jsonb_build_object('code', v_code,
        'expires_at', (select expires_at from frts_client_codes where code = v_code));
end $$;

-- Typing it on the other device joins that device to this account.
create or replace function frts_client_pair_redeem(p_key text, p_code text)
returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $$
declare d frts_devices; c frts_client_codes;
begin
    d := _frts_device(p_key, null);
    select * into c from frts_client_codes
      where code = btrim(coalesce(p_code, '')) and used_at is null and expires_at > now();
    if c.code is null then raise exception 'bad_code'; end if;
    if c.device_id = d.id then raise exception 'same_device'; end if;
    update frts_devices set account_id = c.account_id where id = d.id;
    update frts_client_codes set used_at = now() where code = c.code;
    return jsonb_build_object('ok', true, 'account_id', c.account_id);
end $$;

-- Leaving: this device goes back to being its own account, so it shows nothing
-- of the shared account, and the other device is untouched.
create or replace function frts_client_unlink(p_key text)
returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    update frts_devices set account_id = id where id = d.id;
    delete from frts_client_codes where device_id = d.id;
    return jsonb_build_object('ok', true);
end $$;

-- What his settings screen shows: the devices on this account and my code.
create or replace function frts_client_pair_state(p_key text)
returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $$
declare d frts_devices; acct uuid; n int;
begin
    d := _frts_device(p_key, null);
    acct := coalesce(d.account_id, d.id);
    select count(*) into n from frts_devices x where coalesce(x.account_id, x.id) = acct;
    return jsonb_build_object('devices', n, 'code', (select code from frts_client_codes
        where device_id = d.id and used_at is null and expires_at > now()
        order by created_at desc limit 1));
end $$;

CREATE OR REPLACE FUNCTION public.frts_messages(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', m.id, 'body', m.body, 'created_at', m.created_at, 'read_at', m.read_at,
        'attachment_path', m.attachment_path, 'attachment_name', m.attachment_name,
        'attachment_mime', m.attachment_mime, 'attachment_bytes', m.attachment_bytes,
        'attachment_duration_ms', m.attachment_duration_ms,
        'is_system', coalesce(m.is_system, false),
        'from_client', (m.admin_id is null and not coalesce(m.is_system, false))
        ) order by m.created_at)
        from frts_messages m
        where m.device_id = any((select array_agg(x.id) from frts_devices x where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id))) and not coalesce(m.hidden_for_device, false)), '[]'::jsonb);
end $function$
;

CREATE OR REPLACE FUNCTION public.frts_orders(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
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
            from frts_orders o where o.device_id = any((select array_agg(x.id) from frts_devices x where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id)))
        ) s), '[]'::jsonb);
end $function$
;

CREATE OR REPLACE FUNCTION public.frts_order(p_key text, p_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices; o frts_orders;
begin
    d := _frts_device(p_key, null);
    select * into o from frts_orders where id = p_id and device_id = any((select array_agg(x.id) from frts_devices x where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id)));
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
                'songwriter_name', t.songwriter_name)
                order by t.position) from frts_track_items t where t.order_id = o.id), '[]'::jsonb),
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
;

CREATE OR REPLACE FUNCTION public.frts_purchases(p_key text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', p.id, 'beat_id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key,
        'genre', b.genre, 'wav_path', b.wav_path, 'stems_path', b.stems_path,
        'delivered_at', p.delivered_at) order by p.delivered_at desc)
        from frts_purchases p join frts_beats b on b.id = p.beat_id
        where p.device_id = any((select array_agg(x.id) from frts_devices x where coalesce(x.account_id, x.id) = coalesce(d.account_id, d.id)))), '[]'::jsonb);
end $function$
;
