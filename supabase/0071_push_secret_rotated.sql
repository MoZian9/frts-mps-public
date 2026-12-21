-- The push credential in frts_settings.push_secret was rotated on 2026-12-19
-- after it had been exposed in the public config. The value itself is not
-- recorded here: the edge function frts_push and the notify functions all read
-- it from frts_settings at call time, so replacing the row was the whole change.
-- Verified after rotation: the new value is accepted and the old one is refused.
select 1;
