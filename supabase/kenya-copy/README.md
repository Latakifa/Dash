# Kenya copy

A read-only Postgres + PostGIS copy of the Dash database on a server in a Nairobi data centre.
Logical replication streams every change from Supabase, usually within seconds, so at least
one serving copy of all personal data stays in Kenya. No app connects to it.

Tested locally: the 11 migrations plus `00_supabase_stubs.sql` build the copy, the subscription
copies existing rows, new changes arrive, and no triggers fire on the copy.

## Server requirements

- Postgres 17 with PostGIS 3 (the same major version as Supabase).
- IPv6, or Supabase's paid IPv4 add-on: replication must use Supabase's **direct**
  connection, not the pooler.
- A written statement from the host that the data stays in Nairobi.

## One-time set-up

1. **Build the schema on the copy** (plain `psql` against the Nairobi server):

   ```sh
   psql "$COPY_URL" -f supabase/kenya-copy/00_supabase_stubs.sql
   for f in supabase/migrations/*.sql; do psql "$COPY_URL" -v ON_ERROR_STOP=1 -f "$f"; done
   psql "$COPY_URL" -f supabase/kenya-copy/01_prepare_copy.sql
   ```

   `01_prepare_copy.sql` empties the rows the migrations insert (dispatch settings, buckets),
   so the first copy from Supabase doesn't collide with them.

2. **On Supabase** (SQL editor, as `postgres`), create the slot. The publication
   `kenya_copy` already exists from migration 11.

   ```sql
   select pg_create_logical_replication_slot('kenya_copy', 'pgoutput');
   ```

   Only do this once the copy is ready: a slot nobody reads keeps WAL on Supabase forever.

3. **On the copy**, subscribe with Supabase's direct connection string (password from the
   Supabase dashboard; never commit it):

   ```sql
   create subscription kenya_copy
     connection 'host=db.<project-ref>.supabase.co port=5432 user=postgres password=... dbname=postgres sslmode=require'
     publication kenya_copy
     with (copy_data = true, create_slot = false, slot_name = 'kenya_copy');
   ```

4. **Check** on Supabase: `select * from pg_stat_replication;` and on the copy:
   `select * from pg_stat_subscription;`

## Rules

- **Schema changes do not replicate.** Run each new migration on the copy first, then on
  Supabase. A migration that adds a table must also add it to the publication
  (`alter publication kenya_copy add table ...`), and the copy then runs
  `alter subscription kenya_copy refresh publication;`.
- **Cap the slot** so a dead copy can never fill Supabase's disk, and alert when the copy
  lags more than 5 minutes (`pg_replication_slots`, `pg_stat_replication`).
- **Files:** a nightly job copies the `avatars` and `rider-docs` buckets to MinIO on the
  same server through Supabase Storage's S3-compatible endpoint.
- **Backups:** a nightly `pg_dump` of the copy goes to a second Kenyan location.

Open question for Supabase support: their manual replication guide recommends XL compute
and the IPv4 add-on. Confirm whether a smaller instance is enough at Dash's write volume.
