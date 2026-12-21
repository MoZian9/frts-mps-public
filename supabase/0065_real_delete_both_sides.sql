-- 0065 — deleting a conversation or a message is a real DELETE, for both sides.
-- Rows that were only hidden are removed here, so nothing a person deleted stays behind.

delete from frts_messages where coalesce(hidden_for_device, false) or coalesce(hidden_for_admin, false);

create or replace function public.frts_client_delete_thread(p_key text)
 returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare d frts_devices; v_acct uuid; n int := 0;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    delete from frts_messages
     where device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = v_acct);
    get diagnostics n = row_count;
    return jsonb_build_object('ok', true, 'deleted', n);
end $function$;

create or replace function public.frts_admin_delete_thread(p_token text, p_device_id uuid)
 returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare a frts_admins; v_acct uuid; n int := 0;
begin
    a := _frts_admin(p_token);
    select coalesce(account_id, id) into v_acct from frts_devices where id = p_device_id;
    if v_acct is null then raise exception 'not_found'; end if;
    delete from frts_messages
     where device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = v_acct);
    get diagnostics n = row_count;
    return jsonb_build_object('ok', true, 'deleted', n);
end $function$;

create or replace function public.frts_delete_message(p_key text, p_id uuid)
 returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    delete from frts_messages
     where id = p_id
       and device_id in (select x.id from frts_devices x where coalesce(x.account_id, x.id) = v_acct);
    if not found then raise exception 'not_found'; end if;
    return jsonb_build_object('ok', true);
end $function$;

create or replace function public.frts_admin_delete_message(p_token text, p_id uuid)
 returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    delete from frts_messages where id = p_id;
    if not found then raise exception 'not_found'; end if;
    return jsonb_build_object('ok', true);
end $function$;
