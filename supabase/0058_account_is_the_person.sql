-- 1.2: two linked devices are one person. Everything he owns is read through the
-- account, so what happens on one device is already there on the other.

-- The profile (name, mobile, artist profiles) belongs to the account.
create or replace function frts_set_name(p_key text, p_name text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid; v_id uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    v_id := _frts_primary_device(v_acct);
    update frts_devices set name = nullif(btrim(coalesce(p_name, '')), '') where id = v_id
    returning * into d;
    -- The same name on every device of the account, so both screens agree.
    update frts_devices set name = d.name
     where coalesce(account_id, id) = v_acct and id <> v_id;
    return jsonb_build_object('name', coalesce(d.name, ''));
end $$;

create or replace function frts_set_phone(p_key text, p_phone text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid; v_id uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    v_id := _frts_primary_device(v_acct);
    update frts_devices set phone = nullif(btrim(coalesce(p_phone, '')), '') where id = v_id
    returning * into d;
    update frts_devices set phone = d.phone
     where coalesce(account_id, id) = v_acct and id <> v_id;
    return jsonb_build_object('phone', coalesce(d.phone, ''));
end $$;

-- His artist profiles are the account's, not the device's.
create or replace function frts_artist_list(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    return coalesce((select jsonb_agg(jsonb_build_object('id', a.id, 'artist_name', a.artist_name,
        'spotify_url', a.spotify_url, 'apple_url', a.apple_url) order by a.created_at desc)
        from frts_artist_profiles a
        join frts_devices dv on dv.id = a.device_id
        where coalesce(dv.account_id, dv.id) = v_acct), '[]'::jsonb);
end $$;

-- The devices on this account, with which one is asking.
create or replace function frts_client_devices(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', x.id, 'name', coalesce(nullif(btrim(coalesce(x.name, '')), ''), x.phone, left(x.device_key, 8)),
        'platform', coalesce(x.platform, ''), 'last_seen_at', x.last_seen_at,
        'current', x.id = d.id, 'since', x.created_at)
        order by x.created_at)
        from frts_devices x where coalesce(x.account_id, x.id) = v_acct), '[]'::jsonb);
end $$;

grant execute on function frts_set_name(text, text) to anon, authenticated;
grant execute on function frts_set_phone(text, text) to anon, authenticated;
grant execute on function frts_artist_list(text) to anon, authenticated;
grant execute on function frts_client_devices(text) to anon, authenticated;
