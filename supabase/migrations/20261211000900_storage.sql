-- Dash database, part 9: file storage. Both buckets are private; files live under '<user id>/...'.

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values
  ('avatars', 'avatars', false, 1048576, array['image/jpeg', 'image/png', 'image/webp']),
  ('rider-docs', 'rider-docs', false, 10485760, array['image/jpeg', 'image/png', 'application/pdf'])
on conflict (id) do nothing;

-- The owner of a file, from the first folder of its path.
create function private.path_owner(name text) returns uuid
language plpgsql immutable set search_path = '' as $$
declare first text := (storage.foldername(name))[1];
begin
  if first ~ '^[0-9a-f-]{36}$' then return first::uuid; end if;
  return null;
end $$;

-- A photo the caller may see because its owner is the other side of a live trip.
create function private.is_trip_counterpart(owner uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.trips t
     where t.status in ('rider_on_the_way', 'rider_arrived', 'on_trip', 'completed')
       and ((t.customer_id = auth.uid() and t.rider_id = owner)
         or (t.rider_id = auth.uid() and t.customer_id = owner)))
$$;
revoke all on function private.path_owner(text), private.is_trip_counterpart(uuid) from public, anon;
grant execute on function private.path_owner(text), private.is_trip_counterpart(uuid) to authenticated;

create policy "avatars: read own, trip counterpart, admin" on storage.objects for select to authenticated
  using (bucket_id = 'avatars' and (
    private.path_owner(name) = (select auth.uid())
    or private.is_trip_counterpart(private.path_owner(name))
    or (select private.is_admin())));

create policy "avatars: upload own" on storage.objects for insert to authenticated
  with check (bucket_id = 'avatars' and private.path_owner(name) = (select auth.uid()));

create policy "avatars: replace own" on storage.objects for update to authenticated
  using (bucket_id = 'avatars' and private.path_owner(name) = (select auth.uid()));

create policy "avatars: delete own" on storage.objects for delete to authenticated
  using (bucket_id = 'avatars' and private.path_owner(name) = (select auth.uid()));

-- Riders upload their documents; only admins and the rider can read them; nobody edits them.
create policy "rider-docs: read own, admin" on storage.objects for select to authenticated
  using (bucket_id = 'rider-docs' and (
    private.path_owner(name) = (select auth.uid()) or (select private.is_admin())));

create policy "rider-docs: upload own" on storage.objects for insert to authenticated
  with check (bucket_id = 'rider-docs' and private.path_owner(name) = (select auth.uid())
              and exists (select 1 from public.riders r where r.id = (select auth.uid())));
