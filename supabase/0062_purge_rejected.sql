-- 1.2: a refused request clears itself out after a day. The customer keeps the
-- notice he already received; only the request row and its items go.

create or replace function frts_purge_rejected()
returns integer language plpgsql security definer set search_path = public, extensions as $$
declare n int := 0;
begin
    with gone as (
        delete from frts_orders
         where status = 'rejected'
           and coalesce(decided_at, updated_at, created_at) < now() - interval '24 hours'
        returning id
    ) select count(*) into n from gone;
    return n;
end $$;

grant execute on function frts_purge_rejected() to anon, authenticated;

-- Every hour, on the hour, on the server itself — not when a page loads.
create extension if not exists pg_cron;
select cron.schedule('frts-purge-rejected', '7 * * * *', $$select frts_purge_rejected()$$);
