// dev-rider: a pretend rider, so the customer app can be tested end to end before the rider app exists.
//
// OFF unless the Edge Function secret DEV_RIDER_BOT is "on". Set it on dash-dev only, never on the
// production project. trips-request calls this after each booking, with the service-role key.
//
// For each new trip the bot ("Kamau (test rider)", +254700000099, a test account with no SIM)
// goes online about a kilometre from the pickup, takes the offer, rides there sending its position on
// the trip's Realtime channel, waits, starts the ride with the trip's code, rides the route, completes
// it and confirms the cash. About a minute and a half in all. Cancel in the app and it goes home.
//
// It calls the same database functions the rider app will (accept_offer, mark_arrived, start_trip,
// complete_trip, confirm_cash) as the bot rider, so the whole server side is exercised for real.

import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";
import postgres from "npm:postgres@3.4.5";

const ON = Deno.env.get("DEV_RIDER_BOT") === "on";
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const BOT_PHONE = "+254700000099";
const OSRM_URL = (Deno.env.get("OSRM_URL") ?? "https://router.project-osrm.org").replace(/\/+$/, "");
const USER_AGENT = "Dash/0.1 (boda booking test rider; +https://github.com/Latakifa/Dash)";
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

// Seconds for each part of the ride (shortened, like the app's simulated ride).
const APPROACH_S = 25;
const WAIT_AT_PICKUP_S = 8;
const RIDE_S = 45;

type Point = { lat: number; lng: number };

const sql = ON ? postgres(Deno.env.get("SUPABASE_DB_URL")!, { prepare: false, max: 1 }) : null;
const admin = createClient(Deno.env.get("SUPABASE_URL")!, SERVICE_KEY, {
  auth: { persistSession: false, autoRefreshToken: false },
});

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

Deno.serve(async (req) => {
  if (!ON || !sql) return json(404, { error: "off" });
  if (!SERVICE_KEY || req.headers.get("Authorization") !== `Bearer ${SERVICE_KEY}`) {
    return json(401, { error: "not_allowed" });
  }
  const body = await req.json().catch(() => ({}));
  const tripId = (body as { trip_id?: unknown }).trip_id;
  if (typeof tripId !== "string" || !UUID.test(tripId)) return json(400, { error: "bad_request" });
  EdgeRuntime.waitUntil(ride(tripId).catch((e) => console.error("dev-rider failed", tripId, String(e))));
  return json(202, { ok: true });
});

/** The bot's account, profile and approved rider record; created on first use. */
async function ensureBot(): Promise<string> {
  const db = sql!;
  const [found] = await db`select id from public.profiles where phone = ${BOT_PHONE}`;
  let id: string | undefined = found?.id;
  if (!id) {
    const { data, error } = await admin.auth.admin.createUser({ phone: BOT_PHONE, phone_confirm: true });
    if (error || !data.user) throw new Error(`create bot: ${error?.message}`);
    id = data.user.id;
  }
  await db`update public.profiles set full_name = 'Kamau (test rider)', role = 'rider' where id = ${id}`;
  await db`insert into public.riders (id, status, plate, bike_make, bike_colour, approved_at)
           values (${id}, 'approved', 'KMDX 001T', 'Boxer 150', 'Red', now())
           on conflict (id) do update set status = 'approved'`;
  return id;
}

/** Runs [query] in its own transaction as the bot rider (auth.uid() = rider), then commits. */
async function asRider<T>(rider: string, query: (tx: postgres.TransactionSql) => Promise<T>): Promise<T> {
  return await sql!.begin(async (tx) => {
    // auth.uid() reads either setting, depending on the Supabase version: set both.
    await tx`select set_config('request.jwt.claim.sub', ${rider}, true),
                    set_config('request.jwt.claims', ${JSON.stringify({ sub: rider, role: "authenticated", user_role: "rider" })}, true)`;
    return await query(tx);
  }) as T;
}

async function status(tripId: string): Promise<string | undefined> {
  const [t] = await sql!`select status from public.trips where id = ${tripId}`;
  return t?.status;
}

/** The live dot the customer watches: the same message the rider app will send. */
async function sendPosition(tripId: string, p: Point, heading: number | null) {
  const payload = { lat: p.lat, lng: p.lng, heading, at: new Date().toISOString() };
  await sql!`select realtime.send(${sql!.json(payload)}, 'position', ${"trip:" + tripId}, true)`;
}

async function ride(tripId: string) {
  const rider = await ensureBot();
  const [t] = await sql!`
    select status,
           extensions.st_y(pickup_location::extensions.geometry) as plat,
           extensions.st_x(pickup_location::extensions.geometry) as plng,
           extensions.st_y(destination_location::extensions.geometry) as dlat,
           extensions.st_x(destination_location::extensions.geometry) as dlng,
           route_polyline
      from public.trips where id = ${tripId}`;
  if (!t || t.status !== "searching") return;
  const pickup = { lat: Number(t.plat), lng: Number(t.plng) };
  const destination = { lat: Number(t.dlat), lng: Number(t.dlng) };
  const start = { lat: pickup.lat + 0.007, lng: pickup.lng - 0.004 };

  try {
    await asRider(rider, (tx) => tx`select public.set_online(true)`);
    await asRider(rider, (tx) => tx`select public.update_location(${start.lat}, ${start.lng})`);

    // Wait for the offer: dispatch asks again every few seconds (the dash-expire-offers job).
    let offered = false;
    for (let i = 0; i < 25 && !offered; i++) {
      await sleep(1000);
      const [o] = await sql!`select 1 from public.trip_offers
                              where trip_id = ${tripId} and rider_id = ${rider} and response = 'pending'`;
      offered = !!o;
      if (!offered && (await status(tripId)) !== "searching") return;
    }
    if (!offered) return;
    await sleep(2000); // a person takes a moment to accept

    const [{ r }] = await asRider(rider, (tx) => tx`select public.accept_offer(${tripId}) as r`);
    if (!r?.ok) return;

    const approach = (await routePath(start, pickup)) ?? [start, pickup];
    if (!(await drive(rider, tripId, approach, APPROACH_S, "rider_on_the_way"))) return;
    await asRider(rider, (tx) => tx`select public.mark_arrived(${tripId})`);
    await sendPosition(tripId, pickup, null);

    await sleep(WAIT_AT_PICKUP_S * 1000);
    if ((await status(tripId)) !== "rider_arrived") return;
    const [{ code }] = await sql!`select code from public.trip_codes where trip_id = ${tripId}`;
    const [{ s }] = await asRider(rider, (tx) => tx`select public.start_trip(${tripId}, ${code}) as s`);
    if (!s?.ok) return;

    const path = (t.route_polyline && decodePolyline(t.route_polyline)) || [pickup, destination];
    if (!(await drive(rider, tripId, path, RIDE_S, "on_trip"))) return;
    await asRider(rider, (tx) => tx`select public.complete_trip(${tripId})`);
    await asRider(rider, (tx) => tx`select public.confirm_cash(${tripId})`);
  } finally {
    await asRider(rider, (tx) => tx`select public.set_online(false)`).catch(() => {});
  }
}

/** Moves along [path] in about [seconds], one position a second. False if the trip left [expected]. */
async function drive(rider: string, tripId: string, path: Point[], seconds: number, expected: string): Promise<boolean> {
  const steps = Math.max(1, seconds);
  for (let i = 0; i <= steps; i++) {
    const p = pointAt(path, i / steps);
    const ahead = pointAt(path, Math.min(1, (i + 1) / steps));
    await sendPosition(tripId, p, bearing(p, ahead));
    if (i % 5 === 0) {
      if ((await status(tripId)) !== expected) return false;
      await asRider(rider, (tx) => tx`select public.update_location(${p.lat}, ${p.lng})`);
    }
    if (i < steps) await sleep(1000);
  }
  return true;
}

async function routePath(a: Point, b: Point): Promise<Point[] | null> {
  const coords = `${a.lng.toFixed(6)},${a.lat.toFixed(6)};${b.lng.toFixed(6)},${b.lat.toFixed(6)}`;
  try {
    const res = await fetch(`${OSRM_URL}/route/v1/driving/${coords}?overview=full&geometries=polyline&steps=false`, {
      headers: { "User-Agent": USER_AGENT },
      signal: AbortSignal.timeout(8000),
    });
    const data = await res.json();
    const geometry = data?.code === "Ok" ? data.routes?.[0]?.geometry : null;
    return geometry ? decodePolyline(geometry) : null;
  } catch {
    return null;
  }
}

function decodePolyline(s: string): Point[] | null {
  const points: Point[] = [];
  let i = 0, lat = 0, lng = 0;
  const next = (): number | null => {
    let result = 0, shift = 0, b: number;
    do {
      if (i >= s.length) return null;
      b = s.charCodeAt(i++) - 63;
      result |= (b & 0x1f) << shift;
      shift += 5;
    } while (b >= 0x20);
    return result & 1 ? ~(result >> 1) : result >> 1;
  };
  while (i < s.length) {
    const dLat = next(), dLng = next();
    if (dLat === null || dLng === null) return null;
    lat += dLat;
    lng += dLng;
    points.push({ lat: lat / 1e5, lng: lng / 1e5 });
  }
  return points.length >= 2 ? points : null;
}

function distance(a: Point, b: Point): number {
  const k = Math.PI / 180;
  const x = (b.lng - a.lng) * k * Math.cos(((a.lat + b.lat) / 2) * k);
  const y = (b.lat - a.lat) * k;
  return Math.sqrt(x * x + y * y) * 6371000;
}

function pointAt(path: Point[], f: number): Point {
  if (f <= 0 || path.length === 1) return path[0];
  if (f >= 1) return path[path.length - 1];
  const lengths = path.slice(1).map((p, i) => distance(path[i], p));
  let target = lengths.reduce((s, l) => s + l, 0) * f;
  for (let i = 0; i < lengths.length; i++) {
    if (target <= lengths[i] && lengths[i] > 0) {
      const t = target / lengths[i];
      return { lat: path[i].lat + (path[i + 1].lat - path[i].lat) * t, lng: path[i].lng + (path[i + 1].lng - path[i].lng) * t };
    }
    target -= lengths[i];
  }
  return path[path.length - 1];
}

function bearing(a: Point, b: Point): number | null {
  if (a.lat === b.lat && a.lng === b.lng) return null;
  const k = Math.PI / 180;
  const y = Math.sin((b.lng - a.lng) * k) * Math.cos(b.lat * k);
  const x = Math.cos(a.lat * k) * Math.sin(b.lat * k) - Math.sin(a.lat * k) * Math.cos(b.lat * k) * Math.cos((b.lng - a.lng) * k);
  return Math.round((Math.atan2(y, x) / k + 360) % 360) % 360;
}
