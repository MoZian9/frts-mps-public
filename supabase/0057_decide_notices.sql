-- 1.2: accepting and refusing a request. A refusal needs no reason, the answer
-- lands in the customer's الإشعارات, and a refused request can be removed.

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
                due_date = case speed
                              when 'speed_asap' then null
                              when 'speed_3d' then current_date + 3
                              when 'speed_4d' then current_date + 4
                              when 'speed_5d' then current_date + 5
                              when 'speed_24h' then current_date + 1
                              when 'speed_2d' then current_date + 2
                              else due_date end
            where order_id = o.id and status = 'pending_review';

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
        if o.kind in ('custom', 'mix') then
            insert into frts_notices (title, body, target, device_id, admin_id, reached, kind)
            values ('الطلب اتقبل', 'الطلب اتقبل، وهنبدأ فيه.', 'device', o.device_id, a.id, 1, 'notice');
        else
            insert into frts_messages (device_id, order_id, admin_id, body)
            values (o.device_id, o.id, a.id, 'approved');
        end if;
        return jsonb_build_object('ok', true, 'queued', n, 'timing_note', v_timing);
    elsif p_decision = 'reject' then
        update frts_track_items set status = 'rejected', updated_at = now()
        where order_id = o.id and status = 'pending_review';
        update frts_orders set status = 'rejected', reject_reason = nullif(btrim(coalesce(p_reason, '')), ''),
            decided_by = a.id, decided_at = now(), updated_at = now() where id = o.id;
        if o.kind in ('custom', 'mix') then
            -- The customer hears it in الإشعارات, with his reason when there is one.
            insert into frts_notices (title, body, target, device_id, admin_id, reached, kind)
            values ('الطلب اترفض',
                    coalesce(nullif(btrim(coalesce(p_reason, '')), ''), 'الطلب اترفض'),
                    'device', o.device_id, a.id, 1, 'notice');
        else
            insert into frts_messages (device_id, order_id, admin_id, body)
            values (o.device_id, o.id, a.id, coalesce(nullif(btrim(coalesce(p_reason, '')), ''), 'rejected'));
        end if;
        return jsonb_build_object('ok', true);
    else
        raise exception 'bad_decision';
    end if;
end $$;

-- A refused request can go; anything else stays where it is.
create or replace function frts_admin_order_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; o frts_orders;
begin
    a := _frts_admin(p_token);
    select * into o from frts_orders where id = p_id;
    if o.id is null then raise exception 'not_found'; end if;
    if o.status <> 'rejected' then raise exception 'only_rejected'; end if;
    delete from frts_track_items where order_id = o.id;
    delete from frts_beat_items where order_id = o.id;
    delete from frts_messages where order_id = o.id;
    delete from frts_orders where id = o.id;
    return jsonb_build_object('ok', true);
end $$;

grant execute on function frts_admin_decide(text, uuid, text, text, text) to anon, authenticated;
grant execute on function frts_admin_order_delete(text, uuid) to anon, authenticated;
