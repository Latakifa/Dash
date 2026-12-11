-- Dash database, part 12: let people remove their profile photo.
-- update_my_profile treats a null as "leave as it is", so clearing needs its own call.

create function public.clear_my_photo() returns jsonb
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.require_user(); p public.profiles;
begin
  update public.profiles set photo_path = null where id = me returning * into p;
  return to_jsonb(p);
end $$;

revoke execute on function public.clear_my_photo() from public, anon;
grant execute on function public.clear_my_photo() to authenticated;
