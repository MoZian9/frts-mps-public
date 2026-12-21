-- Admin API. Email + password, a token per session, and every action records who did it.

create or replace function _frts_admin(p_token text)
returns frts_admins language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    select ad.* into a from frts_admin_sessions s join frts_admins ad on ad.id = s.admin_id
    where s.token = p_token;
    if a.id is null then raise exception 'not_authenticated'; end if;
    update frts_admin_sessions set last_seen_at = now() where token = p_token;
    update frts_admins set last_seen_at = now() where id = a.id;
    return a;
end $$;

create or replace function frts_admin_login(p_email text, p_password text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; t text; others text;
begin
    select * into a from frts_admins where lower(email) = lower(btrim(coalesce(p_email, '')));
    if a.id is null or a.pass_hash <> crypt(coalesce(p_password, ''), a.pass_hash) then
        raise exception 'bad_credentials';
    end if;
    t := encode(gen_random_bytes(32), 'hex');
    insert into frts_admin_sessions (token, admin_id) values (t, a.id);
    select string_agg(distinct ad.name, ', ') into others
    from frts_admin_sessions s join frts_admins ad on ad.id = s.admin_id
    where s.admin_id <> a.id and s.last_seen_at > now() - interval '10 minutes';
    update frts_admins set last_seen_at = now() where id = a.id;
    return jsonb_build_object('token', t, 'name', a.name, 'email', a.email, 'others', others);
end $$;

create or replace function frts_admin_check(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return jsonb_build_object('name', a.name, 'email', a.email);
end $$;

create or replace function frts_admin_logout(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
begin
    delete from frts_admin_sessions where token = p_token;
    return jsonb_build_object('ok', true);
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

-- Admin edits become the authoritative values, before or after approval.
create or replace function frts_admin_item_edit(p_token text, p_item_id uuid, p_patch jsonb)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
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
        updated_at = now()
    where id = p_item_id returning * into t;
    return jsonb_build_object('ok', true, 'item_id', t.id);
end $$;

-- Approve or reject once. Approval is the trigger for the upload: the item is
-- queued in the same transaction, with the admin's values as the final ones.
create or replace function frts_admin_decide(p_token text, p_order_id uuid, p_decision text, p_reason text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; o frts_orders; n int := 0; b frts_beat_items;
begin
    a := _frts_admin(p_token);
    select * into o from frts_orders where id = p_order_id for update;
    if o.id is null then raise exception 'not_found'; end if;
    if o.status <> 'pending_review' then raise exception 'already_handled'; end if;

    if p_decision = 'approve' then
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
        update frts_orders set status = 'approved', decided_by = a.id, decided_at = now(), updated_at = now()
        where id = o.id;
        insert into frts_messages (device_id, order_id, admin_id, body)
        values (o.device_id, o.id, a.id, 'approved');
        return jsonb_build_object('ok', true, 'queued', n);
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

-- Everything approved and not yet uploaded, cheapest query in the system.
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
            'approved_at', o.decided_at, 'upload_state', t.upload_state)
            order by coalesce(t.final_release_date, t.due_date), o.decided_at)
        from frts_track_items t join frts_orders o on o.id = t.order_id
        where t.status = 'approved' and coalesce(t.upload_state, 'queued') in ('queued', 'failed')
    ), '[]'::jsonb);
end $$;

-- The uploader writes back where the track got to.
create or replace function frts_admin_writeback(p_token text, p_item_id uuid, p_state text,
    p_isrc text default null, p_upc text default null, p_links jsonb default null,
    p_error text default null, p_note text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; t frts_track_items;
begin
    a := _frts_admin(p_token);
    select * into t from frts_track_items where id = p_item_id;
    if t.id is null then raise exception 'not_found'; end if;
    update frts_track_items set
        upload_state = case when p_state = 'failed' then 'failed' else 'uploaded' end,
        status = case p_state
                    when 'in_review' then 'in_review'
                    when 'platforms_approved' then 'platforms_approved'
                    when 'released' then 'released'
                    else t.status end,
        uploaded_at = case when p_state = 'failed' then uploaded_at else coalesce(uploaded_at, now()) end,
        isrc = coalesce(nullif(btrim(coalesce(p_isrc, '')), ''), isrc),
        upc = coalesce(nullif(btrim(coalesce(p_upc, '')), ''), upc),
        store_links = coalesce(p_links, store_links),
        live_at = case when p_state = 'released' then coalesce(live_at, now()) else live_at end,
        upload_error = case when p_state = 'failed' then nullif(btrim(coalesce(p_error, '')), '') else null end,
        meta_note = coalesce(nullif(btrim(coalesce(p_note, '')), ''), meta_note),
        updated_at = now()
    where id = p_item_id returning * into t;
    return jsonb_build_object('ok', true);
end $$;

create or replace function frts_admin_message(p_token text, p_device_id uuid, p_body text, p_order_id uuid default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; m frts_messages;
begin
    a := _frts_admin(p_token);
    if coalesce(btrim(coalesce(p_body, '')), '') = '' then raise exception 'empty_message'; end if;
    insert into frts_messages (device_id, order_id, admin_id, body)
    values (p_device_id, p_order_id, a.id, btrim(p_body)) returning * into m;
    return jsonb_build_object('id', m.id);
end $$;

create or replace function frts_admin_clients(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'device_id', d.id, 'phone', d.phone, 'key', left(d.device_key, 8),
        'created_at', d.created_at, 'last_seen_at', d.last_seen_at, 'blocked', d.blocked,
        'orders', (select count(*) from frts_orders o where o.device_id = d.id),
        'purchases', (select count(*) from frts_purchases p where p.device_id = d.id))
        order by d.last_seen_at desc) from frts_devices d), '[]'::jsonb);
end $$;

create or replace function frts_admin_beats(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key, 'genre', b.genre,
        'sample_path', b.sample_path, 'wav_path', b.wav_path, 'stems_path', b.stems_path,
        'active', b.active, 'sold', b.sold, 'sort', b.sort, 'created_at', b.created_at)
        order by b.sort, b.created_at desc) from frts_beats b), '[]'::jsonb);
end $$;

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
            sold = coalesce((p_beat->>'sold')::boolean, sold),
            sort = coalesce(nullif(p_beat->>'sort', '')::int, sort)
        where id = (p_beat->>'id')::uuid returning * into b;
    else
        if coalesce(btrim(coalesce(p_beat->>'title', '')), '') = '' then raise exception 'title_required'; end if;
        insert into frts_beats (title, bpm, music_key, genre, sample_path, wav_path, stems_path, sort)
        values (btrim(p_beat->>'title'), nullif(p_beat->>'bpm', '')::int,
                nullif(btrim(coalesce(p_beat->>'music_key', '')), ''),
                nullif(btrim(coalesce(p_beat->>'genre', '')), ''),
                nullif(btrim(coalesce(p_beat->>'sample_path', '')), ''),
                nullif(btrim(coalesce(p_beat->>'wav_path', '')), ''),
                nullif(btrim(coalesce(p_beat->>'stems_path', '')), ''),
                coalesce(nullif(p_beat->>'sort', '')::int, 0))
        returning * into b;
    end if;
    return jsonb_build_object('id', b.id);
end $$;

create or replace function frts_admin_beat_sold(p_token text, p_id uuid, p_sold boolean)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    update frts_beats set sold = p_sold,
        sold_device_id = case when p_sold then sold_device_id else null end,
        sold_order_id = case when p_sold then sold_order_id else null end
    where id = p_id;
    return jsonb_build_object('ok', true);
end $$;

create or replace function frts_admin_prices(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_object_agg(key, amount) from frts_prices), '{}'::jsonb);
end $$;

create or replace function frts_admin_price_set(p_token text, p_key text, p_amount int)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    if p_amount < 0 then raise exception 'bad_amount'; end if;
    insert into frts_prices (key, amount, updated_at) values (p_key, p_amount, now())
    on conflict (key) do update set amount = excluded.amount, updated_at = now();
    return jsonb_build_object('ok', true);
end $$;

create or replace function frts_admin_platforms(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object('id', id, 'name', name, 'active', active, 'sort', sort)
        order by sort, name) from frts_platforms), '[]'::jsonb);
end $$;

create or replace function frts_admin_platform_save(p_token text, p_id int, p_name text, p_active boolean, p_sort int default 0)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    if p_id is null or p_id = 0 then
        insert into frts_platforms (name, active, sort) values (btrim(p_name), coalesce(p_active, true), coalesce(p_sort, 0));
    else
        update frts_platforms set name = coalesce(nullif(btrim(coalesce(p_name, '')), ''), name),
            active = coalesce(p_active, active), sort = coalesce(p_sort, sort) where id = p_id;
    end if;
    return jsonb_build_object('ok', true);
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
        'unread_messages', (select count(*) from frts_messages where body <> 'received' and read_at is null)
    );
end $$;
