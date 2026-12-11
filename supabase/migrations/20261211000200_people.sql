-- Dash database, part 2: people.

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  role public.user_role not null default 'customer',
  full_name text check (char_length(full_name) <= 80),
  -- Copied from Supabase Auth so the Kenya copy holds every personal field.
  phone text unique check (phone ~ '^\+254[0-9]{9}$'),
  photo_path text,
  language text not null default 'en' check (language in ('en', 'sw')),
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger profiles_updated_at before update on public.profiles
  for each row execute function private.set_updated_at();

create table public.riders (
  id uuid primary key references public.profiles (id) on delete cascade,
  status public.rider_status not null default 'pending',
  status_reason text,
  plate text unique check (plate ~ '^[A-Z0-9 ]{4,12}$'),
  bike_make text,
  bike_colour text,
  licence_no text,
  licence_expires_on date,
  insurance_expires_on date,
  rating_avg numeric(3, 2),
  rating_count integer not null default 0,
  approved_by uuid references public.profiles (id) on delete set null,
  approved_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger riders_updated_at before update on public.riders
  for each row execute function private.set_updated_at();

create table public.rider_documents (
  id uuid primary key default gen_random_uuid(),
  rider_id uuid not null references public.riders (id) on delete cascade,
  kind public.document_kind not null,
  storage_path text not null,
  expires_on date,
  review_status public.review_status not null default 'pending',
  reviewed_by uuid references public.profiles (id) on delete set null,
  reviewed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index rider_documents_rider_idx on public.rider_documents (rider_id);
create trigger rider_documents_updated_at before update on public.rider_documents
  for each row execute function private.set_updated_at();

-- One row per rider, overwritten every 15-30 s while online. Matching reads it.
create table public.rider_presence (
  rider_id uuid primary key references public.riders (id) on delete cascade,
  online boolean not null default false,
  location extensions.geography(Point, 4326),
  heading smallint check (heading between 0 and 359),
  speed_kmh real check (speed_kmh >= 0),
  accuracy_m real check (accuracy_m >= 0),
  updated_at timestamptz not null default now()
);
create index rider_presence_online_location_idx on public.rider_presence
  using gist (location) where online;

create table public.user_devices (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles (id) on delete cascade,
  fcm_token text not null unique,
  platform text not null check (platform in ('android', 'ios', 'web')),
  app_version text,
  last_seen_at timestamptz not null default now(),
  created_at timestamptz not null default now()
);
create index user_devices_user_idx on public.user_devices (user_id);

-- Append-only proof of what each person agreed to and when.
create table public.consents (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles (id) on delete cascade,
  kind public.consent_kind not null,
  version text not null,
  granted boolean not null,
  created_at timestamptz not null default now()
);
create index consents_user_idx on public.consents (user_id, kind, created_at desc);

-- Supabase Auth stores phones without the '+'.
create function private.e164(raw text) returns text
language sql immutable set search_path = '' as $$
  select case
    when raw is null or raw = '' then null
    when left(raw, 1) = '+' then raw
    else '+' || raw
  end
$$;

-- First sign-in creates the profile; a phone change in Auth follows into profiles.
create function private.sync_profile_from_auth() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if tg_op = 'INSERT' then
    insert into public.profiles (id, phone)
    values (new.id, private.e164(new.phone))
    on conflict (id) do nothing;
  elsif new.phone is distinct from old.phone then
    update public.profiles set phone = private.e164(new.phone) where id = new.id;
  end if;
  return new;
end $$;

create trigger on_auth_user_created after insert on auth.users
  for each row execute function private.sync_profile_from_auth();
create trigger on_auth_user_phone_changed after update of phone on auth.users
  for each row execute function private.sync_profile_from_auth();
