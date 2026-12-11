-- Dash database, part 10: scheduled jobs (offer expiry and data retention).
-- Retention periods are proposals for the data protection impact assessment.

create function private.run_retention() returns void
language plpgsql security definer set search_path = '' as $$
begin
  -- GPS trails: 90 days.
  delete from public.trip_route_points where recorded_at < now() - interval '90 days';

  -- Trips after 2 years: places reduced to the service area's centre, names and route cleared.
  update public.trips t
     set pickup_location = extensions.st_centroid(a.boundary::extensions.geometry)::extensions.geography,
         destination_location = extensions.st_centroid(a.boundary::extensions.geometry)::extensions.geography,
         pickup_name = 'Removed', destination_name = 'Removed',
         pickup_address = null, destination_address = null,
         pickup_place_id = null, destination_place_id = null,
         route_polyline = null, cancel_reason = null, anonymised_at = now()
    from public.service_areas a
   where a.id = t.service_area_id and t.anonymised_at is null
     and t.requested_at < now() - interval '2 years';

  delete from public.payments where created_at < now() - interval '7 years';
  delete from private.mpesa_callbacks where received_at < now() - interval '7 years';
  delete from public.sos_events where created_at < now() - interval '2 years';
  delete from public.audit_log where created_at < now() - interval '7 years';

  -- Closed accounts: personal details cleared 30 days after closing.
  update public.profiles
     set full_name = null, phone = null, photo_path = null
   where deleted_at < now() - interval '30 days' and (full_name is not null or phone is not null);
  delete from public.rider_documents d using public.profiles p
   where p.id = d.rider_id and p.deleted_at < now() - interval '30 days';
  delete from public.user_devices d using public.profiles p
   where p.id = d.user_id and p.deleted_at is not null;
end $$;
revoke all on function private.run_retention() from public, anon, authenticated;

-- pg_cron on Supabase; the Kenya copy's stand-in records the jobs without running them.
do $$
begin
  if exists (select 1 from pg_available_extensions where name = 'pg_cron') then
    create extension if not exists pg_cron;
  end if;
  begin
    perform cron.schedule('dash-expire-offers', '5 seconds', 'select private.expire_offers()');
  exception when others then
    -- Older pg_cron without second-level schedules: once a minute.
    perform cron.schedule('dash-expire-offers', '* * * * *', 'select private.expire_offers()');
  end;
  -- 02:30 in Nairobi (UTC+3).
  perform cron.schedule('dash-retention', '30 23 * * *', 'select private.run_retention()');
end $$;
