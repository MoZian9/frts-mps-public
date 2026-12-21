-- 1.2: a custom-beat or mix-and-master request is checked on the server too, and a
-- mix request no longer fails when the client does not send a song count.

alter function frts_order_create(text, text, jsonb, text, text, boolean, text, text, text, text, text, text, text, boolean)
    rename to frts_order_create_inner;

create or replace function frts_order_create(
    p_key text, p_kind text, p_items jsonb, p_shot text default null, p_note text default null,
    p_is_album boolean default false, p_album_date text default null, p_album_speed text default null,
    p_lang text default null, p_album_name text default null, p_album_cover text default null,
    p_album_version text default null, p_album_version_note text default null,
    p_attested boolean default false)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare it jsonb; v_name text; v_phone text; v_items jsonb;
begin
    if p_kind in ('custom', 'mix') then
        v_items := '[]'::jsonb;
        for it in select * from jsonb_array_elements(coalesce(p_items, '[]'::jsonb)) loop
            v_name := btrim(coalesce(it->>'name', ''));
            v_phone := btrim(coalesce(it->>'whatsapp', ''));
            if v_name = '' then raise exception 'name_required'; end if;
            if v_phone !~ '^01[0-9]{9}$' then raise exception 'phone_invalid'; end if;
            -- A mix request carries how many songs; one is the honest default.
            v_items := v_items || jsonb_build_array(
                it || jsonb_build_object('name', v_name, 'whatsapp', v_phone,
                    'song_count', coalesce(nullif(btrim(coalesce(it->>'song_count', '')), '')::int, 1)));
        end loop;
        if jsonb_array_length(v_items) = 0 then raise exception 'name_required'; end if;
        return frts_order_create_inner(p_key, p_kind, v_items, p_shot, p_note, p_is_album,
            p_album_date, p_album_speed, p_lang, p_album_name, p_album_cover, p_album_version,
            p_album_version_note, p_attested);
    end if;
    return frts_order_create_inner(p_key, p_kind, p_items, p_shot, p_note, p_is_album,
        p_album_date, p_album_speed, p_lang, p_album_name, p_album_cover, p_album_version,
        p_album_version_note, p_attested);
end $$;

grant execute on function frts_order_create(text, text, jsonb, text, text, boolean, text, text, text, text, text, text, text, boolean) to anon, authenticated;
