-- 0008: the final store list. Apple Music and TikTok are out of the picker
-- (the site is reintegrating them); the artist-profile Apple Music link stays.
delete from frts_platforms;

insert into frts_platforms (name, sort) values
    ('Spotify', 1),
    ('Amazon Music', 2),
    ('Deezer', 3),
    ('Meta', 4),
    ('SoundCloud', 5),
    ('RX Music', 6),
    ('Anghami', 7);
