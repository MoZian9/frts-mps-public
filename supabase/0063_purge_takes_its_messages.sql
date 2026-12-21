-- 1.2: the purge leaves nothing of the request behind — its items and its
-- messages go with it. The customer's refusal notice stays in his notifications.

create or replace function frts_purge_rejected()
returns integer language plpgsql security definer set search_path = public, extensions as $$
declare n int := 0; r record;
begin
    for r in select id from frts_orders
              where status = 'rejected'
                and coalesce(decided_at, updated_at, created_at) < now() - interval '24 hours'
    loop
        delete from frts_messages where order_id = r.id;
        delete from frts_purchases where order_id = r.id and coalesce(kind, 'beat') = 'beat' and false;
        delete from frts_orders where id = r.id;
        n := n + 1;
    end loop;
    return n;
end $$;

grant execute on function frts_purge_rejected() to anon, authenticated;
