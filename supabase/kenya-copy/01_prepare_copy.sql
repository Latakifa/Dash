-- Run on the Nairobi copy after the migrations and before creating the subscription.
-- The migrations insert a few rows of their own; the first copy brings Supabase's rows instead.
truncate private.dispatch_settings;
truncate storage.buckets cascade;
