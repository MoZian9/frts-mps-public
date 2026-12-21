-- 0038: clearing a conversation is permanent on the side that cleared it.
-- A new message used to bring the whole hidden history back on both sides,
-- which is exactly the thing a client means when he says "I deleted it and it
-- came back". Now a new message simply arrives on top of an empty thread.
create or replace function _frts_revive_thread(p_device_id uuid)
returns void language sql security definer set search_path = public, extensions as $$
    select null::void;
$$;
