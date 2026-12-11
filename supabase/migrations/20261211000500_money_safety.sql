-- Dash database, part 5: payments, ratings, SOS and the admin audit log.

create table public.payments (
  id uuid primary key default gen_random_uuid(),
  trip_id uuid not null references public.trips (id) on delete cascade,
  method public.payment_method not null,
  amount_kes integer not null check (amount_kes > 0),
  status public.payment_status not null default 'pending',
  payer_phone text check (payer_phone ~ '^\+254[0-9]{9}$'),
  mpesa_checkout_request_id text unique,
  mpesa_merchant_request_id text,
  mpesa_receipt text unique,
  result_code integer,
  result_desc text,
  paid_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index payments_trip_idx on public.payments (trip_id);
create unique index payments_one_paid_per_trip on public.payments (trip_id) where status = 'paid';
create trigger payments_updated_at before update on public.payments
  for each row execute function private.set_updated_at();

-- Raw Safaricom callbacks, exactly as received. Apps cannot reach this schema.
create table private.mpesa_callbacks (
  id bigint generated always as identity primary key,
  checkout_request_id text,
  body jsonb not null,
  received_at timestamptz not null default now()
);
create index mpesa_callbacks_checkout_idx on private.mpesa_callbacks (checkout_request_id);

create table public.ratings (
  trip_id uuid not null references public.trips (id) on delete cascade,
  rater_id uuid not null references public.profiles (id) on delete cascade,
  ratee_id uuid not null references public.profiles (id) on delete cascade,
  stars smallint not null check (stars between 1 and 5),
  tags text[] not null default '{}',
  comment text check (char_length(comment) <= 500),
  created_at timestamptz not null default now(),
  primary key (trip_id, rater_id)
);
create index ratings_ratee_idx on public.ratings (ratee_id);

create function private.refresh_rider_rating() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  update public.riders r
     set rating_avg = s.avg, rating_count = s.n
    from (select round(avg(stars)::numeric, 2) as avg, count(*)::integer as n
            from public.ratings where ratee_id = new.ratee_id) s
   where r.id = new.ratee_id;
  return null;
end $$;
create trigger ratings_refresh_rider after insert on public.ratings
  for each row execute function private.refresh_rider_rating();

create table public.sos_events (
  id uuid primary key default gen_random_uuid(),
  trip_id uuid references public.trips (id) on delete set null,
  user_id uuid not null references public.profiles (id) on delete cascade,
  location extensions.geography(Point, 4326),
  handled_by uuid references public.profiles (id) on delete set null,
  handled_at timestamptz,
  notes text,
  created_at timestamptz not null default now()
);
create index sos_events_open_idx on public.sos_events (created_at desc) where handled_at is null;

create table public.audit_log (
  id bigint generated always as identity primary key,
  actor_id uuid,
  action text not null,
  entity text not null,
  entity_id text,
  data jsonb,
  created_at timestamptz not null default now()
);
create index audit_log_entity_idx on public.audit_log (entity, entity_id);

create function private.audit(action text, entity text, entity_id text, data jsonb default null)
returns void language sql security definer set search_path = '' as $$
  insert into public.audit_log (actor_id, action, entity, entity_id, data)
  values (auth.uid(), action, entity, entity_id, data)
$$;
