-- 0013: releases are per platform, so a desktop release can never be offered to
-- a phone or the other way round. Android is the default and every existing row.

alter table frts_releases add column if not exists platform text not null default 'android';

create or replace function frts_latest_release(p_app text, p_platform text default 'android')
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare r frts_releases;
begin
    select * into r from frts_releases
    where app = p_app and platform = coalesce(nullif(btrim(coalesce(p_platform, '')), ''), 'android')
    order by version_code desc limit 1;
    if r.id is null then return '{}'::jsonb; end if;
    return jsonb_build_object(
        'version_code', r.version_code, 'version_name', r.version_name,
        'apk_url', r.apk_url, 'sha256', r.sha256, 'notes', r.notes,
        'platform', r.platform);
end $$;

grant execute on function frts_latest_release(text, text) to anon, authenticated;
