-- Dash database, part 6: the server functions. Apps change data only through these.
--
-- Errors: most functions raise a short code (errcode P0001, message e.g. 'not_your_trip').
-- Where the attempt itself must be remembered (a wrong start code, a trip another rider
-- took first) the function returns {"ok": false, "error": "<code>"} instead of raising.

------------------------------------------------------------------------------------------
-- Helpers
------------------------------------------------------------------------------------------

create function private.point(lat double precision, lng double precision)
returns extensions.geography language plpgsql immutable set search_path = '' as $$
begin
  if lat is null or lng is null or lat not between -5 and 5 or lng not between 33 and 42.5 then
    raise exception using errcode = 'P0001', message = 'bad_location';
  end if;
  return extensions.st_setsrid(extensions.st_makepoint(lng, lat), 4326)::extensions.geography;
end $$;

create function private.require_user() returns uuid
language plpgsql stable set search_path = '' as $$
declare me uuid := auth.uid();
begin
  if me is null then perform private.fail('not_signed_in'); end if;
  return me;
end $$;

create function private.require_rider(must_be_approved boolean default true) returns uuid
language plpgsql stable security definer set search_path = '' as $$
declare me uuid := private.require_user(); st public.rider_status;
begin
  select status into st from public.riders where id = me;
  if st is null then perform private.fail('not_a_rider'); end if;
  if must_be_approved and st <> 'approved' then perform private.fail('rider_not_approved'); end if;
  return me;
end $$;

create function private.require_admin() returns uuid
language plpgsql stable set search_path = '' as $$
declare me uuid := private.require_user();
begin
  if not private.is_admin() then perform private.fail('not_allowed'); end if;
  return me;
end $$;

-- NULL-safe: a trip still searching has no rider, and "me not in (customer, null)" is never true.
create function private.is_party(me uuid, t public.trips) returns boolean
language sql immutable set search_path = '' as $$
  select me is not null and t.id is not null and (me = t.customer_id or me = t.rider_id) is true
$$;

-- The open fare rule of the active service area that covers a point.
create function private.rule_at(pickup extensions.geography) returns public.fare_rules
language sql stable security definer set search_path = '' as $$
  select f.*
    from public.service_areas a
    join public.fare_rules f on f.service_area_id = a.id and f.active_to is null
   where a.active and extensions.st_covers(a.boundary, pickup)
   order by a.created_at
   limit 1
$$;

------------------------------------------------------------------------------------------
-- Auth: role claim in the sign-in token
------------------------------------------------------------------------------------------

create function public.custom_access_token_hook(event jsonb) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare r public.user_role; claims jsonb;
begin
  select role into r from public.profiles where id = (event ->> 'user_id')::uuid;
  claims := jsonb_set(event -> 'claims', '{user_role}', to_jsonb(coalesce(r, 'customer')::text));
  return jsonb_set(event, '{claims}', claims);
end $$;

------------------------------------------------------------------------------------------
-- Dispatch
------------------------------------------------------------------------------------------

-- Offers the trip to the nearest free, approved, online riders. Returns how many were asked.
create function private.offer_round(p_trip_id uuid) returns integer
language plpgsql security definer set search_path = '' as $$
declare s private.dispatch_settings; t public.trips; n integer;
begin
  select * into s from private.dispatch_settings;
  update public.trips set offer_round = offer_round + 1
   where id = p_trip_id and status = 'searching'
   returning * into t;
  if t.id is null then return 0; end if;

  insert into public.trip_offers (trip_id, rider_id, round, distance_m, expires_at)
  select t.id, c.rider_id, t.offer_round, c.d, now() + make_interval(secs => s.offer_seconds)
    from (
      select p.rider_id,
             extensions.st_distance(p.location, t.pickup_location)::integer as d,
             p.location operator(extensions.<->) t.pickup_location as nearness
        from public.rider_presence p
        join public.riders r on r.id = p.rider_id and r.status = 'approved'
       where p.online
         and p.rider_id is distinct from t.customer_id
         and p.updated_at > now() - make_interval(secs => s.presence_fresh_seconds)
         and extensions.st_dwithin(p.location, t.pickup_location, s.search_radius_m)
         and not exists (select 1 from public.trips a
                          where a.rider_id = p.rider_id
                            and a.status in ('rider_on_the_way', 'rider_arrived', 'on_trip'))
         and not exists (select 1 from public.trip_offers o
                          where o.rider_id = p.rider_id
                            and (o.trip_id = t.id or o.response = 'pending'))
       order by nearness
       limit s.riders_per_round
    ) c;
  get diagnostics n = row_count;
  return n;
end $$;

-- A searching trip with no open offers either gets another round or gives up.
create function private.advance_dispatch(p_trip_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare s private.dispatch_settings; t public.trips;
begin
  select * into s from private.dispatch_settings;
  select * into t from public.trips where id = p_trip_id and status = 'searching' for update;
  if t.id is null then return; end if;
  if exists (select 1 from public.trip_offers where trip_id = t.id and response = 'pending') then
    return;
  end if;
  if t.offer_round >= s.max_rounds then
    update public.trips set status = 'no_rider_found', cancelled_by = 'system' where id = t.id;
  else
    perform private.offer_round(t.id);
  end if;
end $$;

-- Run by the scheduler every few seconds.
create function private.expire_offers() returns void
language plpgsql security definer set search_path = '' as $$
declare r record;
begin
  update public.trip_offers set response = 'expired', responded_at = now()
   where response = 'pending' and expires_at <= now();
  for r in
    select t.id from public.trips t
     where t.status = 'searching'
       and not exists (select 1 from public.trip_offers o where o.trip_id = t.id and o.response = 'pending')
  loop
    perform private.advance_dispatch(r.id);
  end loop;
end $$;

------------------------------------------------------------------------------------------
-- Customer: quote and request (request is called by the trips-request Edge Function)
------------------------------------------------------------------------------------------

create function public.quote_fare(
  p_pickup_lat double precision, p_pickup_lng double precision,
  p_distance_m integer, p_duration_s integer
) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare rule public.fare_rules;
begin
  rule := private.rule_at(private.point(p_pickup_lat, p_pickup_lng));
  if rule.id is null then
    return jsonb_build_object('ok', false, 'error', 'outside_service_area');
  end if;
  if p_distance_m > rule.max_distance_km * 1000 then
    return jsonb_build_object('ok', false, 'error', 'too_far', 'max_distance_km', rule.max_distance_km);
  end if;
  return jsonb_build_object('ok', true, 'fare_rule_id', rule.id,
                            'fare_kes', private.fare_for(rule, p_distance_m, p_duration_s));
end $$;

-- The route (distance, time, polyline) comes from OSRM through the Edge Function, never the app.
create function public.create_trip(
  p_customer_id uuid,
  p_pickup_lat double precision, p_pickup_lng double precision,
  p_pickup_name text, p_pickup_address text, p_pickup_place_id uuid,
  p_destination_lat double precision, p_destination_lng double precision,
  p_destination_name text, p_destination_address text, p_destination_place_id uuid,
  p_distance_m integer, p_duration_s integer, p_route_polyline text,
  p_payment_method public.payment_method
) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  pickup extensions.geography := private.point(p_pickup_lat, p_pickup_lng);
  rule public.fare_rules;
  t public.trips;
  code text := lpad((floor(random() * 10000))::integer::text, 4, '0');
  asked integer;
begin
  if not exists (select 1 from public.profiles where id = p_customer_id and deleted_at is null) then
    perform private.fail('no_profile');
  end if;
  rule := private.rule_at(pickup);
  if rule.id is null then perform private.fail('outside_service_area'); end if;
  if p_distance_m > rule.max_distance_km * 1000 then perform private.fail('too_far'); end if;

  begin
    insert into public.trips (
      customer_id, service_area_id, fare_rule_id,
      pickup_location, pickup_name, pickup_address, pickup_place_id,
      destination_location, destination_name, destination_address, destination_place_id,
      distance_m, duration_s, route_polyline, fare_kes, payment_method)
    values (
      p_customer_id, rule.service_area_id, rule.id,
      pickup, p_pickup_name, p_pickup_address, p_pickup_place_id,
      private.point(p_destination_lat, p_destination_lng), p_destination_name,
      p_destination_address, p_destination_place_id,
      p_distance_m, p_duration_s, p_route_polyline,
      private.fare_for(rule, p_distance_m, p_duration_s), p_payment_method)
    returning * into t;
  exception when unique_violation then
    perform private.fail('already_on_a_trip');
  end;

  insert into public.trip_codes (trip_id, code) values (t.id, code);
  asked := private.offer_round(t.id);
  select * into t from public.trips where id = t.id;
  return jsonb_build_object('trip', to_jsonb(t), 'code', code, 'riders_asked', asked);
end $$;

------------------------------------------------------------------------------------------
-- Rider: going online, position, offers and the ride itself
------------------------------------------------------------------------------------------

create function public.set_online(p_online boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_rider(p_online);
begin
  insert into public.rider_presence (rider_id, online, updated_at)
  values (me, p_online, now())
  on conflict (rider_id) do update set online = excluded.online, updated_at = now();
end $$;

-- Every 15-30 s while online. The live dot customers watch goes over the trip channel instead.
create function public.update_location(
  p_lat double precision, p_lng double precision,
  p_heading integer default null, p_speed_kmh real default null, p_accuracy_m real default null
) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_rider(false); here extensions.geography := private.point(p_lat, p_lng);
        ride uuid;
begin
  insert into public.rider_presence (rider_id, location, heading, speed_kmh, accuracy_m, updated_at)
  values (me, here, p_heading, p_speed_kmh, p_accuracy_m, now())
  on conflict (rider_id) do update
    set location = excluded.location, heading = excluded.heading, speed_kmh = excluded.speed_kmh,
        accuracy_m = excluded.accuracy_m, updated_at = now();

  select id into ride from public.trips where rider_id = me and status = 'on_trip';
  if ride is not null and not exists (
    select 1 from public.trip_route_points
     where trip_id = ride and recorded_at > now() - interval '10 seconds') then
    insert into public.trip_route_points (trip_id, recorded_at, location)
    values (ride, now(), here) on conflict do nothing;
  end if;
end $$;

create function public.accept_offer(p_trip_id uuid) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_rider(true); t public.trips;
begin
  update public.trip_offers set response = 'accepted', responded_at = now()
   where trip_id = p_trip_id and rider_id = me and response = 'pending' and expires_at > now();
  if not found then perform private.fail('offer_not_available'); end if;

  begin
    -- The first rider to get here wins: the row lock makes everyone else see status <> 'searching'.
    update public.trips set rider_id = me, status = 'rider_on_the_way'
     where id = p_trip_id and status = 'searching'
     returning * into t;
  exception when unique_violation then
    perform private.fail('rider_busy');
  end;

  if t.id is null then
    update public.trip_offers set response = 'lost' where trip_id = p_trip_id and rider_id = me;
    return jsonb_build_object('ok', false, 'error', 'trip_taken');
  end if;
  update public.trip_offers set response = 'lost', responded_at = now()
   where trip_id = p_trip_id and response = 'pending';
  return jsonb_build_object('ok', true, 'trip', to_jsonb(t));
end $$;

create function public.decline_offer(p_trip_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_rider(false);
begin
  update public.trip_offers set response = 'declined', responded_at = now()
   where trip_id = p_trip_id and rider_id = me and response = 'pending';
  if found then perform private.advance_dispatch(p_trip_id); end if;
end $$;

-- The assigned rider's own trip, locked, in the expected state.
create function private.my_ride(p_trip_id uuid, expected public.trip_status) returns public.trips
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_rider(false); t public.trips;
begin
  select * into t from public.trips where id = p_trip_id and rider_id = me for update;
  if t.id is null then perform private.fail('not_your_trip'); end if;
  if t.status <> expected then perform private.fail('bad_state'); end if;
  return t;
end $$;

create function public.mark_arrived(p_trip_id uuid) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare t public.trips := private.my_ride(p_trip_id, 'rider_on_the_way');
begin
  update public.trips set status = 'rider_arrived' where id = t.id returning * into t;
  return to_jsonb(t);
end $$;

create function public.start_trip(p_trip_id uuid, p_code text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare t public.trips := private.my_ride(p_trip_id, 'rider_arrived'); c public.trip_codes;
begin
  select * into c from public.trip_codes where trip_id = t.id for update;
  if c.failed_attempts >= 5 then
    return jsonb_build_object('ok', false, 'error', 'too_many_attempts');
  end if;
  if c.code is distinct from p_code then
    update public.trip_codes set failed_attempts = failed_attempts + 1 where trip_id = t.id;
    return jsonb_build_object('ok', false, 'error', 'wrong_code', 'attempts_left', 4 - c.failed_attempts);
  end if;
  update public.trips set status = 'on_trip' where id = t.id returning * into t;
  return jsonb_build_object('ok', true, 'trip', to_jsonb(t));
end $$;

create function public.complete_trip(p_trip_id uuid) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare t public.trips := private.my_ride(p_trip_id, 'on_trip');
begin
  update public.trips set status = 'completed' where id = t.id returning * into t;
  return to_jsonb(t);
end $$;

create function public.confirm_cash(p_trip_id uuid) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare t public.trips := private.my_ride(p_trip_id, 'completed');
begin
  if t.paid_at is not null then return to_jsonb(t); end if;
  if t.payment_method <> 'cash' then perform private.fail('not_cash'); end if;
  insert into public.payments (trip_id, method, amount_kes, status, paid_at)
  values (t.id, 'cash', t.fare_kes, 'paid', now());
  update public.trips set paid_at = now() where id = t.id returning * into t;
  return to_jsonb(t);
end $$;

------------------------------------------------------------------------------------------
-- Either side of a trip
------------------------------------------------------------------------------------------

create function public.cancel_trip(p_trip_id uuid, p_reason text default null) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_user(); t public.trips; party public.cancel_party;
begin
  select * into t from public.trips where id = p_trip_id for update;
  if t.id is null or not private.is_party(me, t) then perform private.fail('not_your_trip'); end if;
  if t.status not in ('searching', 'rider_on_the_way', 'rider_arrived') then
    perform private.fail('bad_state');
  end if;
  party := case when me = t.customer_id then 'customer' else 'rider' end;
  update public.trips
     set status = 'cancelled', cancelled_by = party, cancel_reason = left(p_reason, 200)
   where id = t.id returning * into t;
  update public.trip_offers set response = 'lost', responded_at = now()
   where trip_id = t.id and response = 'pending';
  return to_jsonb(t);
end $$;

create function public.rate_trip(p_trip_id uuid, p_stars integer, p_tags text[] default '{}',
                                 p_comment text default null) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_user(); t public.trips; other uuid;
begin
  select * into t from public.trips where id = p_trip_id;
  if t.id is null or not private.is_party(me, t) then perform private.fail('not_your_trip'); end if;
  if t.status <> 'completed' then perform private.fail('bad_state'); end if;
  other := case when me = t.customer_id then t.rider_id else t.customer_id end;
  begin
    insert into public.ratings (trip_id, rater_id, ratee_id, stars, tags, comment)
    values (t.id, me, other, p_stars, coalesce(p_tags, '{}'), p_comment);
  exception when unique_violation then
    perform private.fail('already_rated');
  end;
end $$;

-- What each side may see of the other. Never the phone number.
create function public.trip_party(p_trip_id uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare me uuid := private.require_user(); t public.trips; result jsonb;
begin
  select * into t from public.trips where id = p_trip_id;
  if t.id is null or not private.is_party(me, t) then perform private.fail('not_your_trip'); end if;
  if me = t.customer_id then
    select jsonb_build_object(
             'id', r.id, 'name', split_part(p.full_name, ' ', 1), 'photo_path', p.photo_path,
             'bike', trim(concat_ws(' ', r.bike_colour, r.bike_make)), 'plate', r.plate,
             'rating', r.rating_avg)
      into result
      from public.riders r join public.profiles p on p.id = r.id
     where r.id = t.rider_id;
  else
    select jsonb_build_object('id', p.id, 'name', split_part(p.full_name, ' ', 1), 'photo_path', p.photo_path)
      into result
      from public.profiles p where p.id = t.customer_id;
  end if;
  return result;
end $$;

-- The trip's start code, for its customer only.
create function public.trip_code(p_trip_id uuid) returns text
language plpgsql stable security definer set search_path = '' as $$
declare me uuid := private.require_user(); c text;
begin
  select k.code into c from public.trip_codes k join public.trips t on t.id = k.trip_id
   where k.trip_id = p_trip_id and t.customer_id = me;
  if c is null then perform private.fail('not_your_trip'); end if;
  return c;
end $$;

create function public.press_sos(p_trip_id uuid, p_lat double precision default null,
                                 p_lng double precision default null) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_user(); new_id uuid;
begin
  if p_trip_id is not null and not exists (
    select 1 from public.trips where id = p_trip_id and me in (customer_id, rider_id)) then
    perform private.fail('not_your_trip');
  end if;
  insert into public.sos_events (trip_id, user_id, location)
  values (p_trip_id, me, case when p_lat is not null then private.point(p_lat, p_lng) end)
  returning sos_events.id into new_id;
  return new_id;
end $$;

------------------------------------------------------------------------------------------
-- Own account
------------------------------------------------------------------------------------------

create function public.update_my_profile(p_full_name text default null, p_language text default null,
                                         p_photo_path text default null) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_user(); p public.profiles;
begin
  if p_photo_path is not null and p_photo_path not like me::text || '/%' then
    perform private.fail('bad_path');
  end if;
  update public.profiles
     set full_name = coalesce(nullif(trim(p_full_name), ''), full_name),
         language = coalesce(p_language, language),
         photo_path = coalesce(p_photo_path, photo_path)
   where id = me returning * into p;
  return to_jsonb(p);
end $$;

create function public.register_device(p_token text, p_platform text, p_app_version text default null)
returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_user();
begin
  insert into public.user_devices (user_id, fcm_token, platform, app_version, last_seen_at)
  values (me, p_token, p_platform, p_app_version, now())
  on conflict (fcm_token) do update
    set user_id = me, platform = excluded.platform, app_version = excluded.app_version, last_seen_at = now();
end $$;

create function public.record_consent(p_kind public.consent_kind, p_version text, p_granted boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_user();
begin
  insert into public.consents (user_id, kind, version, granted) values (me, p_kind, p_version, p_granted);
end $$;

create function public.become_rider(p_plate text, p_bike_make text, p_bike_colour text, p_licence_no text,
                                    p_licence_expires_on date, p_insurance_expires_on date) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_user();
begin
  insert into public.riders (id, plate, bike_make, bike_colour, licence_no, licence_expires_on, insurance_expires_on)
  values (me, upper(trim(p_plate)), p_bike_make, p_bike_colour, p_licence_no, p_licence_expires_on, p_insurance_expires_on)
  on conflict (id) do update
    set plate = excluded.plate, bike_make = excluded.bike_make, bike_colour = excluded.bike_colour,
        licence_no = excluded.licence_no, licence_expires_on = excluded.licence_expires_on,
        insurance_expires_on = excluded.insurance_expires_on, status = 'pending', status_reason = null
    where public.riders.status in ('pending', 'rejected');
  update public.profiles set role = 'rider' where id = me and role = 'customer';
end $$;

create function public.add_rider_document(p_kind public.document_kind, p_storage_path text,
                                          p_expires_on date default null) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_rider(false); new_id uuid;
begin
  if p_storage_path not like me::text || '/%' then perform private.fail('bad_path'); end if;
  insert into public.rider_documents (rider_id, kind, storage_path, expires_on)
  values (me, p_kind, p_storage_path, p_expires_on) returning rider_documents.id into new_id;
  return new_id;
end $$;

------------------------------------------------------------------------------------------
-- M-Pesa (called by the mpesa Edge Functions with the service role)
------------------------------------------------------------------------------------------

create function public.begin_mpesa_payment(p_trip_id uuid, p_payer_phone text,
                                           p_checkout_request_id text, p_merchant_request_id text)
returns uuid language plpgsql security definer set search_path = '' as $$
declare t public.trips; new_id uuid;
begin
  select * into t from public.trips where id = p_trip_id;
  if t.id is null or t.status <> 'completed' or t.paid_at is not null then perform private.fail('bad_state'); end if;
  insert into public.payments (trip_id, method, amount_kes, payer_phone,
                               mpesa_checkout_request_id, mpesa_merchant_request_id)
  values (t.id, 'mpesa', t.fare_kes, p_payer_phone, p_checkout_request_id, p_merchant_request_id)
  returning payments.id into new_id;
  return new_id;
end $$;

-- Safe to call twice with the same callback: only a pending payment changes.
create function public.record_mpesa_result(p_checkout_request_id text, p_result_code integer,
                                           p_result_desc text, p_receipt text, p_body jsonb)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare pay public.payments;
begin
  insert into private.mpesa_callbacks (checkout_request_id, body) values (p_checkout_request_id, p_body);
  update public.payments
     set status = case p_result_code
                    when 0 then 'paid'
                    when 1032 then 'cancelled'   -- customer cancelled the prompt
                    when 1037 then 'timed_out'   -- phone did not answer in time
                    else 'failed' end::public.payment_status,
         result_code = p_result_code, result_desc = p_result_desc,
         mpesa_receipt = case when p_result_code = 0 then p_receipt end,
         paid_at = case when p_result_code = 0 then now() end
   where mpesa_checkout_request_id = p_checkout_request_id and status = 'pending'
   returning * into pay;
  if pay.status = 'paid' then
    update public.trips set paid_at = pay.paid_at, payment_method = 'mpesa' where id = pay.trip_id;
  end if;
  return coalesce(to_jsonb(pay), '{}'::jsonb);
end $$;

------------------------------------------------------------------------------------------
-- Admin panel
------------------------------------------------------------------------------------------

create function public.admin_set_rider_status(p_rider_id uuid, p_status public.rider_status,
                                              p_reason text default null) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_admin();
begin
  update public.riders
     set status = p_status, status_reason = p_reason,
         approved_by = case when p_status = 'approved' then me else approved_by end,
         approved_at = case when p_status = 'approved' then now() else approved_at end
   where id = p_rider_id;
  if not found then perform private.fail('not_found'); end if;
  if p_status <> 'approved' then
    update public.rider_presence set online = false where rider_id = p_rider_id;
  end if;
  perform private.audit('rider_status', 'riders', p_rider_id::text,
                        jsonb_build_object('status', p_status, 'reason', p_reason));
end $$;

create function public.admin_review_document(p_document_id uuid, p_status public.review_status) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_admin();
begin
  update public.rider_documents set review_status = p_status, reviewed_by = me, reviewed_at = now()
   where id = p_document_id;
  if not found then perform private.fail('not_found'); end if;
  perform private.audit('document_review', 'rider_documents', p_document_id::text,
                        jsonb_build_object('status', p_status));
end $$;

create function public.admin_review_place(p_place_id uuid, p_status public.place_review) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_admin();
begin
  update public.places set review_status = p_status, reviewed_by = me, reviewed_at = now()
   where id = p_place_id;
  if not found then perform private.fail('not_found'); end if;
  perform private.audit('place_review', 'places', p_place_id::text, jsonb_build_object('status', p_status));
end $$;

create function public.admin_set_fare_rule(p_service_area_id uuid, p_base_kes integer, p_per_km_kes integer,
                                           p_per_min_kes integer, p_minimum_kes integer,
                                           p_max_distance_km integer default 40) returns uuid
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_admin(); new_id uuid;
begin
  update public.fare_rules set active_to = now()
   where service_area_id = p_service_area_id and active_to is null;
  insert into public.fare_rules (service_area_id, base_kes, per_km_kes, per_min_kes, minimum_kes, max_distance_km)
  values (p_service_area_id, p_base_kes, p_per_km_kes, p_per_min_kes, p_minimum_kes, p_max_distance_km)
  returning fare_rules.id into new_id;
  perform private.audit('fare_rule', 'fare_rules', new_id::text, jsonb_build_object(
    'base_kes', p_base_kes, 'per_km_kes', p_per_km_kes, 'per_min_kes', p_per_min_kes,
    'minimum_kes', p_minimum_kes, 'max_distance_km', p_max_distance_km));
  return new_id;
end $$;

create function public.admin_handle_sos(p_sos_id uuid, p_notes text default null) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_admin();
begin
  update public.sos_events set handled_by = me, handled_at = now(), notes = p_notes where id = p_sos_id;
  if not found then perform private.fail('not_found'); end if;
  perform private.audit('sos_handled', 'sos_events', p_sos_id::text, null);
end $$;

create function public.admin_set_role(p_user_id uuid, p_role public.user_role) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_admin();
begin
  update public.profiles set role = p_role where id = p_user_id;
  if not found then perform private.fail('not_found'); end if;
  perform private.audit('role', 'profiles', p_user_id::text, jsonb_build_object('role', p_role));
end $$;
