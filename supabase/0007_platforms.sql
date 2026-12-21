-- 0007: the store list is exactly the six the distribution site names.
delete from frts_platforms;

insert into frts_platforms (name, sort) values
    ('Amazon', 1),
    ('Anghami', 2),
    ('Apple Music', 3),
    ('Meta', 4),
    ('SoundCloud (WDWK Distro)', 5),
    ('Spotify', 6);
