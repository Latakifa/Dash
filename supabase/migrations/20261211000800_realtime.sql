-- Dash database, part 8: Realtime channels (all private).
--   trip:<trip id>    status changes from the database; the rider's live position from the rider app
--   rider:<rider id>  new and closed offers for that rider
--   admin:live        SOS presses and new trips

create function private.broadcast_trip() returns trigger
language plpgsql security definer set search_path = '' as $$
declare msg jsonb;
begin
  if tg_op = 'UPDATE' and new.status = old.status and new.rider_id is not distinct from old.rider_id
     and new.paid_at is not distinct from old.paid_at then
    return null;
  end if;
  msg := jsonb_build_object(
    'id', new.id, 'status', new.status, 'rider_id', new.rider_id, 'fare_kes', new.fare_kes,
    'payment_method', new.payment_method, 'accepted_at', new.accepted_at, 'arrived_at', new.arrived_at,
    'started_at', new.started_at, 'completed_at', new.completed_at, 'cancelled_at', new.cancelled_at,
    'cancelled_by', new.cancelled_by, 'paid_at', new.paid_at);
  perform realtime.send(msg, 'trip_updated', 'trip:' || new.id, true);
  if tg_op = 'INSERT' then
    perform realtime.send(msg, 'trip_requested', 'admin:live', true);
  end if;
  return null;
end $$;
create trigger trips_broadcast after insert or update on public.trips
  for each row execute function private.broadcast_trip();

create function private.broadcast_offer() returns trigger
language plpgsql security definer set search_path = '' as $$
declare t public.trips;
begin
  if tg_op = 'INSERT' then
    select * into t from public.trips where id = new.trip_id;
    perform realtime.send(jsonb_build_object(
      'trip_id', t.id, 'expires_at', new.expires_at, 'distance_m', new.distance_m,
      'pickup_name', t.pickup_name,
      'pickup_lat', extensions.st_y(t.pickup_location::extensions.geometry),
      'pickup_lng', extensions.st_x(t.pickup_location::extensions.geometry),
      'destination_name', t.destination_name, 'trip_distance_m', t.distance_m, 'fare_kes', t.fare_kes,
      'payment_method', t.payment_method),
      'offer', 'rider:' || new.rider_id, true);
  elsif new.response <> old.response and new.response <> 'accepted' then
    perform realtime.send(jsonb_build_object('trip_id', new.trip_id, 'response', new.response),
                          'offer_closed', 'rider:' || new.rider_id, true);
  end if;
  return null;
end $$;
create trigger trip_offers_broadcast after insert or update of response on public.trip_offers
  for each row execute function private.broadcast_offer();

create function private.broadcast_sos() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  perform realtime.send(jsonb_build_object(
    'id', new.id, 'trip_id', new.trip_id, 'user_id', new.user_id, 'created_at', new.created_at,
    'lat', extensions.st_y(new.location::extensions.geometry),
    'lng', extensions.st_x(new.location::extensions.geometry)),
    'sos', 'admin:live', true);
  return null;
end $$;
create trigger sos_events_broadcast after insert on public.sos_events
  for each row execute function private.broadcast_sos();

-- Who may join a channel, and who may send on it.
create function private.channel_allows(topic text, sending boolean) returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare me uuid := auth.uid(); trip_id uuid;
begin
  if me is null or topic is null then return false; end if;
  if topic = 'admin:live' then
    return not sending and private.is_admin();
  end if;
  if topic = 'rider:' || me::text then
    return not sending;
  end if;
  if topic ~ '^trip:[0-9a-f-]{36}$' then
    trip_id := substr(topic, 6)::uuid;
    if sending then
      -- Only the assigned rider, only while the ride is live: their position.
      return exists (select 1 from public.trips t where t.id = trip_id and t.rider_id = me
                       and t.status in ('rider_on_the_way', 'rider_arrived', 'on_trip'));
    end if;
    return exists (select 1 from public.trips t where t.id = trip_id and me in (t.customer_id, t.rider_id))
           or private.is_admin();
  end if;
  return false;
end $$;
revoke all on function private.channel_allows(text, boolean) from public, anon;
grant execute on function private.channel_allows(text, boolean) to authenticated;


create policy "dash channels: receive" on realtime.messages for select to authenticated
  using (private.channel_allows((select realtime.topic()), false));

create policy "dash channels: send position" on realtime.messages for insert to authenticated
  with check (extension = 'broadcast' and private.channel_allows((select realtime.topic()), true));
