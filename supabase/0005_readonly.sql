-- 0005: the queue becomes a read-only record. Nothing in the admin app records
-- an upload any more; the uploader writes back, and the admin app only reads.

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

-- Who else has the admin app open right now. Both admins see each other.
create or replace function frts_admin_others(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; others text;
begin
    a := _frts_admin(p_token);
    select string_agg(distinct ad.name, ', ') into others
    from frts_admin_sessions s join frts_admins ad on ad.id = s.admin_id
    where s.admin_id <> a.id
      and s.last_seen_at > now() - interval '10 minutes'
      and coalesce(btrim(ad.name), '') <> '';
    return jsonb_build_object('others', others);
end $$;

grant execute on function frts_admin_queue(text) to anon, authenticated;
grant execute on function frts_admin_others(text) to anon, authenticated;
