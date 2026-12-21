-- 0074: the Spotify confirmation code, asked for from the admin app and
-- answered from the outside, because the code only exists on the distributor's
-- site. One row per request; a live answer for the same artist is reused.

create table if not exists public.frts_spotify_requests (
    id uuid primary key default gen_random_uuid(),
    artist_link text not null,
    artist_uri text,
    artist_name text,
    state text not null default 'waiting',
    code text,
    expires_at timestamptz,
    error text,
    requested_by uuid,
    requested_at timestamptz not null default now(),
    answered_at timestamptz
);

create index if not exists frts_spotify_requests_artist on public.frts_spotify_requests (artist_uri);
create index if not exists frts_spotify_requests_state on public.frts_spotify_requests (state, requested_at desc);

create or replace function frts_spotify_uri(p_link text)
returns text language sql immutable as $function$
    select case
        when btrim(coalesce(p_link, '')) ~* '^spotify:artist:[A-Za-z0-9]{10,40}$'
            then 'spotify:artist:' || split_part(btrim(p_link), ':', 3)
        when btrim(coalesce(p_link, '')) ~* 'open\.spotify\.com/(intl-[a-z-]+/)?artist/([A-Za-z0-9]{10,40})'
            then 'spotify:artist:' || (regexp_match(btrim(p_link), 'artist/([A-Za-z0-9]{10,40})'))[1]
        else null
    end
$function$;

create or replace function frts_admin_spotify_request(p_token text, p_link text)
returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare a frts_admins; r frts_spotify_requests; v_uri text;
begin
    a := _frts_admin(p_token);
    v_uri := frts_spotify_uri(p_link);
    if v_uri is null then raise exception 'artist_link_bad'; end if;
    select * into r from frts_spotify_requests
     where artist_uri = v_uri and state = 'ready'
       and (expires_at is null or expires_at > now())
     order by requested_at desc limit 1;
    if r.id is not null then
        return jsonb_build_object('id', r.id, 'state', 'ready', 'code', r.code,
            'expires_at', r.expires_at, 'artist_uri', r.artist_uri,
            'artist_name', r.artist_name, 'reused', true);
    end if;
    select * into r from frts_spotify_requests
     where artist_uri = v_uri and state = 'waiting'
     order by requested_at desc limit 1;
    if r.id is not null then
        return jsonb_build_object('id', r.id, 'state', 'waiting', 'artist_uri', r.artist_uri, 'reused', true);
    end if;
    insert into frts_spotify_requests (artist_link, artist_uri, requested_by)
    values (btrim(p_link), v_uri, a.id) returning * into r;
    return jsonb_build_object('id', r.id, 'state', 'waiting', 'artist_uri', r.artist_uri, 'reused', false);
end $function$;

create or replace function frts_admin_spotify_requests(p_token text)
returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'id', r.id, 'state', r.state, 'code', r.code, 'expires_at', r.expires_at,
            'artist_uri', r.artist_uri, 'artist_name', r.artist_name, 'error', r.error,
            'artist_link', r.artist_link, 'requested_at', r.requested_at, 'answered_at', r.answered_at)
            order by r.requested_at desc)
        from (select * from frts_spotify_requests order by requested_at desc limit 20) r), '[]'::jsonb);
end $function$;

grant execute on function frts_admin_spotify_request(text, text) to anon, authenticated, service_role;
grant execute on function frts_admin_spotify_requests(text) to anon, authenticated, service_role;
