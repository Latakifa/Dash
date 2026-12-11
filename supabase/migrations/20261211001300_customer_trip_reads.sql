-- Dash database, part 13: what the customer app reads about its own rides.
--
-- One shape for every trip the app sees (my_current_trip, my_trip, my_trips), with the
-- coordinates as plain numbers: read straight from the table, PostgREST would send them as hex.
-- The start code is included while the ride is live, for the customer only.

create function private.customer_trip_json(t public.trips, me uuid) returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'id', t.id, 'status', t.status, 'rider_id', t.rider_id,
    'pickup_name', t.pickup_name, 'pickup_address', t.pickup_address, 'pickup_place_id', t.pickup_place_id,
    'pickup_lat', extensions.st_y(t.pickup_location::extensions.geometry),
    'pickup_lng', extensions.st_x(t.pickup_location::extensions.geometry),
    'destination_name', t.destination_name, 'destination_address', t.destination_address,
    'destination_place_id', t.destination_place_id,
    'destination_lat', extensions.st_y(t.destination_location::extensions.geometry),
    'destination_lng', extensions.st_x(t.destination_location::extensions.geometry),
    'distance_m', t.distance_m, 'duration_s', t.duration_s, 'route_polyline', t.route_polyline,
    'fare_kes', t.fare_kes, 'payment_method', t.payment_method,
    'requested_at', t.requested_at, 'accepted_at', t.accepted_at, 'arrived_at', t.arrived_at,
    'started_at', t.started_at, 'completed_at', t.completed_at, 'cancelled_at', t.cancelled_at,
    'cancelled_by', t.cancelled_by, 'paid_at', t.paid_at,
    'code', case when t.status in ('searching', 'rider_on_the_way', 'rider_arrived')
                 then (select k.code from public.trip_codes k where k.trip_id = t.id) end,
    'my_stars', (select r.stars from public.ratings r where r.trip_id = t.id and r.rater_id = me))
$$;

-- The ride to show when the app opens: one still in progress, or one that ended in the last
-- two hours and that the customer hasn't rated yet. Null when there is none.
create function public.my_current_trip() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare me uuid := private.require_user(); t public.trips;
begin
  select * into t from public.trips
   where customer_id = me
     and (status in ('searching', 'rider_on_the_way', 'rider_arrived', 'on_trip')
          or (status = 'completed' and completed_at > now() - interval '2 hours'
              and not exists (select 1 from public.ratings r where r.trip_id = trips.id and r.rater_id = me)))
   order by requested_at desc
   limit 1;
  if t.id is null then return null; end if;
  return private.customer_trip_json(t, me);
end $$;

create function public.my_trip(p_trip_id uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare me uuid := private.require_user(); t public.trips;
begin
  select * into t from public.trips where id = p_trip_id and customer_id = me;
  if t.id is null then perform private.fail('not_your_trip'); end if;
  return private.customer_trip_json(t, me);
end $$;

-- Finished rides, newest first.
create function public.my_trips(p_limit integer default 30) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare me uuid := private.require_user();
begin
  return coalesce((
    select jsonb_agg(private.customer_trip_json(t, me) order by t.requested_at desc)
      from (select * from public.trips
             where customer_id = me and status = 'completed' and anonymised_at is null
             order by requested_at desc
             limit least(greatest(coalesce(p_limit, 30), 1), 100)) t
  ), '[]'::jsonb);
end $$;

revoke all on function private.customer_trip_json(public.trips, uuid) from public, anon, authenticated;
revoke all on function public.my_current_trip(), public.my_trip(uuid), public.my_trips(integer)
  from public, anon;
grant execute on function public.my_current_trip(), public.my_trip(uuid), public.my_trips(integer)
  to authenticated;
