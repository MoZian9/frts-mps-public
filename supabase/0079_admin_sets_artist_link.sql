-- 0079 the admin can set the artist's Spotify link after the order lands
-- A client is no longer asked to prove an artist page: the artist name is
-- enough to submit. When the link is missing, the admin adds it from the order.

create or replace function public.frts_admin_track_spotify(p_token text, p_order_id uuid, p_track_id uuid, p_link text)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare a frts_admins; t frts_track_items; v text;
begin
    a := _frts_admin(p_token);
    select * into t from frts_track_items where id = p_track_id and order_id = p_order_id;
    if t.id is null then raise exception 'not_found'; end if;
    if coalesce(t.upload_state, 'queued') = 'uploaded'
       or t.status in ('in_review', 'platforms_approved', 'released') then
        raise exception 'sent_to_platforms';
    end if;
    v := nullif(btrim(coalesce(p_link, '')), '');
    update frts_track_items
       set spotify_url = v,
           has_profile = case when v is not null then true else coalesce(has_profile, false) end
     where id = p_track_id;
    return jsonb_build_object('ok', true, 'spotify_url', v);
end $function$;

grant execute on function public.frts_admin_track_spotify(text, uuid, uuid, text) to anon, authenticated, service_role;
