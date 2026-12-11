-- Part 2 of the flow test (realtime, M-Pesa, storage, retention); run after part 1.
\set c '11111111-1111-1111-1111-111111111111'
\set r1 '22222222-2222-2222-2222-222222222222'
\set r2 '33333333-3333-3333-3333-333333333333'
select id as trip from trips where status='completed' \gset
\echo == realtime channel policy
select set_config('realtime.topic', 'trip:' || :'trip', false) \g /dev/null
select set_config('request.jwt.claim.sub', :'c', false) \g /dev/null
set role authenticated;
select count(*) as customer_receives from realtime.messages where topic = 'trip:' || :'trip';
insert into realtime.messages (topic, extension, event, payload) values ('trip:' || :'trip', 'broadcast', 'pos', '{}');
reset role;
select set_config('request.jwt.claim.sub', :'r2', false) \g /dev/null
set role authenticated;
select count(*) as other_rider_receives from realtime.messages where topic = 'trip:' || :'trip';
reset role;
select set_config('realtime.topic', 'rider:' || :'r2', false) \g /dev/null
set role authenticated;
select count(*) as r2_own_offer_channel from realtime.messages where topic = 'rider:' || :'r2';
reset role;
\echo == rider may send position only on a live trip
select set_config('request.jwt.claim.sub', :'c', false) \g /dev/null
set role service_role;
select (create_trip(:'c', -0.7196, 37.1526, 'A', null, null, -0.75, 37.16, 'B', null, null, 3000, 400, null, 'mpesa')) -> 'trip' ->> 'id' as t3 \gset
reset role;
select set_config('request.jwt.claim.sub', :'r1', false) \g /dev/null
set role authenticated; select set_online(true); select update_location(-0.72, 37.153); reset role;
select private.expire_offers();
select set_config('request.jwt.claim.sub', :'r1', false) \g /dev/null
set role authenticated;
select accept_offer(:'t3') ->> 'ok' as accepted;
select set_config('realtime.topic', 'trip:' || :'t3', false) \g /dev/null
insert into realtime.messages (topic, extension, event, payload) values ('trip:' || :'t3', 'broadcast', 'rider_location', '{"lat":-0.72}');
select 'rider position sent' as ok;
select mark_arrived(:'t3') ->> 'status';
reset role;
select code from trip_codes where trip_id = :'t3' \gset
select set_config('request.jwt.claim.sub', :'r1', false) \g /dev/null
set role authenticated;
select start_trip(:'t3', :'code') ->> 'ok'; select complete_trip(:'t3') ->> 'status';
select confirm_cash(:'t3');  -- not_cash
reset role;
\echo == mpesa: begin, callback twice, failed callback ignored
set role service_role;
select begin_mpesa_payment(:'t3', '+254711000001', 'ws_CO_1', 'm1') is not null as begun;
select record_mpesa_result('ws_CO_1', 0, 'Success', 'SXK123ABC', '{"x":1}') ->> 'status' as first;
select record_mpesa_result('ws_CO_1', 0, 'Success', 'SXK123ABC', '{"x":1}') ->> 'status' as repeat_changes_nothing;
reset role;
select status, mpesa_receipt from payments where trip_id = :'t3';
select paid_at is not null as trip_paid from trips where id = :'t3';
select count(*) as callbacks_logged from private.mpesa_callbacks;
\echo == storage policies
select set_config('request.jwt.claim.sub', :'c', false) \g /dev/null
set role authenticated;
insert into storage.objects (bucket_id, name, owner) values ('avatars', :'c' || '/me.jpg', :'c');
insert into storage.objects (bucket_id, name, owner) values ('avatars', :'r1' || '/me.jpg', :'c');
insert into storage.objects (bucket_id, name, owner) values ('rider-docs', :'c' || '/id.jpg', :'c');
reset role;
select set_config('request.jwt.claim.sub', :'r1', false) \g /dev/null
set role authenticated;
select count(*) as r1_sees_customer_photo from storage.objects where bucket_id='avatars';
select count(*) as r1_sees_customer_docs from storage.objects where bucket_id='rider-docs';
reset role;
\echo == retention runs
select private.run_retention();
select jobname, schedule from cron.job;
