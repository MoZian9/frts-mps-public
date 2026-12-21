-- 0024: conversations are kept for a while, then the server clears them.
-- Orders, files of an order and everything about a release stay untouched: this
-- only clears the chat itself, which is the part that piles up.

insert into frts_settings (key, value)
select 'chat_retention_days', '7'
where not exists (select 1 from frts_settings where key = 'chat_retention_days');

create or replace function frts_chat_purge()
returns int language plpgsql security definer set search_path = public, extensions as $$
declare
    v_days int;
    v_cut timestamptz;
    v_paths text[];
    v_count int;
begin
    select coalesce(nullif(value #>> '{}', '')::int, 7) into v_days
    from frts_settings where key = 'chat_retention_days';
    v_days := greatest(coalesce(v_days, 7), 1);
    v_cut := now() - make_interval(days => v_days);

    -- The files first: their paths are on the messages that are about to go.
    select coalesce(array_agg(attachment_path), '{}')
    into v_paths
    from frts_messages
    where created_at < v_cut and coalesce(attachment_path, '') <> '';

    delete from frts_messages where created_at < v_cut;
    get diagnostics v_count = row_count;

    if array_length(v_paths, 1) > 0 then
        delete from storage.objects
        where bucket_id = 'frts-chat'
          and name = any (
              select regexp_replace(p, '^frts-chat/', '') from unnest(v_paths) as p
          );
    end if;

    return v_count;
end $$;

-- Once a day, when nothing is happening.
select cron.unschedule('frts-chat-purge')
where exists (select 1 from cron.job where jobname = 'frts-chat-purge');

select cron.schedule('frts-chat-purge', '0 3 * * *', $$select frts_chat_purge()$$);
