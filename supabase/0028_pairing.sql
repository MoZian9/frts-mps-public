-- 0028: linking a client's phone to the studio with a six-digit code.
-- The studio makes a code, reads it to the client, the client types it in his
-- app, and from then on that phone is linked to the studio that issued it. The
-- code lives ten minutes, works once, and is never reused.

create table if not exists frts_pair_codes (
    code text primary key,
    admin_id uuid references frts_admins(id) on delete cascade,
    created_at timestamptz not null default now(),
    expires_at timestamptz not null,
    used_at timestamptz,
    used_by_device uuid references frts_devices(id) on delete set null
);

alter table frts_devices add column if not exists linked_admin_id uuid references frts_admins(id) on delete set null;
alter table frts_devices add column if not exists linked_at timestamptz;

create or replace function frts_admin_pair_code(p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; v_code text; i int := 0;
begin
    a := _frts_admin(p_token);
    loop
        v_code := lpad((floor(random() * 1000000))::int::text, 6, '0');
        exit when not exists (select 1 from frts_pair_codes where code = v_code and used_at is null and expires_at > now());
        i := i + 1;
        if i > 20 then raise exception 'no_code'; end if;
    end loop;
    insert into frts_pair_codes (code, admin_id, expires_at)
    values (v_code, a.id, now() + interval '10 minutes');
    return jsonb_build_object('code', v_code, 'expires_at', now() + interval '10 minutes');
end $$;

create or replace function frts_pair_redeem(p_key text, p_code text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; c frts_pair_codes; a frts_admins;
begin
    d := _frts_device(p_key, null);
    select * into c from frts_pair_codes where code = btrim(coalesce(p_code, ''));
    if c.code is null then raise exception 'code_unknown'; end if;
    if c.used_at is not null then raise exception 'code_used'; end if;
    if c.expires_at < now() then raise exception 'code_expired'; end if;
    select * into a from frts_admins where id = c.admin_id;
    update frts_pair_codes set used_at = now(), used_by_device = d.id where code = c.code;
    update frts_devices set linked_admin_id = c.admin_id, linked_at = now() where id = d.id;
    return jsonb_build_object('linked', true, 'admin', a.name, 'linked_at', now());
end $$;

create or replace function frts_pair_status(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; a frts_admins;
begin
    d := _frts_device(p_key, null);
    if d.linked_admin_id is null then return jsonb_build_object('linked', false); end if;
    select * into a from frts_admins where id = d.linked_admin_id;
    return jsonb_build_object('linked', true, 'admin', a.name, 'linked_at', d.linked_at);
end $$;
