-- Prices the app ships with. The admin app changes them; the client app only reads.
insert into frts_prices (key, amount) values
    ('speed_24h', 200),
    ('speed_2d', 150),
    ('speed_3d', 100),
    ('speed_5d', 50),
    ('beat_ready', 400),
    ('custom_beat', 700)
on conflict (key) do nothing;

insert into frts_settings (key, value) values
    ('transfer_phone', '"01000000000"'::jsonb),
    ('review_hours', '1'::jsonb),
    ('support_whatsapp', '"01000000000"'::jsonb)
on conflict (key) do nothing;

-- The store list, exactly as the distribution site words it.
insert into frts_platforms (name, sort) values
    ('Spotify', 1),
    ('Amazon Music', 2),
    ('Deezer', 3),
    ('Meta', 4),
    ('SoundCloud', 5),
    ('RX Music', 6),
    ('Anghami', 7)
on conflict do nothing;

insert into frts_genres (name, sort) values
    ('Afro-Beat', 1),
    ('Afropop', 2),
    ('Alternative', 3),
    ('Big Band', 4),
    ('Blues', 5),
    ('Children’s Music', 6),
    ('Christian/Gospel', 7),
    ('Classical', 8),
    ('Comedy', 9),
    ('Country', 10),
    ('Dance', 11),
    ('Electronic', 12),
    ('Fitness & Workout', 13),
    ('Folk', 14),
    ('French Pop', 15),
    ('German Folk', 16),
    ('German Pop', 17),
    ('Hip Hop/Rap', 18),
    ('Holiday', 19),
    ('J-Pop', 20),
    ('Jazz', 21),
    ('K-Pop', 22),
    ('Latin', 23),
    ('Latin Urban', 24),
    ('Metal', 25),
    ('New Age', 26),
    ('Pop', 27),
    ('Punk', 28),
    ('R&B/Soul', 29),
    ('Reggae', 30),
    ('Rock', 31),
    ('Singer/Songwriter', 32),
    ('Soundtrack', 33),
    ('Spoken Word', 34),
    ('Vocal', 35),
    ('World', 36),
    ('House', 37),
    ('Funky House', 38),
    ('Nu Disco', 39),
    ('Disco', 40),
    ('Tech House', 41),
    ('Techno', 42),
    ('Trance', 43),
    ('Club', 44),
    ('Deep House', 45),
    ('Ambient', 46),
    ('Progressive House', 47),
    ('Phonk', 48),
    ('Hardstyle', 49),
    ('Hardcore', 50),
    ('New Wave', 51),
    ('Italo', 52),
    ('Italo House', 53),
    ('New', 54),
    ('Big Room', 55),
    ('Hard Dance', 56),
    ('Future House', 57),
    ('Happy Hardcore', 58),
    ('Electro House', 59),
    ('Downtempo', 60),
    ('Reggaeton', 61)
on conflict (name) do nothing;

-- Only the frts_ functions are exposed. Nothing else in this project is touched.
do $$
declare r record;
begin
    for r in select p.oid::regprocedure as sig from pg_proc p join pg_namespace n on n.oid = p.pronamespace
             where n.nspname = 'public' and (p.proname like 'frts\_%' or p.proname like '\_frts%') loop
        execute format('revoke all on function %s from public', r.sig);
    end loop;
    for r in select p.oid::regprocedure as sig from pg_proc p join pg_namespace n on n.oid = p.pronamespace
             where n.nspname = 'public' and p.proname like 'frts\_%' and p.proname not like '\_frts%' loop
        execute format('grant execute on function %s to anon, authenticated', r.sig);
    end loop;
end $$;
