-- 0078 spotify requests: one row per artist, and delete them
-- The page listed the same artist link twice (two requests stored as two rows)
-- and repeated the same error sentence on every row. One open request per
-- artist link is shown now, and he can delete any of them or clear the lot.

create or replace function public.frts_admin_spotify_requests(p_token text)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'id', r.id, 'state', r.state, 'code', r.code, 'expires_at', r.expires_at,
            'artist_uri', r.artist_uri, 'artist_name', r.artist_name, 'error', r.error,
            'artist_link', r.artist_link, 'requested_at', r.requested_at, 'answered_at', r.answered_at)
            order by r.requested_at desc)
        from (
            select *
            from (
                -- newest request per artist; the two link shapes for the same
                -- artist stop being two rows here
                select distinct on (coalesce(artist_uri, artist_link, id::text)) *
                from frts_spotify_requests
                order by coalesce(artist_uri, artist_link, id::text), requested_at desc
            ) d
            order by requested_at desc
            limit 20
        ) r), '[]'::jsonb);
end $function$;

create or replace function public.frts_admin_spotify_request_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare a frts_admins; n int;
begin
    a := _frts_admin(p_token);
    delete from frts_spotify_requests where id = p_id;
    get diagnostics n = row_count;
    if n = 0 then raise exception 'not_found'; end if;
    return jsonb_build_object('deleted', n);
end $function$;

create or replace function public.frts_admin_spotify_requests_clear(p_token text)
returns jsonb language plpgsql security definer set search_path to 'public','extensions'
as $function$
declare a frts_admins; n int;
begin
    a := _frts_admin(p_token);
    delete from frts_spotify_requests;
    get diagnostics n = row_count;
    return jsonb_build_object('deleted', n);
end $function$;

grant execute on function public.frts_admin_spotify_requests(text) to anon, authenticated, service_role;
grant execute on function public.frts_admin_spotify_request_delete(text, uuid) to anon, authenticated, service_role;
grant execute on function public.frts_admin_spotify_requests_clear(text) to anon, authenticated, service_role;

-- The duplicates themselves go: for each artist the newest request stays and
-- the older copies are removed, so deleting the shown row does not bring a
-- stale twin back.
delete from frts_spotify_requests r
 where exists (
   select 1 from frts_spotify_requests k
    where coalesce(k.artist_uri, k.artist_link, k.id::text) = coalesce(r.artist_uri, r.artist_link, r.id::text)
      and k.requested_at > r.requested_at
 );
