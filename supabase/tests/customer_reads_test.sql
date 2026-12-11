-- Part 3: what the customer app reads (migration 13). Runs after parts 1 and 2 in the same database.
\set c2 '66666666-6666-6666-6666-666666666666'
\set r3 '77777777-7777-7777-7777-777777777777'
\set x '55555555-5555-5555-5555-555555555555'
insert into auth.users (id, phone) values (:'c2','254711000006'), (:'r3','254711000007');
insert into riders (id, status, plate, bike_make, bike_colour) values (:'r3', 'approved', 'KMEC 789D', 'Haojue', 'Black');
update profiles set full_name = 'Wanjiru Kamau' where id = :'c2';
update profiles set full_name = 'Otieno Bot', role = 'rider' where id = :'r3';

\echo == nothing yet (expect null, [])
select set_config('request.jwt.claim.sub', :'c2', false), set_config('request.jwt.claims', '{"user_role":"customer"}', false); set role authenticated;
select my_current_trip() is null as no_current, my_trips() as history;
reset role;

\echo == book; current trip has coordinates and the code
set role service_role;
select (create_trip(:'c2', -0.7196, 37.1526, 'Murang''a Stage', null, null, -0.75, 37.16, 'Kenol', null, null,
                    5000, 600, '_p~iF~ps|U_ulLnnqC', 'cash')) -> 'trip' ->> 'id' as t2 \gset
reset role;
select set_config('request.jwt.claim.sub', :'c2', false); set role authenticated;
select j ->> 'status' as status, round((j ->> 'pickup_lat')::numeric, 4) as plat, round((j ->> 'destination_lng')::numeric, 2) as dlng,
       length(j ->> 'code') as code_len, j ->> 'route_polyline' as poly
  from my_current_trip() j;
select (my_trip(:'t2')) ->> 'fare_kes' as fare;
reset role;

\echo == stranger may not read it (expect not_your_trip)
select set_config('request.jwt.claim.sub', :'x', false); set role authenticated;
select my_trip(:'t2');
reset role;

\echo == rider takes and finishes it; code disappears once on the trip
update trip_offers set response = 'expired' where trip_id = :'t2' and response = 'pending';
insert into rider_presence (rider_id, online, location, updated_at)
  values (:'r3', true, private.point(-0.7197, 37.1527), now())
  on conflict (rider_id) do update set online = true, location = excluded.location, updated_at = now();
update trips set offer_round = 0 where id = :'t2';
select private.offer_round(:'t2') as asked_bot;
select set_config('request.jwt.claim.sub', :'r3', false), set_config('request.jwt.claims', '{"user_role":"rider"}', false); set role authenticated;
select accept_offer(:'t2') ->> 'ok' as accepted;
select mark_arrived(:'t2') ->> 'status' as arrived;
reset role;
select code from trip_codes where trip_id = :'t2' \gset
select set_config('request.jwt.claim.sub', :'r3', false); set role authenticated;
select start_trip(:'t2', :'code') ->> 'ok' as started;
reset role;
select set_config('request.jwt.claim.sub', :'c2', false), set_config('request.jwt.claims', '{"user_role":"customer"}', false); set role authenticated;
select j ->> 'status' as status, j ->> 'code' as code_hidden from my_current_trip() j;
reset role;
select set_config('request.jwt.claim.sub', :'r3', false), set_config('request.jwt.claims', '{"user_role":"rider"}', false); set role authenticated;
select complete_trip(:'t2') ->> 'status' as done; select confirm_cash(:'t2') ->> 'paid_at' is not null as paid;
reset role;

\echo == completed and unrated: still current; after rating: gone, and in history with stars
select set_config('request.jwt.claim.sub', :'c2', false), set_config('request.jwt.claims', '{"user_role":"customer"}', false); set role authenticated;
select (my_current_trip()) ->> 'status' as current_status;
select rate_trip(:'t2', 4, '{polite}', null);
select my_current_trip() is null as no_current_after_rating;
select jsonb_array_length(my_trips()) as history_len, (my_trips()) -> 0 ->> 'my_stars' as stars;
select (trip_party(:'t2')) ->> 'name' as rider_first_name;
reset role;

\echo == anon may not call them (expect permission denied)
set role anon;
select my_trips();
reset role;
