-- FRTS MPS backend. Everything lives in the public schema with the frts_ prefix,
-- and every read/write goes through a SECURITY DEFINER function. No table is
-- reachable with the anon key directly.

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------- reference
create table if not exists frts_settings (
    key   text primary key,
    value jsonb not null,
    updated_at timestamptz not null default now()
);

create table if not exists frts_prices (
    key        text primary key,
    amount     int  not null check (amount >= 0),
    updated_at timestamptz not null default now()
);

create table if not exists frts_platforms (
    id     serial primary key,
    name   text not null unique,
    active boolean not null default true,
    sort   int not null default 0
);

create table if not exists frts_genres (
    id     serial primary key,
    name   text not null unique,
    active boolean not null default true,
    sort   int not null default 0
);

-- ---------------------------------------------------------------- clients
create table if not exists frts_devices (
    id           uuid primary key default gen_random_uuid(),
    device_key   text not null unique,
    phone        text,
    app_version  text,
    push_token   text,
    blocked      boolean not null default false,
    created_at   timestamptz not null default now(),
    last_seen_at timestamptz not null default now()
);

create table if not exists frts_artist_profiles (
    id           uuid primary key default gen_random_uuid(),
    device_id    uuid not null references frts_devices(id) on delete cascade,
    artist_name  text not null,
    spotify_url  text,
    apple_url    text,
    created_at   timestamptz not null default now()
);

-- ---------------------------------------------------------------- admins
create table if not exists frts_admins (
    id           uuid primary key default gen_random_uuid(),
    email        text not null unique,
    name         text not null,
    pass_hash    text not null,
    created_at   timestamptz not null default now(),
    last_seen_at timestamptz
);

create table if not exists frts_admin_sessions (
    token        text primary key,
    admin_id     uuid not null references frts_admins(id) on delete cascade,
    created_at   timestamptz not null default now(),
    last_seen_at timestamptz not null default now()
);

-- ---------------------------------------------------------------- orders
create table if not exists frts_orders (
    id             uuid primary key default gen_random_uuid(),
    device_id      uuid not null references frts_devices(id) on delete cascade,
    kind           text not null check (kind in ('track', 'beat', 'custom')),
    status         text not null default 'pending_review',
    transfer_path  text,
    total          int,
    note           text,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    decided_by     uuid references frts_admins(id),
    decided_at     timestamptz,
    reject_reason  text
);
create index if not exists frts_orders_device_idx on frts_orders (device_id, created_at desc);
create index if not exists frts_orders_status_idx on frts_orders (kind, status, created_at desc);

create table if not exists frts_track_items (
    id                 uuid primary key default gen_random_uuid(),
    order_id           uuid not null references frts_orders(id) on delete cascade,
    position           int not null default 1,
    -- what the client submitted
    track_name         text not null,
    artist_name        text not null,
    explicit           boolean not null default false,
    genre              text,
    platforms          text[] not null default '{}',
    has_profile        boolean not null default false,
    spotify_url        text,
    apple_url          text,
    speed              text not null,
    due_date           date,
    price              int not null default 0,
    discount_pct       int not null default 0,
    discount_amount    int not null default 0,
    audio_path         text,
    cover_path         text,
    audio_bytes        bigint,
    cover_bytes        bigint,
    audio_parts        int not null default 1,
    audio_language     text,
    secondary_genre    text,
    instrumental       boolean not null default false,
    version_type       text not null default 'standard',
    version_note       text,
    featured_artist    text,
    songwriter         text not null default 'original',
    -- the authoritative version: copied from the client values at approval,
    -- then edited by an admin. The uploader reads these and nothing else.
    final_track_name   text,
    final_artist_name  text,
    final_explicit     boolean,
    final_genre        text,
    final_platforms    text[],
    final_has_profile  boolean,
    final_spotify_url  text,
    final_apple_url    text,
    final_release_date date,
    -- lifecycle
    status             text not null default 'pending_review',
    upload_state       text,
    upload_error       text,
    uploaded_at        timestamptz,
    isrc               text,
    upc                text,
    store_links        jsonb,
    live_at            timestamptz,
    meta_note          text,
    updated_at         timestamptz not null default now()
);
create index if not exists frts_items_order_idx on frts_track_items (order_id, position);
create index if not exists frts_items_queue_idx on frts_track_items (status, upload_state, due_date);

create table if not exists frts_beats (
    id            uuid primary key default gen_random_uuid(),
    title         text not null,
    bpm           int,
    music_key     text,
    genre         text,
    sample_path   text,
    wav_path      text,
    stems_path    text,
    active        boolean not null default true,
    sold          boolean not null default false,
    sold_order_id uuid,
    sold_device_id uuid references frts_devices(id) on delete set null,
    sort          int not null default 0,
    created_at    timestamptz not null default now()
);

create table if not exists frts_beat_items (
    id              uuid primary key default gen_random_uuid(),
    order_id        uuid not null references frts_orders(id) on delete cascade,
    beat_id         uuid references frts_beats(id) on delete set null,
    custom_name     text,
    custom_whatsapp text,
    price           int
);

create table if not exists frts_purchases (
    id          uuid primary key default gen_random_uuid(),
    device_id   uuid not null references frts_devices(id) on delete cascade,
    order_id    uuid references frts_orders(id) on delete set null,
    beat_id     uuid references frts_beats(id) on delete set null,
    delivered_at timestamptz not null default now()
);
create index if not exists frts_purchases_device_idx on frts_purchases (device_id, delivered_at desc);

create table if not exists frts_messages (
    id         uuid primary key default gen_random_uuid(),
    device_id  uuid not null references frts_devices(id) on delete cascade,
    order_id   uuid references frts_orders(id) on delete set null,
    admin_id   uuid references frts_admins(id),
    body       text not null,
    created_at timestamptz not null default now(),
    read_at    timestamptz
);
create index if not exists frts_messages_device_idx on frts_messages (device_id, created_at desc);

create table if not exists frts_releases (
    id           serial primary key,
    app          text not null,
    version_code int not null,
    version_name text not null,
    apk_url      text not null,
    sha256       text,
    notes        text,
    created_at   timestamptz not null default now()
);

-- ---------------------------------------------------------------- lock down
do $$
declare t text;
begin
    foreach t in array array[
        'frts_settings','frts_prices','frts_platforms','frts_genres','frts_devices',
        'frts_artist_profiles','frts_admins','frts_admin_sessions','frts_orders',
        'frts_track_items','frts_beats','frts_beat_items','frts_purchases',
        'frts_messages','frts_releases'
    ] loop
        execute format('alter table %I enable row level security', t);
        execute format('revoke all on %I from anon, authenticated', t);
    end loop;
end $$;
