-- 1.2: a mix remembers the fingerprint of its file, so the same upload is caught
-- the same way a beat's is.

create or replace function frts_admin_mix_save(p_token text, p_mix jsonb)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; m frts_mixes; v_id uuid;
begin
    a := _frts_admin(p_token);
    -- The same file uploaded twice is refused, and the first one is named.
    if nullif(btrim(coalesce(p_mix->>'audio_sha256', '')), '') is not null
       and exists (select 1 from frts_mixes x
                   where x.audio_sha256 = btrim(p_mix->>'audio_sha256')
                     and x.id::text <> coalesce(p_mix->>'id', '')) then
        raise exception 'duplicate_file';
    end if;
    v_id := nullif(btrim(coalesce(p_mix->>'id', '')), '')::uuid;
    if coalesce(btrim(p_mix->>'title'), '') = '' then raise exception 'title_required'; end if;
    if v_id is null and coalesce(btrim(p_mix->>'audio_path'), '') = '' then
        raise exception 'audio_required';
    end if;

    if v_id is null then
        insert into frts_mixes (title, artist, cover_path, audio_path, active, is_public, sort, created_by, audio_sha256)
        values (btrim(p_mix->>'title'),
                nullif(btrim(coalesce(p_mix->>'artist', '')), ''),
                nullif(btrim(coalesce(p_mix->>'cover_path', '')), ''),
                btrim(p_mix->>'audio_path'),
                coalesce((p_mix->>'active')::boolean, true),
                coalesce((p_mix->>'is_public')::boolean, true),
                coalesce((p_mix->>'sort')::int, 0),
                a.id,
                nullif(btrim(coalesce(p_mix->>'audio_sha256', '')), ''))
        returning * into m;
    else
        update frts_mixes set
            title = btrim(p_mix->>'title'),
            artist = nullif(btrim(coalesce(p_mix->>'artist', '')), ''),
            cover_path = coalesce(nullif(btrim(coalesce(p_mix->>'cover_path', '')), ''), cover_path),
            audio_path = coalesce(nullif(btrim(coalesce(p_mix->>'audio_path', '')), ''), audio_path),
            active = coalesce((p_mix->>'active')::boolean, active),
            is_public = coalesce((p_mix->>'is_public')::boolean, is_public),
            sort = coalesce((p_mix->>'sort')::int, sort),
            audio_sha256 = coalesce(nullif(btrim(coalesce(p_mix->>'audio_sha256', '')), ''), audio_sha256)
        where id = v_id
        returning * into m;
        if m.id is null then raise exception 'not_found'; end if;
    end if;
    return jsonb_build_object('ok', true, 'id', m.id);
end $$;

grant execute on function frts_admin_mix_save(text, jsonb) to anon, authenticated;
