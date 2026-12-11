package ke.dash.core.data.supabase

import ke.dash.core.model.Place
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/** The answer to a call about trips: the value, a refusal with the server's short code, or no answer. */
sealed interface TripCall<out T> {
    data class Ok<T>(val value: T) : TripCall<T>
    /** e.g. not_your_trip, bad_state, already_on_a_trip, too_far, outside_service_area, no_route. */
    data class Refused(val code: String) : TripCall<Nothing>
    /** Offline, signed out, or the server failed: try again later. */
    data object Unreachable : TripCall<Nothing>
}

/** A trip as the customer functions return it (supabase/migrations/…_customer_trip_reads.sql). */
@Serializable
data class TripRow(
    val id: String,
    val status: String,
    @SerialName("rider_id") val riderId: String? = null,
    @SerialName("pickup_name") val pickupName: String? = null,
    @SerialName("pickup_address") val pickupAddress: String? = null,
    @SerialName("pickup_place_id") val pickupPlaceId: String? = null,
    @SerialName("pickup_lat") val pickupLat: Double? = null,
    @SerialName("pickup_lng") val pickupLng: Double? = null,
    @SerialName("destination_name") val destinationName: String? = null,
    @SerialName("destination_address") val destinationAddress: String? = null,
    @SerialName("destination_place_id") val destinationPlaceId: String? = null,
    @SerialName("destination_lat") val destinationLat: Double? = null,
    @SerialName("destination_lng") val destinationLng: Double? = null,
    @SerialName("distance_m") val distanceM: Int = 0,
    @SerialName("duration_s") val durationS: Int = 0,
    @SerialName("route_polyline") val routePolyline: String? = null,
    @SerialName("fare_kes") val fareKes: Int = 0,
    @SerialName("payment_method") val paymentMethod: String = "cash",
    @SerialName("requested_at") val requestedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("paid_at") val paidAt: String? = null,
    val code: String? = null,
    @SerialName("my_stars") val myStars: Int? = null,
)

/** What the customer sees of their rider (trip_party): first name, bike and plate, never the phone. */
@Serializable
data class RiderRow(
    val id: String,
    val name: String? = null,
    @SerialName("photo_path") val photoPath: String? = null,
    val bike: String? = null,
    val plate: String? = null,
    val rating: Double? = null,
)

/** The ride just booked: trips-request's answer. */
data class BookedTrip(val row: TripRow, val code: String, val polyline: String?)

/** A server price for a ride (trips-request with quote_only). */
sealed interface ServerQuote {
    data class Ready(val fareKes: Int, val distanceMeters: Int, val durationSeconds: Int, val polyline: String?) : ServerQuote
    data class TooFar(val maxKm: Int?) : ServerQuote
    data object OutsideArea : ServerQuote
}

/** The customer's calls about rides. An interface so the repository can be tested without a server. */
interface TripsApi {
    suspend fun quote(pickup: Place, destination: Place): TripCall<ServerQuote>
    suspend fun book(pickup: Place, destination: Place): TripCall<BookedTrip>
    /** The ride to show when the app opens, or null. */
    suspend fun current(): TripCall<TripRow?>
    suspend fun trip(id: String): TripCall<TripRow>
    suspend fun history(): TripCall<List<TripRow>>
    /** Null until a rider has taken the trip. */
    suspend fun rider(tripId: String): TripCall<RiderRow?>
    suspend fun cancel(tripId: String): TripCall<Unit>
    suspend fun rate(tripId: String, stars: Int, tags: Set<String>, comment: String?): TripCall<Unit>
}

@Singleton
class RestTripsApi @Inject constructor(private val rest: SupabaseRest) : TripsApi {

    override suspend fun quote(pickup: Place, destination: Place): TripCall<ServerQuote> =
        rest.function(TRIPS_REQUEST, request(pickup, destination, quoteOnly = true)).decode { body ->
            val obj = json.parseToJsonElement(body) as JsonObject
            if (obj.bool("ok") == true) {
                ServerQuote.Ready(
                    fareKes = obj.int("fare_kes") ?: return@decode null,
                    distanceMeters = obj.int("distance_m") ?: 0,
                    durationSeconds = obj.int("duration_s") ?: 0,
                    polyline = obj.str("polyline"),
                )
            } else {
                when (obj.str("error")) {
                    "too_far" -> ServerQuote.TooFar(obj.int("max_distance_km"))
                    "outside_service_area" -> ServerQuote.OutsideArea
                    else -> null
                }
            }
        }

    override suspend fun book(pickup: Place, destination: Place): TripCall<BookedTrip> =
        rest.function(TRIPS_REQUEST, request(pickup, destination, quoteOnly = false)).decode { body ->
            val obj = json.parseToJsonElement(body) as JsonObject
            val trip = obj["trip"] as? JsonObject ?: return@decode null
            // The trip as stored, minus the coordinates (the app already knows them).
            val row = TripRow(
                id = trip.str("id") ?: return@decode null,
                status = trip.str("status") ?: "searching",
                fareKes = trip.int("fare_kes") ?: 0,
                distanceM = trip.int("distance_m") ?: 0,
                durationS = trip.int("duration_s") ?: 0,
                requestedAt = trip.str("requested_at"),
            )
            BookedTrip(row, code = obj.str("code") ?: "", polyline = obj.str("polyline"))
        }

    override suspend fun current(): TripCall<TripRow?> =
        rest.rpc("my_current_trip", JsonObject(emptyMap())).decode { body ->
            val element = json.parseToJsonElement(body)
            if (element is JsonNull) Nullable<TripRow>(null) else Nullable(json.decodeFromJsonElement(TripRow.serializer(), element))
        }.unwrap()

    override suspend fun trip(id: String): TripCall<TripRow> =
        rest.rpc("my_trip", buildJsonObject { put("p_trip_id", id) }).decode { json.decodeFromString(TripRow.serializer(), it) }

    override suspend fun history(): TripCall<List<TripRow>> =
        rest.rpc("my_trips", buildJsonObject { put("p_limit", HISTORY_SIZE) })
            .decode { json.decodeFromString(ListSerializer(TripRow.serializer()), it) }

    override suspend fun rider(tripId: String): TripCall<RiderRow?> =
        rest.rpc("trip_party", buildJsonObject { put("p_trip_id", tripId) }).decode { body ->
            val element = json.parseToJsonElement(body)
            if (element is JsonNull) Nullable<RiderRow>(null) else Nullable(json.decodeFromJsonElement(RiderRow.serializer(), element))
        }.unwrap()

    override suspend fun cancel(tripId: String): TripCall<Unit> =
        rest.rpc("cancel_trip", buildJsonObject { put("p_trip_id", tripId) }).decode { }

    override suspend fun rate(tripId: String, stars: Int, tags: Set<String>, comment: String?): TripCall<Unit> =
        rest.rpc("rate_trip", buildJsonObject {
            put("p_trip_id", tripId)
            put("p_stars", stars.coerceIn(1, 5))
            put("p_tags", JsonArray(tags.take(MAX_TAGS).map { JsonPrimitive(it.take(40)) }))
            put("p_comment", comment?.take(500)?.let { JsonPrimitive(it) } ?: JsonNull)
        }).decode { }

    companion object {
        private const val TRIPS_REQUEST = "trips-request"
        private const val HISTORY_SIZE = 30
        private const val MAX_TAGS = 8
        private val json = Json { ignoreUnknownKeys = true }
        private val UUID = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        /** The short code from a refusal: PostgREST's {"message": …} or the Edge Function's {"error": …}. */
        internal fun errorCode(body: String): String? {
            val obj = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
            return obj.str("error") ?: obj.str("message")
        }

        internal fun request(pickup: Place, destination: Place, quoteOnly: Boolean) = buildJsonObject {
            put("pickup", stop(pickup))
            put("destination", stop(destination))
            put("payment_method", "cash")
            put("quote_only", quoteOnly)
        }

        private fun stop(place: Place) = buildJsonObject {
            put("lat", place.location.latitude)
            put("lng", place.location.longitude)
            put("name", place.name.trim().ifEmpty { "Pin on the map" }.take(120))
            put("address", place.address.trim().take(200).ifEmpty { null })
            // Only places from the Dash database have a uuid; offline and dropped-pin places don't.
            put("place_id", place.id.takeIf { UUID.matches(it) })
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toDoubleOrNull()?.toInt() }
        private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
    }
}

/** A value that may itself be null, so "decoded to null" and "couldn't decode" stay apart. */
private class Nullable<T>(val value: T?)

private fun <T> TripCall<Nullable<T>>.unwrap(): TripCall<T?> = when (this) {
    is TripCall.Ok -> TripCall.Ok(value.value)
    is TripCall.Refused -> this
    TripCall.Unreachable -> TripCall.Unreachable
}

/** Ok bodies through [read] (null or a parse error: unreachable); 4xx bodies to their error code. */
private inline fun <T> ApiResult.decode(read: (String) -> T?): TripCall<T> = when (this) {
    is ApiResult.Ok -> runCatching { read(body) }.getOrNull()?.let { TripCall.Ok(it) } ?: TripCall.Unreachable
    is ApiResult.HttpError ->
        if (code in 400..499 && code != 401) TripCall.Refused(RestTripsApi.errorCode(body) ?: "http_$code") else TripCall.Unreachable
    ApiResult.NetworkFailure -> TripCall.Unreachable
}
