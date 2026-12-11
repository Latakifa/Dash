#!/usr/bin/env bash
# Builds a throw-away database on a local Postgres 16/17 + PostGIS and runs the flow tests.
# Usage: PGHOST=/tmp PGPORT=5432 PGUSER=postgres supabase/tests/run.sh
set -euo pipefail
cd "$(dirname "$0")/.."
P="psql -v ON_ERROR_STOP=1 -q"
psql -q -c "drop database if exists dash_test" -c "create database dash_test"
$P -d dash_test -c "alter database dash_test set search_path = public, extensions"
$P -d dash_test -f kenya-copy/00_supabase_stubs.sql
# Supabase's default grants on new public objects, so the migrations' revokes are tested.
$P -d dash_test -c "alter default privileges in schema public grant all on tables to anon, authenticated, service_role;
  alter default privileges in schema public grant all on functions to anon, authenticated, service_role;
  alter default privileges in schema public grant all on sequences to anon, authenticated, service_role;
  grant usage on schema public to anon, authenticated, service_role;"
for f in migrations/*.sql; do $P -d dash_test -f "$f"; done
$P -d dash_test -f seed.sql
# The tests print expected errors (refused actions); read the output against the \echo headings.
psql -q -d dash_test -f tests/flow_test.sql
psql -q -d dash_test -f tests/flow_test_2.sql
psql -q -d dash_test -f tests/customer_reads_test.sql
