// trips-request: prices and books a boda ride.
//
// POST /functions/v1/trips-request   (Authorization: Bearer <user's access token>)
// {
//   "pickup":      {"lat": -0.7196, "lng": 37.1526, "name": "Murang'a Stage", "address": null, "place_id": null},
//   "destination": {"lat": -0.75,   "lng": 37.16,   "name": "Kenol"},
//   "payment_method": "cash" | "mpesa",
//   "quote_only": true            // optional: price only, nothing is booked
// }
//
// The route always comes from OSRM here, never from the app, so the fare the database
// charges is computed on the server. Answers:
//   200 quote  {ok, fare_kes, fare_rule_id, distance_m, duration_s, polyline} or {ok:false, error}
//   201 trip   {trip, code, riders_asked, polyline}
//   4xx        {error: "<code>"}  e.g. not_signed_in, bad_request, no_route, outside_service_area,
//                                  too_far, already_on_a_trip
//   503        {error: "routing_unavailable"}

import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient, type PostgrestError } from "jsr:@supabase/supabase-js@2";

// Dev fallback: the public OSRM demo server (best effort, light use only, must identify the app).
// Set the OSRM_URL secret to Dash's own server before launch.
const OSRM_URL = (Deno.env.get("OSRM_URL") ?? "https://router.project-osrm.org").replace(/\/+$/, "");
const USER_AGENT = "Dash/0.1 (boda booking; +https://github.com/Latakifa/Dash)";

const admin = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  { auth: { persistSession: false, autoRefreshToken: false } },
);

type Stop = { lat: number; lng: number; name: string; address?: string | null; place_id?: string | null };
type Route = { distance_m: number; duration_s: number; polyline: string };

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

function isStop(s: unknown): s is Stop {
  if (typeof s !== "object" || s === null) return false;
  const p = s as Record<string, unknown>;
  const num = (v: unknown) => typeof v === "number" && Number.isFinite(v);
  const optText = (v: unknown, max: number) => v == null || (typeof v === "string" && v.length <= max);
  return num(p.lat) && num(p.lng) &&
    typeof p.name === "string" && p.name.trim().length > 0 && p.name.length <= 120 &&
    optText(p.address, 200) &&
    (p.place_id == null || (typeof p.place_id === "string" && UUID.test(p.place_id)));
}

/** Null when OSRM finds no road route; throws when OSRM can't be reached. */
async function route(a: Stop, b: Stop): Promise<Route | null> {
  const coords = `${a.lng.toFixed(6)},${a.lat.toFixed(6)};${b.lng.toFixed(6)},${b.lat.toFixed(6)}`;
  const url = `${OSRM_URL}/route/v1/driving/${coords}?overview=full&geometries=polyline&alternatives=false&steps=false`;
  const res = await fetch(url, { headers: { "User-Agent": USER_AGENT }, signal: AbortSignal.timeout(8000) });
  if (res.status >= 500) throw new Error(`osrm ${res.status}`);
  const data = await res.json().catch(() => null);
  const r = data?.code === "Ok" ? data.routes?.[0] : null;
  if (!r) return null;
  return { distance_m: Math.max(1, Math.round(r.distance)), duration_s: Math.round(r.duration), polyline: r.geometry };
}

function dbError(error: PostgrestError): Response {
  // Short codes raised on purpose by the database (private.fail): the app maps them to messages.
  if (error.code === "P0001") return json(409, { error: error.message });
  console.error("database error", error.code, error.message);
  return json(500, { error: "server_error" });
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json(405, { error: "method_not_allowed" });

  const token = req.headers.get("Authorization")?.replace(/^Bearer\s+/i, "");
  if (!token) return json(401, { error: "not_signed_in" });
  const { data: who, error: authError } = await admin.auth.getUser(token);
  if (authError || !who?.user) return json(401, { error: "not_signed_in" });

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return json(400, { error: "bad_request" });
  }
  const { pickup, destination } = body;
  if (!isStop(pickup) || !isStop(destination)) return json(400, { error: "bad_request" });
  const paymentMethod = body.payment_method === "mpesa" ? "mpesa" : "cash";

  let r: Route | null;
  try {
    r = await route(pickup, destination);
  } catch (e) {
    console.error("routing failed", String(e));
    return json(503, { error: "routing_unavailable" });
  }
  if (!r) return json(422, { error: "no_route" });

  if (body.quote_only === true) {
    const { data, error } = await admin.rpc("quote_fare", {
      p_pickup_lat: pickup.lat, p_pickup_lng: pickup.lng,
      p_distance_m: r.distance_m, p_duration_s: r.duration_s,
    });
    if (error) return dbError(error);
    return json(200, { ...data, distance_m: r.distance_m, duration_s: r.duration_s, polyline: r.polyline });
  }

  const { data, error } = await admin.rpc("create_trip", {
    p_customer_id: who.user.id,
    p_pickup_lat: pickup.lat, p_pickup_lng: pickup.lng,
    p_pickup_name: pickup.name.trim(), p_pickup_address: pickup.address ?? null, p_pickup_place_id: pickup.place_id ?? null,
    p_destination_lat: destination.lat, p_destination_lng: destination.lng,
    p_destination_name: destination.name.trim(), p_destination_address: destination.address ?? null,
    p_destination_place_id: destination.place_id ?? null,
    p_distance_m: r.distance_m, p_duration_s: r.duration_s, p_route_polyline: r.polyline,
    p_payment_method: paymentMethod,
  });
  if (error) return dbError(error);
  startTestRider((data as { trip?: { id?: string } })?.trip?.id);
  return json(201, { ...data, polyline: r.polyline });
});

/**
 * dash-dev only: hands a new trip to the pretend rider (functions/dev-rider) when the
 * DEV_RIDER_BOT secret is "on". Never set that secret on the production project.
 */
function startTestRider(tripId: string | undefined) {
  if (Deno.env.get("DEV_RIDER_BOT") !== "on" || !tripId) return;
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  EdgeRuntime.waitUntil(
    fetch(`${Deno.env.get("SUPABASE_URL")}/functions/v1/dev-rider`, {
      method: "POST",
      headers: { Authorization: `Bearer ${key}`, "Content-Type": "application/json" },
      body: JSON.stringify({ trip_id: tripId }),
    }).then((res) => res.body?.cancel()).catch((e) => console.error("dev-rider not started", String(e))),
  );
}
