-- 0067 — every linked device shows itself: its key, its name, its platform, when it
-- was last seen, and its own unlink. Removing one device clears that device only.
create or replace function public.frts_client_devices(p_key text)
 returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare d frts_devices; v_acct uuid;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', x.id,
        'key', left(x.device_key, 12),
        'name', coalesce(nullif(btrim(coalesce(x.name, '')), ''), x.phone, left(x.device_key, 8)),
        'platform', coalesce(x.platform, ''),
        'last_seen_at', x.last_seen_at,
        'current', x.id = d.id,
        'since', x.created_at)
        order by x.created_at)
        from frts_devices x where coalesce(x.account_id, x.id) = v_acct), '[]'::jsonb);
end $function$;

create or replace function public.frts_client_unlink_device(p_key text, p_device_id uuid)
 returns jsonb language plpgsql security definer set search_path to 'public', 'extensions' as $function$
declare d frts_devices; v_acct uuid; n int := 0;
begin
    d := _frts_device(p_key, null);
    v_acct := coalesce(d.account_id, d.id);
    if p_device_id = d.id then raise exception 'this_device'; end if;
    update frts_devices
       set account_id = null, linked_admin_id = null, linked_at = null,
           name = null, phone = null
     where id = p_device_id and coalesce(account_id, id) = v_acct;
    get diagnostics n = row_count;
    if n = 0 then raise exception 'not_found'; end if;
    return jsonb_build_object('ok', true);
end $function$;
