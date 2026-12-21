-- 0041: a message from the studio reaches the phone, even with the app closed.
--
-- Until now the trigger only broadcast over Realtime, which needs an open
-- socket: nothing ever called the frts_push function, so a closed app learned
-- nothing. The trigger now also posts to that function, with the shared
-- push_secret header it requires, and only for what the studio sends - the
-- client already knows what they wrote themselves.

create or replace function frts_notify_message()
returns trigger language plpgsql security definer set search_path = public, extensions as $$
declare
    k text;
    v_url text;
    v_secret text;
    v_title text;
    v_body text;
begin
    select device_key into k from frts_devices where id = new.device_id;
    if coalesce(k, '') = '' then return new; end if;
    perform frts_notify('frts:device:' || k, 'message', jsonb_build_object('id', new.id, 'order_id', new.order_id));
    perform frts_notify('frts:admin', 'message', jsonb_build_object('id', new.id, 'device', k));

    if new.admin_id is null or coalesce(new.hidden_for_device, false) then
        return new;
    end if;

    select value #>> '{}' into v_url from frts_settings where key = 'project_url';
    select value #>> '{}' into v_secret from frts_settings where key = 'push_secret';
    if coalesce(v_url, '') = '' or coalesce(v_secret, '') = '' then
        return new;
    end if;

    v_title := 'رسالة من الاستوديو';
    v_body := coalesce(
        nullif(btrim(coalesce(new.body, '')), ''),
        case when new.attachment_path is not null then 'مرفق' else 'رسالة جديدة' end
    );
    if length(v_body) > 120 then
        v_body := left(v_body, 120) || '…';
    end if;

    perform net.http_post(
        url := v_url || '/functions/v1/frts_push',
        headers := jsonb_build_object(
            'Content-Type', 'application/json',
            'x-frts-push', v_secret
        ),
        body := jsonb_build_object(
            'device_id', new.device_id,
            'title', v_title,
            'body', v_body
        ),
        timeout_milliseconds := 5000
    );
    return new;
end $$;

-- The project url row was stored with a typo in its host (one letter off), so
-- every net.http_post built from it - the realtime broadcast as well as this
-- push - failed with "Could not resolve hostname". Correct it here.
update frts_settings
   set value = to_jsonb('https://cxkmmbunfbqsxdhvqwix.supabase.co'::text)
 where key = 'project_url';
