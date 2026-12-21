-- 0018: every order answers itself the moment it is submitted.
-- The acknowledgement is real text, chosen by the language the client is using,
-- and it lands in that client's conversation so the admin sees it too.

drop function if exists frts_order_create(text, text, jsonb, text, text, boolean, text, text);

create or replace function frts_order_create(p_key text, p_kind text, p_items jsonb,
                                             p_shot text default null, p_note text default null,
                                             p_is_album boolean default false,
                                             p_album_date text default null,
                                             p_album_speed text default null,
                                             p_lang text default null)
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
    v_all_asap boolean;
    v_any_24 boolean;
    v_beat frts_beats;
    v_platforms text[];
    v_pname text;
    v_album boolean := coalesce(p_is_album, false);
    v_album_date date;
    v_days int;
begin
    d := _frts_device(p_key, null);
    if d.blocked then raise exception 'blocked'; end if;

    if p_kind = 'track' then
        if p_items is null or jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) = 0 then
            raise exception 'no_items';
        end if;
        -- An album is one release: it carries one date for every track in it.
        if v_album and jsonb_array_length(p_items) > 1 then
            if jsonb_array_length(p_items) > 20 then raise exception 'album_too_many'; end if;
            v_album_date := nullif(btrim(coalesce(p_album_date, '')), '')::date;
            if coalesce(nullif(btrim(coalesce(p_album_speed, '')), ''), '') = 'speed_pick'
               and v_album_date is null then
                raise exception 'album_date_required';
            end if;
            if v_album_date is not null and v_album_date < current_date + 3 then
                raise exception 'date_too_soon';
            end if;
        end if;
        insert into frts_orders (device_id, kind, status, transfer_path, note, is_test, is_album, album_date)
        values (d.id, 'track', 'pending_review', p_shot, p_note, d.is_test, v_album, v_album_date)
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
                -- he picked the date himself; the price follows the distance
                v_due := coalesce(v_album_date, nullif(it->>'due_date', '')::date);
                if v_due is null then raise exception 'date_required'; end if;
                if v_due < current_date + 3 then raise exception 'date_too_soon'; end if;
                v_days := v_due - current_date;
                v_price := case
                    when v_days <= 3 then (select amount from frts_prices where key = 'speed_3d')
                    when v_days = 4  then (select amount from frts_prices where key = 'speed_4d')
                    else (select amount from frts_prices where key = 'speed_5d') end;
                if v_price is null then raise exception 'price_missing'; end if;
            else
                select amount into v_price from frts_prices where key = v_speed;
                if v_price is null then raise exception 'unknown_speed:%', v_speed; end if;
                v_due := case v_speed
                            when 'speed_asap' then null
                            when 'speed_3d'   then current_date + 3
                            when 'speed_4d'   then current_date + 4
                            when 'speed_5d'   then current_date + 5
                            when 'speed_24h'  then current_date + 1
                            when 'speed_2d'   then current_date + 2
                            else null end;
                if v_album_date is not null then v_due := v_album_date; end if;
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

    -- The acknowledgement goes out the moment any order lands: the same words
    -- in the client's thread and in the admin app, so he can see it went out.
    insert into frts_messages (device_id, order_id, body)
    values (d.id, o.id, case when lower(coalesce(p_lang, 'ar')) like 'en%' then
        'Your order is in, thank you. We are reviewing it and will reply within an hour. If you want to add anything, write to us here and we will answer in the same place.'
    else
        'وصلنا طلبك، وشكراً لثقتك. بنراجعه وهنرد عليك خلال ساعة. لو عندك أي تفاصيل تحب تضيفها، اكتب لنا من هنا وهنرد عليك في نفس المكان.'
    end);
    -- The row is the truth for the total: a beat or custom order never goes
    -- through the track total, and it used to answer 0.
    return jsonb_build_object(
        'order_id', o.id,
        'total', (select total from frts_orders where id = o.id),
        'discount', v_disc, 'is_album', o.is_album);
end $$;



