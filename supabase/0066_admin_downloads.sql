-- 0066 — the admin's «الناس» slot becomes «التحميلات»: how many installs the apps have.
create or replace function public.frts_admin_downloads(p_token text)
 returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return (
        with inst as (
            select coalesce(d.platform, '') as p, d.created_at
            from frts_devices d
            where not coalesce(d.is_test, false)
        )
        select jsonb_build_object(
            'total', (select count(*) from inst),
            'android', (select count(*) from inst where p = 'android'),
            'windows', (select count(*) from inst where p = 'windows'),
            'web', (select count(*) from inst where p = 'web'),
            'new7', (select count(*) from inst where created_at >= now() - interval '7 days'),
            'series', coalesce((select jsonb_agg(jsonb_build_object(
                        'day', days.d, 'n', (select count(*) from inst where created_at::date = days.d))
                        order by days.d)
                      from (select generate_series(current_date - 6, current_date, interval '1 day')::date as d) days), '[]'::jsonb)
        )
    );
end $function$;
