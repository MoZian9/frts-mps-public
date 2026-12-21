-- 1.2: two rows for one person are merged into one, carrying everything with them.

create or replace function frts_admin_merge_devices(p_token text, p_keep uuid, p_merge uuid[])
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; k frts_devices; v_acct uuid; n int := 0;
begin
    a := _frts_admin(p_token);
    select * into k from frts_devices where id = p_keep;
    if k.id is null then raise exception 'not_found'; end if;
    v_acct := coalesce(k.account_id, k.id);
    if p_merge is null or array_length(p_merge, 1) is null then raise exception 'nothing_to_merge'; end if;
    if p_keep = any(p_merge) then raise exception 'same_device'; end if;

    -- Everything that belongs to the person moves to the row that stays.
    update frts_orders set device_id = p_keep where device_id = any(p_merge);
    update frts_purchases set device_id = p_keep where device_id = any(p_merge);
    update frts_messages set device_id = p_keep where device_id = any(p_merge);
    update frts_notices set device_id = p_keep where device_id = any(p_merge);
    update frts_artist_profiles set device_id = p_keep where device_id = any(p_merge);
    update frts_devices set account_id = v_acct where id = any(p_merge);

    -- A balance is per person: the merged rows point at this account already, so
    -- nothing to move; the kept row is the account when it was standing alone.
    update frts_devices set account_id = v_acct where id = p_keep;

    delete from frts_devices where id = any(p_merge);
    get diagnostics n = row_count;
    return jsonb_build_object('ok', true, 'merged', n);
end $$;

grant execute on function frts_admin_merge_devices(text, uuid, uuid[]) to anon, authenticated;
