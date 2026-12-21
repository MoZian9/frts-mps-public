-- 1.2: the client has to know a beat has a full file, not only a sample.
-- Without wav_path in this list the app saw «no sample» on every beat, even the
-- ones whose full file plays.

create or replace function frts_beats(p_key text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare d frts_devices; v_price int;
begin
    d := _frts_device(p_key, null);
    select amount into v_price from frts_prices where key = 'beat_ready';
    return coalesce((select jsonb_agg(jsonb_build_object(
        'id', b.id, 'title', b.title, 'bpm', b.bpm, 'music_key', b.music_key, 'genre', b.genre,
        'sample_path', b.sample_path, 'wav_path', b.wav_path, 'stems_path', b.stems_path,
        'sold', b.sold, 'price', v_price, 'sort', b.sort)
        order by b.sort, b.created_at desc)
        from frts_beats b where b.active and coalesce(b.is_public, true)), '[]'::jsonb);
end $$;

grant execute on function frts_beats(text) to anon, authenticated;
