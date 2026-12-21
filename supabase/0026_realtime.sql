-- 0026: the chat and the orders push themselves instead of being pulled.
--
-- A row that changes asks Supabase Realtime to broadcast on a topic the right
-- side is already listening to: the client's own topic (its device key, which is
-- a secret only that device and the server hold) and the admin topic. Nothing is
-- exposed through the tables: the anon role still has no access to them, and the
-- broadcast carries only an id, never the message body or an order's contents.

insert into frts_settings (key, value)
select 'project_url', to_jsonb('https://cxkmmbunfbqsxdhvqwix.supabase.co'::text)
where not exists (select 1 from frts_settings where key = 'project_url');

insert into frts_settings (key, value)
select 'realtime_anon', to_jsonb('eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImN4a21tYnVuZmJxc3hkaHZxd2l4Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTM3NTg4NDQsImV4cCI6MjEwOTMzNDg0NH0.S2YLzs8tL2OvsFtAbszk6rciABqS-rz3Ln94VkKRG8M'::text)
where not exists (select 1 from frts_settings where key = 'realtime_anon');

create or replace function frts_notify(p_topic text, p_event text, p_payload jsonb)
returns void language plpgsql security definer set search_path = public, extensions as $$
declare
    v_url text;
    v_key text;
begin
    select value #>> '{}' into v_url from frts_settings where key = 'project_url';
    select value #>> '{}' into v_key from frts_settings where key = 'realtime_anon';
    if coalesce(v_url, '') = '' or coalesce(v_key, '') = '' then return; end if;
    perform net.http_post(
        url := v_url || '/realtime/v1/api/broadcast',
        headers := jsonb_build_object(
            'Content-Type', 'application/json',
            'apikey', v_key,
            'Authorization', 'Bearer ' || v_key
        ),
        body := jsonb_build_object('messages', jsonb_build_array(jsonb_build_object(
            'topic', p_topic, 'event', p_event, 'payload', p_payload
        )))
    );
end $$;

create or replace function frts_notify_message()
returns trigger language plpgsql security definer set search_path = public, extensions as $$
declare k text;
begin
    select device_key into k from frts_devices where id = new.device_id;
    if coalesce(k, '') = '' then return new; end if;
    perform frts_notify('frts:device:' || k, 'message', jsonb_build_object('id', new.id, 'order_id', new.order_id));
    perform frts_notify('frts:admin', 'message', jsonb_build_object('id', new.id, 'device', k));
    return new;
end $$;

create or replace function frts_notify_order()
returns trigger language plpgsql security definer set search_path = public, extensions as $$
declare k text;
begin
    select device_key into k from frts_devices where id = new.device_id;
    if coalesce(k, '') = '' then return new; end if;
    perform frts_notify('frts:device:' || k, 'order', jsonb_build_object('id', new.id, 'status', new.status));
    perform frts_notify('frts:admin', 'order', jsonb_build_object('id', new.id, 'status', new.status, 'device', k));
    return new;
end $$;

drop trigger if exists frts_messages_notify on frts_messages;
create trigger frts_messages_notify after insert on frts_messages
for each row execute function frts_notify_message();

drop trigger if exists frts_orders_notify on frts_orders;
create trigger frts_orders_notify after insert or update of status on frts_orders
for each row execute function frts_notify_order();
