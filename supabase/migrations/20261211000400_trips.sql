-- Dash database, part 4: trips.

create table public.trips (
  id uuid primary key default gen_random_uuid(),
  customer_id uuid references public.profiles (id) on delete set null,
  rider_id uuid references public.riders (id) on delete set null,
  status public.trip_status not null default 'searching',
  service_area_id uuid not null references public.service_areas (id),
  fare_rule_id uuid not null references public.fare_rules (id),
  pickup_location extensions.geography(Point, 4326) not null,
  pickup_name text not null,
  pickup_address text,
  pickup_place_id uuid references public.places (id) on delete set null,
  destination_location extensions.geography(Point, 4326) not null,
  destination_name text not null,
  destination_address text,
  destination_place_id uuid references public.places (id) on delete set null,
  distance_m integer not null check (distance_m > 0),
  duration_s integer not null check (duration_s >= 0),
  route_polyline text,
  fare_kes integer not null check (fare_kes > 0),
  payment_method public.payment_method not null default 'cash',
  offer_round smallint not null default 0,
  requested_at timestamptz not null default now(),
  accepted_at timestamptz,
  arrived_at timestamptz,
  started_at timestamptz,
  completed_at timestamptz,
  cancelled_at timestamptz,
  cancelled_by public.cancel_party,
  cancel_reason text check (char_length(cancel_reason) <= 200),
  paid_at timestamptz,
  anonymised_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index trips_customer_idx on public.trips (customer_id, requested_at desc);
create index trips_rider_idx on public.trips (rider_id, requested_at desc);
create index trips_searching_idx on public.trips (requested_at) where status = 'searching';
-- One ride at a time per person.
create unique index trips_one_active_per_customer on public.trips (customer_id)
  where status in ('searching', 'rider_on_the_way', 'rider_arrived', 'on_trip');
create unique index trips_one_active_per_rider on public.trips (rider_id)
  where status in ('rider_on_the_way', 'rider_arrived', 'on_trip');
create trigger trips_updated_at before update on public.trips
  for each row execute function private.set_updated_at();

-- Kept apart from trips so the rider can't read it; the rider types it to start the ride.
create table public.trip_codes (
  trip_id uuid primary key references public.trips (id) on delete cascade,
  code text not null check (code ~ '^[0-9]{4}$'),
  failed_attempts smallint not null default 0
);

create table public.trip_offers (
  trip_id uuid not null references public.trips (id) on delete cascade,
  rider_id uuid not null references public.riders (id) on delete cascade,
  round smallint not null,
  distance_m integer not null,
  offered_at timestamptz not null default now(),
  expires_at timestamptz not null,
  response public.offer_response not null default 'pending',
  responded_at timestamptz,
  primary key (trip_id, rider_id)
);
create index trip_offers_pending_rider_idx on public.trip_offers (rider_id) where response = 'pending';
create index trip_offers_pending_expiry_idx on public.trip_offers (expires_at) where response = 'pending';

-- Every status change, written by trigger, never edited.
create table public.trip_events (
  id bigint generated always as identity primary key,
  trip_id uuid not null references public.trips (id) on delete cascade,
  actor_id uuid,
  from_status public.trip_status,
  to_status public.trip_status not null,
  data jsonb,
  created_at timestamptz not null default now()
);
create index trip_events_trip_idx on public.trip_events (trip_id, created_at);

-- GPS trail during the ride, about every 15 s; deleted after 90 days.
create table public.trip_route_points (
  trip_id uuid not null references public.trips (id) on delete cascade,
  recorded_at timestamptz not null,
  location extensions.geography(Point, 4326) not null,
  primary key (trip_id, recorded_at)
);

-- Only these moves are allowed; each one stamps its time.
create function private.check_trip_transition() returns trigger
language plpgsql set search_path = '' as $$
begin
  if new.status = old.status then
    return new;
  end if;
  if not (
    (old.status = 'searching' and new.status in ('rider_on_the_way', 'no_rider_found', 'cancelled')) or
    (old.status = 'rider_on_the_way' and new.status in ('rider_arrived', 'cancelled')) or
    (old.status = 'rider_arrived' and new.status in ('on_trip', 'cancelled')) or
    (old.status = 'on_trip' and new.status = 'completed')
  ) then
    raise exception using errcode = 'P0001', message = 'bad_transition',
      detail = format('%s -> %s', old.status, new.status);
  end if;
  case new.status
    when 'rider_on_the_way' then new.accepted_at := coalesce(new.accepted_at, now());
    when 'rider_arrived' then new.arrived_at := coalesce(new.arrived_at, now());
    when 'on_trip' then new.started_at := coalesce(new.started_at, now());
    when 'completed' then new.completed_at := coalesce(new.completed_at, now());
    when 'cancelled' then new.cancelled_at := coalesce(new.cancelled_at, now());
    else null;
  end case;
  return new;
end $$;
create trigger trips_check_transition before update of status on public.trips
  for each row execute function private.check_trip_transition();

create function private.log_trip_event() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if tg_op = 'INSERT' then
    insert into public.trip_events (trip_id, actor_id, from_status, to_status)
    values (new.id, auth.uid(), null, new.status);
  elsif new.status is distinct from old.status then
    insert into public.trip_events (trip_id, actor_id, from_status, to_status, data)
    values (new.id, auth.uid(), old.status, new.status,
            case when new.status = 'cancelled'
                 then jsonb_build_object('by', new.cancelled_by, 'reason', new.cancel_reason) end);
  end if;
  return null;
end $$;
create trigger trips_log_event after insert or update of status on public.trips
  for each row execute function private.log_trip_event();
