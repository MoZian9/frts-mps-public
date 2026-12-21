-- 0070 — the genre list is fixed to the distributor's own list. The admin may
-- reorder or hide a genre, but may not add one their form does not have: a value
-- the client can pick must be a value the upload will accept.
create table if not exists public.frts_genre_allowed (name text primary key);

insert into public.frts_genre_allowed (name) values
  ('Afro-Beat'),
  ('Alternative'),
  ('Blues'),
  ('Classical'),
  ('Country'),
  ('Dance'),
  ('Electronic'),
  ('Folk'),
  ('Hip Hop/Rap'),
  ('Holiday'),
  ('Jazz'),
  ('K-Pop'),
  ('Latin'),
  ('Metal'),
  ('New Age'),
  ('Pop'),
  ('R&B/Soul'),
  ('Reggae'),
  ('Rock'),
  ('Singer/Songwriter'),
  ('Soundtrack'),
  ('World'),
  ('House'),
  ('Funky House'),
  ('Nu Disco'),
  ('Disco'),
  ('Tech House'),
  ('Techno'),
  ('Trance'),
  ('Club'),
  ('Deep House'),
  ('Ambient'),
  ('Progressive House'),
  ('Phonk'),
  ('Hardstyle'),
  ('Hardcore'),
  ('New Wave'),
  ('Italo'),
  ('Italo House'),
  ('Big Room'),
  ('Children’s Music')
on conflict (name) do nothing;

create or replace function public.frts_genre_guard() returns trigger
 language plpgsql as $function$
begin
    if not exists (select 1 from public.frts_genre_allowed a where a.name = new.name) then
        raise exception 'genre_not_allowed';
    end if;
    return new;
end $function$;

drop trigger if exists frts_genres_guard on public.frts_genres;
create trigger frts_genres_guard before insert or update of name on public.frts_genres
for each row execute function public.frts_genre_guard();
