-- 1.1.1: deleting what the studio uploaded or sent, without silently taking away
-- what a customer already paid for.

-- What would be affected, so the admin is told before he confirms.
create or replace function frts_admin_beat_usage(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; b frts_beats; n int;
begin
    a := _frts_admin(p_token);
    select * into b from frts_beats where id = p_id;
    if b.id is null then raise exception 'not_found'; end if;
    select count(*) into n from frts_purchases p where p.beat_id = b.id;
    return jsonb_build_object('title', b.title, 'buyers', n,
        'names', coalesce((select jsonb_agg(coalesce(nullif(btrim(coalesce(d.name,'')),''), d.phone, left(d.device_key,8)))
                           from frts_purchases p join frts_devices d on d.id = p.device_id
                          where p.beat_id = b.id), '[]'::jsonb));
end $$;

create or replace function frts_admin_mix_usage(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; m frts_mixes; n int;
begin
    a := _frts_admin(p_token);
    select * into m from frts_mixes where id = p_id;
    if m.id is null then raise exception 'not_found'; end if;
    select count(*) into n from frts_purchases p where p.file_path = m.audio_path;
    return jsonb_build_object('title', m.title, 'buyers', n,
        'names', coalesce((select jsonb_agg(coalesce(nullif(btrim(coalesce(d.name,'')),''), d.phone, left(d.device_key,8)))
                           from frts_purchases p join frts_devices d on d.id = p.device_id
                          where p.file_path = m.audio_path), '[]'::jsonb));
end $$;

-- A beat that was bought keeps its files: the paths move onto the purchase rows
-- before the beat row goes, so the buyer's download still works.
create or replace function frts_admin_beat_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; b frts_beats; n int;
begin
    a := _frts_admin(p_token);
    select * into b from frts_beats where id = p_id;
    if b.id is null then raise exception 'not_found'; end if;
    select count(*) into n from frts_purchases p where p.beat_id = b.id;
    if n > 0 then
        update frts_purchases p set
            file_path = coalesce(nullif(p.file_path, ''), b.wav_path),
            note = coalesce(p.note, 'الملف فضل معاك بعد ما البيت اتشال من المكتبة')
        where p.beat_id = b.id;
    end if;
    delete from frts_beats where id = b.id;
    return jsonb_build_object('ok', true, 'buyers_kept', n);
end $$;

-- A mix that was sent to someone keeps its audio: their purchase row points at
-- the same object, so the row goes and the file stays.
create or replace function frts_admin_mix_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; m frts_mixes; n int;
begin
    a := _frts_admin(p_token);
    select * into m from frts_mixes where id = p_id;
    if m.id is null then raise exception 'not_found'; end if;
    select count(*) into n from frts_purchases p where p.file_path = m.audio_path;
    delete from frts_mixes where id = m.id;
    return jsonb_build_object('ok', true, 'buyers_kept', n);
end $$;

-- Taking back one customer's copy: his choice, and it says so.
create or replace function frts_admin_purchase_delete(p_token text, p_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; p frts_purchases;
begin
    a := _frts_admin(p_token);
    select * into p from frts_purchases where id = p_id;
    if p.id is null then raise exception 'not_found'; end if;
    delete from frts_purchases where id = p.id;
    return jsonb_build_object('ok', true, 'path', coalesce(p.file_path, ''));
end $$;

grant execute on function frts_admin_beat_usage(text, uuid) to anon, authenticated;
grant execute on function frts_admin_mix_usage(text, uuid) to anon, authenticated;
grant execute on function frts_admin_purchase_delete(text, uuid) to anon, authenticated;
