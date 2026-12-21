-- 1.1.1: a customer marks a notice read, or clears it from his own list.

create or replace function frts_notice_read(p_key text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    update frts_notices set read_at = now()
     where id = p_id and read_at is null
       and (target = 'all' or device_id in (select dv.id from frts_devices dv
                                            where coalesce(dv.account_id, dv.id) = v_acct));
    return jsonb_build_object('ok', true);
end $$;

create or replace function frts_notice_read_all(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    update frts_notices set read_at = now()
     where read_at is null
       and (target = 'all' or device_id in (select dv.id from frts_devices dv
                                            where coalesce(dv.account_id, dv.id) = v_acct));
    return jsonb_build_object('ok', true);
end $$;

-- Clearing is per customer and never touches what the studio keeps.
create or replace function frts_notice_hide(p_key text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    update frts_notices set hidden_for_device = true
     where id = p_id
       and (target = 'all' or device_id in (select dv.id from frts_devices dv
                                            where coalesce(dv.account_id, dv.id) = v_acct));
    return jsonb_build_object('ok', true);
end $$;

create or replace function frts_notice_hide_all(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    update frts_notices set hidden_for_device = true
     where not coalesce(hidden_for_device, false)
       and (target = 'all' or device_id in (select dv.id from frts_devices dv
                                            where coalesce(dv.account_id, dv.id) = v_acct));
    return jsonb_build_object('ok', true);
end $$;

grant execute on function frts_notice_read(text, uuid) to anon, authenticated;
grant execute on function frts_notice_read_all(text) to anon, authenticated;
grant execute on function frts_notice_hide(text, uuid) to anon, authenticated;
grant execute on function frts_notice_hide_all(text) to anon, authenticated;
