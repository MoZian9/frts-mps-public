-- 1.1.1 uploads: the same file is recognised, and what was uploaded before can be named.

alter table frts_beats add column if not exists audio_sha256 text;
alter table frts_mixes add column if not exists audio_sha256 text;
create index if not exists frts_beats_sha on frts_beats (audio_sha256);
create index if not exists frts_mixes_sha on frts_mixes (audio_sha256);

create or replace function frts_admin_find_upload(p_token text, p_sha256 text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare a frts_admins; r jsonb;
begin
    a := _frts_admin(p_token);
    select jsonb_build_object('kind', 'beat', 'id', b.id, 'title', b.title, 'created_at', b.created_at)
      into r from frts_beats b
     where b.audio_sha256 = btrim(coalesce(p_sha256, '')) limit 1;
    if r is not null then return r; end if;
    select jsonb_build_object('kind', 'mix', 'id', m.id, 'title', m.title, 'created_at', m.created_at)
      into r from frts_mixes m
     where m.audio_sha256 = btrim(coalesce(p_sha256, '')) limit 1;
    return coalesce(r, '{}'::jsonb);
end $$;

CREATE OR REPLACE FUNCTION public.frts_admin_beat_save(p_token text, p_beat jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare a frts_admins; b frts_beats;
begin
    a := _frts_admin(p_token);
    -- The same file uploaded twice is refused, and the first one is named.
    if nullif(btrim(coalesce(p_beat->>'audio_sha256', '')), '') is not null
       and exists (select 1 from frts_beats x
                   where x.audio_sha256 = btrim(p_beat->>'audio_sha256')
                     and x.id::text <> coalesce(p_beat->>'id', '')) then
        raise exception 'duplicate_file';
    end if;
    if coalesce(p_beat->>'id', '') <> '' then
        update frts_beats set
            title = coalesce(nullif(btrim(coalesce(p_beat->>'title', '')), ''), title),
            bpm = coalesce(nullif(p_beat->>'bpm', '')::int, bpm),
            music_key = coalesce(nullif(btrim(coalesce(p_beat->>'music_key', '')), ''), music_key),
            genre = coalesce(nullif(btrim(coalesce(p_beat->>'genre', '')), ''), genre),
            sample_path = coalesce(nullif(btrim(coalesce(p_beat->>'sample_path', '')), ''), sample_path),
            wav_path = coalesce(nullif(btrim(coalesce(p_beat->>'wav_path', '')), ''), wav_path),
            stems_path = coalesce(nullif(btrim(coalesce(p_beat->>'stems_path', '')), ''), stems_path),
            audio_sha256 = coalesce(nullif(btrim(coalesce(p_beat->>'audio_sha256', '')), ''), audio_sha256),
            active = coalesce((p_beat->>'active')::boolean, active),
            is_public = coalesce((p_beat->>'is_public')::boolean, is_public),
            sold = coalesce((p_beat->>'sold')::boolean, sold),
            sort = coalesce(nullif(p_beat->>'sort', '')::int, sort)
        where id = (p_beat->>'id')::uuid returning * into b;
    else
        if coalesce(btrim(coalesce(p_beat->>'title', '')), '') = '' then raise exception 'title_required'; end if;
        insert into frts_beats (title, bpm, music_key, genre, sample_path, wav_path, stems_path, is_public, audio_sha256, sort)
        values (btrim(p_beat->>'title'), nullif(p_beat->>'bpm', '')::int,
                nullif(btrim(coalesce(p_beat->>'music_key', '')), ''),
                nullif(btrim(coalesce(p_beat->>'genre', '')), ''),
                nullif(btrim(coalesce(p_beat->>'sample_path', '')), ''),
                nullif(btrim(coalesce(p_beat->>'wav_path', '')), ''),
                nullif(btrim(coalesce(p_beat->>'stems_path', '')), ''),
                coalesce((p_beat->>'is_public')::boolean, true),
                nullif(btrim(coalesce(p_beat->>'audio_sha256', '')), ''),
                coalesce(nullif(p_beat->>'sort', '')::int, 0))
        returning * into b;
    end if;
    return jsonb_build_object('id', b.id);
end $function$
;

CREATE OR REPLACE FUNCTION public.frts_admin_mix_save(p_token text, p_mix jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare a frts_admins; m frts_mixes; v_id uuid;
begin
    a := _frts_admin(p_token);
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
        insert into frts_mixes (title, artist, cover_path, audio_path, active, is_public, audio_sha256, sort, created_by)
        values (btrim(p_mix->>'title'),
                nullif(btrim(coalesce(p_mix->>'artist', '')), ''),
                nullif(btrim(coalesce(p_mix->>'cover_path', '')), ''),
                btrim(p_mix->>'audio_path'),
                coalesce((p_mix->>'active')::boolean, true),
                coalesce((p_mix->>'is_public')::boolean, true),
                nullif(btrim(coalesce(p_mix->>'audio_sha256', '')), ''),
                coalesce((p_mix->>'sort')::int, 0),
                a.id)
        returning * into m;
    else
        update frts_mixes set
            title = btrim(p_mix->>'title'),
            artist = nullif(btrim(coalesce(p_mix->>'artist', '')), ''),
            cover_path = coalesce(nullif(btrim(coalesce(p_mix->>'cover_path', '')), ''), cover_path),
            audio_path = coalesce(nullif(btrim(coalesce(p_mix->>'audio_path', '')), ''), audio_path),
            audio_sha256 = coalesce(nullif(btrim(coalesce(p_mix->>'audio_sha256', '')), ''), audio_sha256),
            active = coalesce((p_mix->>'active')::boolean, active),
            is_public = coalesce((p_mix->>'is_public')::boolean, is_public),
            sort = coalesce((p_mix->>'sort')::int, sort)
        where id = v_id
        returning * into m;
        if m.id is null then raise exception 'not_found'; end if;
    end if;
    return jsonb_build_object('ok', true, 'id', m.id);
end $function$
;

grant execute on function frts_admin_find_upload(text, text) to anon, authenticated;
