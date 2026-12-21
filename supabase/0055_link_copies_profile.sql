-- 1.2: a device that joins an account arrives with the profile he already typed
-- on the first device — name, mobile, and his artist profile — instead of empty.

-- The first device of an account: the oldest one that still exists.
create or replace function _frts_primary_device(p_acct uuid)
returns uuid language sql stable security definer set search_path = public, extensions as $$
    select d.id from frts_devices d
     where coalesce(d.account_id, d.id) = p_acct
     order by d.created_at asc
     limit 1
$$;

-- Copy what is missing on the joining device from the account's first device.
-- Nothing is overwritten: a field he already typed on this device wins.
create or replace function _frts_copy_profile(p_acct uuid, p_device uuid)
returns void language plpgsql security definer set search_path = public, extensions as $$
declare src frts_devices; dst frts_devices; a frts_artist_profiles;
begin
    select * into dst from frts_devices where id = p_device;
    if dst.id is null then return; end if;
    select * into src from frts_devices where id = _frts_primary_device(p_acct);
    if src.id is null or src.id = dst.id then return; end if;

    update frts_devices set
        name  = coalesce(nullif(btrim(coalesce(name, '')), ''), src.name),
        phone = coalesce(nullif(btrim(coalesce(phone, '')), ''), src.phone)
    where id = dst.id;

    -- The artist profile (name, Spotify, Apple Music) comes across whole.
    if not exists (select 1 from frts_artist_profiles where device_id = dst.id) then
        select * into a from frts_artist_profiles
         where device_id = src.id order by created_at desc limit 1;
        if a.id is not null then
            insert into frts_artist_profiles (device_id, artist_name, spotify_url, apple_url)
            values (dst.id, a.artist_name, a.spotify_url, a.apple_url);
        end if;
    end if;
end $$;

-- Joining an account fills the profile in the same breath as the link.
create or replace function frts_client_pair_redeem(p_key text, p_code text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; c frts_client_codes;
begin
    d := _frts_device(p_key, null);
    select * into c from frts_client_codes
      where code = btrim(coalesce(p_code, '')) and used_at is null and expires_at > now();
    if c.code is null then raise exception 'bad_code'; end if;
    if c.device_id = d.id then raise exception 'same_device'; end if;
    update frts_devices set account_id = c.account_id where id = d.id;
    perform _frts_copy_profile(c.account_id, d.id);
    update frts_client_codes set used_at = now() where code = c.code;
    return jsonb_build_object('ok', true, 'account_id', c.account_id);
end $$;

-- And every load of a linked device repairs anything that is still empty, so a
-- device linked before this rule existed gets the profile too.
create or replace function frts_register(p_key text, p_phone text default null,
                                         p_version text default null, p_push text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices;
begin
    d := _frts_device(p_key, p_version);
    update frts_devices set
        phone = coalesce(nullif(btrim(coalesce(p_phone, '')), ''), phone),
        push_token = coalesce(nullif(btrim(coalesce(p_push, '')), ''), push_token),
        last_seen_at = now()
    where id = d.id returning * into d;
    if coalesce(d.account_id, d.id) <> d.id then
        perform _frts_copy_profile(coalesce(d.account_id, d.id), d.id);
        select * into d from frts_devices where id = d.id;
    end if;
    return jsonb_build_object('device_id', d.id, 'phone', d.phone,
        'created_at', d.created_at, 'blocked', d.blocked, 'name', coalesce(d.name, ''));
end $$;

grant execute on function frts_client_pair_redeem(text, text) to anon, authenticated;
grant execute on function frts_register(text, text, text, text) to anon, authenticated;
