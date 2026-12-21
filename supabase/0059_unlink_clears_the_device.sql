-- 1.2: the device that leaves takes nothing of the account with it.

create or replace function frts_client_unlink(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, null);
    -- The profile it inherited, and the artist rows that belong to the account,
    -- are removed here: this device goes back to being its own empty device.
    delete from frts_artist_profiles where device_id = d.id;
    update frts_devices set
        name = null,
        phone = null,
        account_id = id
    where id = d.id;
    delete from frts_client_codes where device_id = d.id;
    return jsonb_build_object('ok', true, 'name', '', 'phone', '');
end $$;

grant execute on function frts_client_unlink(text) to anon, authenticated;
