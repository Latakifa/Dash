-- Dash database, part 7: who can read what.
--
-- Apps (anon, authenticated) get SELECT only, filtered by the policies below.
-- Every change goes through a function in part 6. Supabase grants new public tables and
-- functions to anon and authenticated by default, so this file takes those grants back.

do $$
declare t record;
begin
  for t in select tablename from pg_tables where schemaname = 'public' loop
    execute format('alter table public.%I enable row level security', t.tablename);
    execute format('revoke all on public.%I from anon, authenticated', t.tablename);
    execute format('grant select on public.%I to authenticated', t.tablename);
  end loop;
end $$;

revoke all on all tables in schema private from public, anon, authenticated;
revoke all on all functions in schema private from public, anon, authenticated;
revoke all on all sequences in schema public from anon, authenticated;

-- Function access: nothing for anon; the app's functions for signed-in users; the rest for
-- the service role (Edge Functions) or for supabase_auth_admin (the token hook).
revoke execute on all functions in schema public from public, anon, authenticated;

grant execute on function
  public.quote_fare(double precision, double precision, integer, integer),
  public.set_online(boolean),
  public.update_location(double precision, double precision, integer, real, real),
  public.accept_offer(uuid),
  public.decline_offer(uuid),
  public.mark_arrived(uuid),
  public.start_trip(uuid, text),
  public.complete_trip(uuid),
  public.confirm_cash(uuid),
  public.cancel_trip(uuid, text),
  public.rate_trip(uuid, integer, text[], text),
  public.trip_party(uuid),
  public.trip_code(uuid),
  public.press_sos(uuid, double precision, double precision),
  public.update_my_profile(text, text, text),
  public.register_device(text, text, text),
  public.record_consent(public.consent_kind, text, boolean),
  public.become_rider(text, text, text, text, date, date),
  public.add_rider_document(public.document_kind, text, date),
  public.admin_set_rider_status(uuid, public.rider_status, text),
  public.admin_review_document(uuid, public.review_status),
  public.admin_review_place(uuid, public.place_review),
  public.admin_set_fare_rule(uuid, integer, integer, integer, integer, integer),
  public.admin_handle_sos(uuid, text),
  public.admin_set_role(uuid, public.user_role)
to authenticated;

grant execute on function
  public.create_trip(uuid, double precision, double precision, text, text, uuid,
                     double precision, double precision, text, text, uuid,
                     integer, integer, text, public.payment_method),
  public.begin_mpesa_payment(uuid, text, text, text),
  public.record_mpesa_result(text, integer, text, text, jsonb),
  public.quote_fare(double precision, double precision, integer, integer)
to service_role;

grant execute on function public.custom_access_token_hook(jsonb) to supabase_auth_admin;

------------------------------------------------------------------------------------------
-- Policies (SELECT only; admins see everything)
------------------------------------------------------------------------------------------

create policy "own profile" on public.profiles for select to authenticated
  using (id = (select auth.uid()) or (select private.is_admin()));

create policy "own rider record" on public.riders for select to authenticated
  using (id = (select auth.uid()) or (select private.is_admin()));

create policy "own documents" on public.rider_documents for select to authenticated
  using (rider_id = (select auth.uid()) or (select private.is_admin()));

create policy "own presence" on public.rider_presence for select to authenticated
  using (rider_id = (select auth.uid()) or (select private.is_admin()));

create policy "own devices" on public.user_devices for select to authenticated
  using (user_id = (select auth.uid()) or (select private.is_admin()));

create policy "own consents" on public.consents for select to authenticated
  using (user_id = (select auth.uid()) or (select private.is_admin()));

create policy "active areas" on public.service_areas for select to authenticated
  using (active or (select private.is_admin()));

create policy "fare rules" on public.fare_rules for select to authenticated using (true);

create policy "verified places" on public.places for select to authenticated
  using (review_status = 'verified' or (select private.is_admin()));

-- Trips: the customer, the assigned rider, a rider holding an open offer, or an admin.
create function private.can_see_trip(p_trip_id uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select private.is_admin() or exists (
    select 1 from public.trips t
     where t.id = p_trip_id
       and (t.customer_id = auth.uid() or t.rider_id = auth.uid()
            or exists (select 1 from public.trip_offers o
                        where o.trip_id = t.id and o.rider_id = auth.uid() and o.response = 'pending')))
$$;

create policy "trip parties" on public.trips for select to authenticated
  using (customer_id = (select auth.uid()) or rider_id = (select auth.uid())
         or (select private.is_admin())
         or exists (select 1 from public.trip_offers o
                     where o.trip_id = trips.id and o.rider_id = (select auth.uid()) and o.response = 'pending'));

create policy "own offers" on public.trip_offers for select to authenticated
  using (rider_id = (select auth.uid()) or (select private.is_admin()));

create policy "trip events" on public.trip_events for select to authenticated
  using (private.can_see_trip(trip_id));

create policy "trip route" on public.trip_route_points for select to authenticated
  using (private.can_see_trip(trip_id));

create policy "trip payments" on public.payments for select to authenticated
  using (private.can_see_trip(trip_id));

-- Read the code through public.trip_code(); the table itself is admin-only.
create policy "admin trip codes" on public.trip_codes for select to authenticated
  using ((select private.is_admin()));

create policy "ratings given" on public.ratings for select to authenticated
  using (rater_id = (select auth.uid()) or (select private.is_admin()));

create policy "own sos" on public.sos_events for select to authenticated
  using (user_id = (select auth.uid()) or (select private.is_admin()));

create policy "admin audit" on public.audit_log for select to authenticated
  using ((select private.is_admin()));

grant execute on function private.can_see_trip(uuid), private.is_admin() to authenticated;
grant usage on schema private to authenticated;
