-- Part 1 of the flow test; run through tests/run.sh. Lines marked "denied", "expect" or an error code are meant to fail.
\set c '11111111-1111-1111-1111-111111111111'
\set r1 '22222222-2222-2222-2222-222222222222'
\set r2 '33333333-3333-3333-3333-333333333333'
\set a '44444444-4444-4444-4444-444444444444'
\set x '55555555-5555-5555-5555-555555555555'
insert into auth.users (id, phone) values (:'c','254711000001'),(:'r1','254711000002'),(:'r2','254711000003'),(:'a','254711000004'),(:'x','254711000005');
update profiles set role='admin' where id=:'a';
\echo == profiles
select id, role, phone from profiles order by phone;

-- as() helper via psql
\echo == R1, R2 apply as riders
select set_config('request.jwt.claim.sub', :'r1', false), set_config('request.jwt.claims', '{"user_role":"customer"}', false); set role authenticated;
select become_rider('kmea 123b','Boxer','Red','DL1','2028-01-01','2027-06-01');
select set_online(true);  -- expect rider_not_approved
reset role;
select set_config('request.jwt.claim.sub', :'r2', false); set role authenticated;
select become_rider('KMEB 456C','TVS','Blue','DL2','2028-01-01','2027-06-01');
reset role;
\echo == admin approves
select set_config('request.jwt.claim.sub', :'a', false), set_config('request.jwt.claims', '{"user_role":"admin"}', false); set role authenticated;
select admin_set_rider_status(:'r1','approved'); select admin_set_rider_status(:'r2','approved');
select count(*) as audit_rows from audit_log;
reset role;
\echo == riders online near Muranga Town
select set_config('request.jwt.claim.sub', :'r1', false), set_config('request.jwt.claims', '{"user_role":"rider"}', false); set role authenticated;
select set_online(true); select update_location(-0.7200, 37.1530, 90, 0, 5);
reset role;
select set_config('request.jwt.claim.sub', :'r2', false); set role authenticated;
select set_online(true); select update_location(-0.7250, 37.1500);
reset role;
\echo == customer quote (5 km, 10 min -> expect 200)
select set_config('request.jwt.claim.sub', :'c', false), set_config('request.jwt.claims', '{"user_role":"customer"}', false); set role authenticated;
select quote_fare(-0.7196, 37.1526, 5000, 600);
select quote_fare(-0.0917, 34.7680, 5000, 600);  -- Kisumu: outside
select quote_fare(-0.7196, 37.1526, 45000, 3600); -- too far
reset role;
\echo == create trip (service role)
set role service_role;
select (create_trip(:'c', -0.7196, 37.1526, 'Murang''a Stage', null, null, -0.75, 37.16, 'Kenol', null, null, 5000, 600, null, 'cash')) ->> 'riders_asked' as asked;
reset role;
select id as trip from trips \gset
\echo == realtime: offers sent
select topic, event from realtime.messages order by id;
\echo == RLS checks
select set_config('request.jwt.claim.sub', :'c', false), set_config('request.jwt.claims', '{"user_role":"customer"}', false); set role authenticated;
select count(*) as customer_sees_trips from trips;
select count(*) as customer_sees_codes from trip_codes;
select length(trip_code(:'trip')) as code_len;
select count(*) as customer_sees_offers from trip_offers;
reset role;
select set_config('request.jwt.claim.sub', :'x', false); set role authenticated;
select count(*) as stranger_sees_trips from trips;
select trip_party(:'trip');
reset role;
set role anon;
select count(*) from trips;
reset role;
\echo == direct write blocked
select set_config('request.jwt.claim.sub', :'c', false); set role authenticated;
update trips set fare_kes = 1 where id = :'trip';
insert into ratings values (:'trip', :'c', :'r1', 5, '{}', null, now());
reset role;
\echo == R1 sees offer and accepts; R2 then fails
select set_config('request.jwt.claim.sub', :'r1', false), set_config('request.jwt.claims', '{"user_role":"rider"}', false); set role authenticated;
select count(*) as r1_sees_trip from trips;
select trip_code(:'trip');
select (accept_offer(:'trip'))->>'ok' as r1_ok;
reset role;
select set_config('request.jwt.claim.sub', :'r2', false); set role authenticated;
select accept_offer(:'trip');
select count(*) as r2_sees_trip_now from trips;
reset role;
\echo == ride
select set_config('request.jwt.claim.sub', :'r1', false); set role authenticated;
select (mark_arrived(:'trip'))->>'status';
select start_trip(:'trip', '0000') ->> 'error' as wrong;
reset role;
select code from trip_codes \gset
select set_config('request.jwt.claim.sub', :'r1', false); set role authenticated;
select start_trip(:'trip', :'code') ->> 'ok' as started;
select update_location(-0.73, 37.155);
select (complete_trip(:'trip'))->>'status';
select (confirm_cash(:'trip'))->>'paid_at' is not null as paid;
select rate_trip(:'trip', 5, '{friendly}', 'Good customer');
reset role;
select set_config('request.jwt.claim.sub', :'c', false); set role authenticated;
select trip_party(:'trip');
select rate_trip(:'trip', 4);
select rate_trip(:'trip', 4);  -- already_rated
select cancel_trip(:'trip');   -- bad_state
select count(*) as events_visible from trip_events;
select count(*) as route_points from trip_route_points;
reset role;
select rating_avg, rating_count from riders where id=:'r1';
select from_status, to_status from trip_events order by id;
\echo == realtime channel policy
select set_config('realtime.topic', 'trip:' || :'trip', false);
select set_config('request.jwt.claim.sub', :'c', false); set role authenticated;
select count(*) as customer_gets_trip_msgs from realtime.messages;
insert into realtime.messages (topic, extension, event, payload) values ('trip:' || :'trip', 'broadcast', 'pos', '{}'); -- denied
reset role;
select set_config('request.jwt.claim.sub', :'r2', false); set role authenticated;
select count(*) as r2_gets_trip_msgs from realtime.messages;
reset role;
\echo == no riders: dispatch gives up after rounds
select set_config('request.jwt.claim.sub', :'r1', false); set role authenticated; select set_online(false); reset role;
select set_config('request.jwt.claim.sub', :'r2', false); set role authenticated; select set_online(false); reset role;
set role service_role;
select (create_trip(:'c', -0.7196, 37.1526, 'A', null, null, -0.75, 37.16, 'B', null, null, 3000, 400, null, 'mpesa')) -> 'trip' ->> 'id' as trip2 \gset
reset role;
select private.expire_offers(); select private.expire_offers(); select private.expire_offers(); select private.expire_offers();
select status, offer_round from trips where id = :'trip2';
\echo == mpesa idempotent (on a third, completed-by-hand trip)
set role service_role;
select begin_mpesa_payment(:'trip2', '+254711000001', 'ws_CO_1', 'm1');  -- bad_state (no_rider_found)
reset role;
