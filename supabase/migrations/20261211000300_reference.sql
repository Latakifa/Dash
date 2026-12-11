-- Dash database, part 3: where Dash runs, what it costs, and named places.

create table public.service_areas (
  id uuid primary key default gen_random_uuid(),
  name text not null unique,
  boundary extensions.geography(MultiPolygon, 4326) not null,
  active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index service_areas_boundary_idx on public.service_areas using gist (boundary);
create trigger service_areas_updated_at before update on public.service_areas
  for each row execute function private.set_updated_at();

-- fare = max(minimum, base + per_km x km + per_min x min), rounded to the nearest KES 10
-- (the formula in the app's BodaFare).
create table public.fare_rules (
  id uuid primary key default gen_random_uuid(),
  service_area_id uuid not null references public.service_areas (id) on delete restrict,
  base_kes integer not null check (base_kes >= 0),
  per_km_kes integer not null check (per_km_kes >= 0),
  per_min_kes integer not null default 0 check (per_min_kes >= 0),
  minimum_kes integer not null check (minimum_kes > 0),
  max_distance_km integer not null default 40 check (max_distance_km > 0),
  active_from timestamptz not null default now(),
  active_to timestamptz,
  created_at timestamptz not null default now(),
  check (active_to is null or active_to > active_from)
);
-- One open rule per area; changing prices closes the old rule and opens a new one.
create unique index fare_rules_one_open_idx on public.fare_rules (service_area_id) where active_to is null;

create table public.places (
  id uuid primary key default gen_random_uuid(),
  source public.place_source not null,
  source_id text,
  name text not null,
  kind text,
  address text,
  location extensions.geography(Point, 4326) not null,
  confidence numeric(3, 2) check (confidence between 0 and 1),
  review_status public.place_review not null default 'verified',
  reviewed_by uuid references public.profiles (id) on delete set null,
  reviewed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (source, source_id)
);
create index places_location_idx on public.places using gist (location);
create index places_name_trgm_idx on public.places using gin (name extensions.gin_trgm_ops);
create trigger places_updated_at before update on public.places
  for each row execute function private.set_updated_at();

-- Tunable dispatch rules (an open decision in the design; these are starting values).
create table private.dispatch_settings (
  id boolean primary key default true check (id),
  search_radius_m integer not null default 3000,
  riders_per_round integer not null default 3,
  offer_seconds integer not null default 20,
  max_rounds integer not null default 3,
  presence_fresh_seconds integer not null default 60
);
insert into private.dispatch_settings default values;

create function private.fare_for(rule public.fare_rules, distance_m integer, duration_s integer)
returns integer language sql immutable set search_path = '' as $$
  select (round(greatest(
    rule.minimum_kes::numeric,
    rule.base_kes + rule.per_km_kes * distance_m / 1000.0 + rule.per_min_kes * duration_s / 60.0
  ) / 10) * 10)::integer
$$;
