-- 0010: the admin hands a beat to one client and marks it bought. That is what
-- unlocks the full WAV and the stems for that client, nothing else does.

create unique index if not exists frts_purchases_device_beat_idx
    on frts_purchases (device_id, beat_id);

create or replace function frts_admin_sell_beat(p_token text, p_device_id uuid, p_beat_id uuid)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; b frts_beats; d frts_devices;
begin
    a := _frts_admin(p_token);
    select * into b from frts_beats where id = p_beat_id;
    if b.id is null then raise exception 'not_found'; end if;
    select * into d from frts_devices where id = p_device_id;
    if d.id is null then raise exception 'unknown_device'; end if;

    insert into frts_purchases (device_id, beat_id)
    values (d.id, b.id)
    on conflict (device_id, beat_id) do nothing;

    update frts_beats set sold = true, sold_device_id = d.id where id = b.id;

    return jsonb_build_object(
        'ok', true, 'title', b.title,
        'wav_path', coalesce(b.wav_path, ''), 'stems_path', coalesce(b.stems_path, ''),
        'sample_path', coalesce(b.sample_path, ''));
end $$;

grant execute on function frts_admin_sell_beat(text, uuid, uuid) to anon, authenticated;
