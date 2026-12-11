-- Dash database, part 11: what the Nairobi copy receives.
--
-- Tables are listed one by one: Supabase's postgres role is not a superuser, and
-- "for tables in schema" needs one. Any NEW table must be added here in its own migration:
--   alter publication kenya_copy add table public.<name>;
-- then, on the copy: alter subscription kenya_copy refresh publication;
--
-- The replication slot is NOT created here: a slot with no subscriber keeps WAL forever.
-- It is created once, when the Nairobi server is ready (see supabase/kenya-copy/README.md).

create publication kenya_copy for table
  public.profiles, public.riders, public.rider_documents, public.rider_presence,
  public.user_devices, public.consents,
  public.service_areas, public.fare_rules, public.places,
  public.trips, public.trip_codes, public.trip_offers, public.trip_events, public.trip_route_points,
  public.payments, public.ratings, public.sos_events, public.audit_log,
  private.dispatch_settings, private.mpesa_callbacks;
