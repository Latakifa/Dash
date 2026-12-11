-- Dash database, part 1: extensions, schemas, types and shared helpers.
-- Design: "Dash database design" doc. Apply in file order.

create extension if not exists postgis with schema extensions;
create extension if not exists pg_trgm with schema extensions;

-- Internal tables and functions that apps must never reach through the API.
create schema if not exists private;
revoke all on schema private from public;

create type public.user_role as enum ('customer', 'rider', 'admin');
create type public.rider_status as enum ('pending', 'approved', 'suspended', 'rejected');
create type public.document_kind as enum ('national_id', 'driving_licence', 'insurance', 'logbook');
create type public.review_status as enum ('pending', 'accepted', 'rejected');
create type public.consent_kind as enum ('terms', 'privacy', 'location', 'marketing');
-- Same states, same order as TripStatus in core/model.
create type public.trip_status as enum (
  'searching', 'rider_on_the_way', 'rider_arrived', 'on_trip', 'completed', 'no_rider_found', 'cancelled'
);
create type public.payment_method as enum ('cash', 'mpesa');
create type public.cancel_party as enum ('customer', 'rider', 'system');
create type public.offer_response as enum ('pending', 'accepted', 'declined', 'expired', 'lost');
create type public.payment_status as enum ('pending', 'paid', 'failed', 'cancelled', 'timed_out');
create type public.place_source as enum ('osm', 'overture', 'admin');
create type public.place_review as enum ('verified', 'pending_review', 'rejected');

create function private.set_updated_at() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.updated_at := now();
  return new;
end $$;

-- Role from the sign-in token (added by public.custom_access_token_hook).
create function private.is_admin() returns boolean
language sql stable set search_path = '' as $$
  select coalesce((select auth.jwt() ->> 'user_role'), '') = 'admin'
$$;

-- Raise a short error code the apps can map to a message, e.g. 'trip_taken'.
create function private.fail(code text) returns void
language plpgsql set search_path = '' as $$
begin
  raise exception using errcode = 'P0001', message = code;
end $$;
