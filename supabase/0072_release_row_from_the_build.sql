-- 0072: the release row is written by the same job that publishes the file.
--
-- A build used to publish new bytes and leave frts_releases alone, so the app
-- downloaded a fresh APK and compared it against an old fingerprint, then threw
-- it away as "not valid" (19 Dec: the android workflow rebuilt 1.2.4 while the
-- row still held the 22:43 hashes). One row per app, platform and version, and
-- a publish function the build calls with its own file's sha256.

create unique index if not exists frts_releases_app_platform_code
  on frts_releases (app, platform, version_code);

create or replace function frts_release_publish(
  p_secret text,
  p_app text,
  p_platform text,
  p_code int,
  p_name text,
  p_url text,
  p_sha text,
  p_notes text default null)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare want text;
begin
    select value #>> '{}' into want from frts_settings where key = 'release_secret';
    if want is null or coalesce(btrim(p_secret), '') <> want then
        raise exception 'not_allowed';
    end if;
    if coalesce(btrim(p_sha), '') = '' then
        raise exception 'missing_sha256';
    end if;
    if coalesce(btrim(p_url), '') = '' then
        raise exception 'missing_url';
    end if;
    insert into frts_releases (id, app, platform, version_code, version_name, apk_url, sha256, notes)
    values ((select coalesce(max(id), 0) + 1 from frts_releases),
            p_app, p_platform, p_code, p_name, btrim(p_url), lower(btrim(p_sha)), p_notes)
    on conflict (app, platform, version_code) do update
      set version_name = excluded.version_name,
          apk_url      = excluded.apk_url,
          sha256       = excluded.sha256,
          notes        = coalesce(excluded.notes, frts_releases.notes);
    return jsonb_build_object('ok', true, 'app', p_app, 'platform', p_platform,
                              'version_code', p_code, 'sha256', lower(btrim(p_sha)));
end
$function$;

grant execute on function frts_release_publish(text, text, text, int, text, text, text, text)
  to anon, authenticated, service_role;
