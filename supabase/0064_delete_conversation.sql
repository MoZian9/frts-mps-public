-- 1.2: deleting the whole conversation, from the customer's side. A real delete:
-- the rows are gone for both sides and on the server, with no hide flag.

create or replace function frts_delete_thread(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid; n int := 0;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    delete from frts_messages
     where device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = v_acct);
    get diagnostics n = row_count;
    return jsonb_build_object('ok', true, 'deleted', n);
end $$;

grant execute on function frts_delete_thread(text) to anon, authenticated;
