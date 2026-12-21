-- 1.1.1: the studio can correct what a customer owes, and the change is logged.

create table if not exists frts_balance_log (
    id uuid primary key default gen_random_uuid(),
    account_id uuid not null,
    admin_id uuid references frts_admins(id),
    old_owed int,
    new_owed int not null,
    note text,
    created_at timestamptz not null default now()
);

create or replace function frts_admin_balance_set(p_token text, p_device_id uuid, p_owed int, p_note text default null)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; d frts_devices; v_acct uuid; v_old int;
begin
    a := _frts_admin(p_token);
    select * into d from frts_devices where id = p_device_id;
    if d.id is null then raise exception 'unknown_device'; end if;
    if coalesce(p_owed, -1) < 0 then raise exception 'amount_required'; end if;
    v_acct := coalesce(d.account_id, d.id);
    select coalesce(owed, 0) into v_old from frts_balances where account_id = v_acct;
    insert into frts_balances (account_id, owed, updated_at) values (v_acct, p_owed, now())
        on conflict (account_id) do update set owed = excluded.owed, updated_at = now();
    insert into frts_balance_log (account_id, admin_id, old_owed, new_owed, note)
    values (v_acct, a.id, coalesce(v_old, 0), p_owed, nullif(btrim(coalesce(p_note, '')), ''));
    return jsonb_build_object('ok', true, 'owed', p_owed, 'was', coalesce(v_old, 0));
end $$;

create or replace function frts_admin_balance_log(p_token text, p_device_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; d frts_devices; v_acct uuid;
begin
    a := _frts_admin(p_token);
    select * into d from frts_devices where id = p_device_id;
    if d.id is null then raise exception 'unknown_device'; end if;
    v_acct := coalesce(d.account_id, d.id);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', l.id, 'old_owed', l.old_owed, 'new_owed', l.new_owed, 'note', l.note,
        'created_at', l.created_at,
        'admin', coalesce((select ad.name from frts_admins ad where ad.id = l.admin_id), ''))
        order by l.created_at desc) from frts_balance_log l where l.account_id = v_acct), '[]'::jsonb);
end $$;

CREATE OR REPLACE FUNCTION public.frts_admin_clients(p_token text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare a frts_admins;
begin
    a := _frts_admin(p_token);
    return coalesce((select jsonb_agg(jsonb_build_object(
        'device_id', d.id,
        'name', coalesce(nullif(btrim(coalesce(d.name, '')), ''), c.c_name, ''),
        'phone', coalesce(nullif(btrim(coalesce(d.phone, '')), ''), c.c_phone, ''),
        'key', left(d.device_key, 8),
        'created_at', d.created_at, 'last_seen_at', d.last_seen_at, 'blocked', d.blocked,
        'owed', coalesce((select b.owed from frts_balances b
                          where b.account_id = coalesce(d.account_id, d.id)), 0),
        'orders', (select count(*) from frts_orders o where o.device_id = d.id),
        'purchases', (select count(*) from frts_purchases p where p.device_id = d.id))
        order by d.last_seen_at desc)
        from frts_devices d
        left join lateral _frts_contact(d.id) c on true), '[]'::jsonb);
end $function$
;

grant execute on function frts_admin_balance_set(text, uuid, int, text) to anon, authenticated;
grant execute on function frts_admin_balance_log(text, uuid) to anon, authenticated;
