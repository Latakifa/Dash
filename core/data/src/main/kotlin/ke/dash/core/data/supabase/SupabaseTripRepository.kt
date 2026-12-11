package ke.dash.core.data.supabase

import ke.dash.core.data.maps.Polyline
import ke.dash.core.data.supabase.realtime.RealtimeChannels
import ke.dash.core.data.supabase.realtime.RealtimeEvent
import ke.dash.core.data.supabase.realtime.double
import ke.dash.core.data.supabase.realtime.text
import ke.dash.core.data.trip.BodaFare
import ke.dash.core.data.trip.ClosedTrips
import ke.dash.core.data.trip.FareQuote
import ke.dash.core.data.trip.FareQuotes
import ke.dash.core.data.trip.TripRepository
import ke.dash.core.data.trip.TripRequestException
import ke.dash.core.data.trip.progressOf
import ke.dash.core.maps.RouteService
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.PaymentMethod
import ke.dash.core.model.Place
import ke.dash.core.model.Rider
import ke.dash.core.model.Route
import ke.dash.core.model.Trip
import ke.dash.core.model.TripStatus
import ke.dash.core.model.distanceMetersTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.CoroutineContext
import kotlin.math.ceil

/**
 * Real rides with the Dash backend.
 *
 * Prices and books through the trips-request Edge Function (the server routes and prices every
 * ride), then follows the trip on its private Realtime channel `trip:<id>`: status changes come
 * from the database, the bike's position from the rider app. The trip is also re-read after every
 * (re)connection and every few seconds, so a missed message never leaves the screen stuck.
 *
 * All state changes run on one thread ([worker]); the screens only read [activeTrip] and [history].
 */
@Singleton
class SupabaseTripRepository internal constructor(
    private val api: TripsApi,
    private val realtime: RealtimeChannels,
    private val routeService: RouteService,
    sessions: SessionProvider,
    private val closed: ClosedTrips,
    private val scope: CoroutineScope,
    private val worker: CoroutineContext,
    private val clock: () -> Long,
    private val pollMs: Long = POLL_MS,
) : TripRepository, FareQuotes {

    @Inject constructor(
        api: TripsApi,
        realtime: RealtimeChannels,
        routeService: RouteService,
        sessions: SessionProvider,
        closed: ClosedTrips,
    ) : this(api, realtime, routeService, sessions, closed, CONFINED, System::currentTimeMillis)

    private constructor(
        api: TripsApi,
        realtime: RealtimeChannels,
        routeService: RouteService,
        sessions: SessionProvider,
        closed: ClosedTrips,
        confined: CoroutineContext,
        clock: () -> Long,
    ) : this(api, realtime, routeService, sessions, closed, CoroutineScope(SupervisorJob() + confined), confined, clock)

    private val _active = MutableStateFlow<Trip?>(null)
    override val activeTrip: StateFlow<Trip?> = _active.asStateFlow()
    private val _history = MutableStateFlow<List<Trip>>(emptyList())
    override val history: StateFlow<List<Trip>> = _history.asStateFlow()

    /** The ride's road route (from the server), and the rider's way to the pickup (worked out here). */
    private var rideRoute: Route? = null
    private var approachRoute: Route? = null
    private var approachJob: Job? = null
    private var watchJob: Job? = null

    init {
        scope.launch {
            sessions.userId.distinctUntilChanged().collectLatest { userId ->
                stopWatching()
                _active.value = null
                _history.value = emptyList()
                if (userId == null) {
                    closed.clear()
                } else {
                    restore()
                    loadHistory()
                }
            }
        }
    }

    // region Price and book

    override suspend fun quote(pickup: Place, destination: Place, route: Route): FareQuote =
        when (val result = api.quote(pickup, destination)) {
            is TripCall.Ok -> when (val q = result.value) {
                is ServerQuote.Ready -> FareQuote.Ready(q.fareKes, serverRoute(pickup, destination, q))
                is ServerQuote.TooFar -> FareQuote.TooFar(q.maxKm ?: BodaFare.MAX_TRIP_KM)
                ServerQuote.OutsideArea -> FareQuote.OutsideArea
            }
            is TripCall.Refused, TripCall.Unreachable -> FareQuote.Unavailable
        }

    override suspend fun request(pickup: Place, destination: Place, quote: Route, fareKes: Int): Trip = withContext(worker) {
        when (val result = api.book(pickup, destination)) {
            is TripCall.Ok -> {
                val booked = result.value
                val trip = booked.row.toTrip(pickup, destination, booked.code)
                    ?: throw TripRequestException("bad_answer")
                val route = booked.polyline?.let { Polyline.decode(it) }?.takeIf { it.size >= 2 }
                    ?.let { Route(pickup.location, destination.location, trip.distanceMeters, trip.durationSeconds, it) }
                    ?: quote
                open(trip.copy(fareKes = trip.fareKes.takeIf { it > 0 } ?: fareKes), route, riderId = null)
                _active.value ?: trip
            }
            is TripCall.Refused -> {
                // A ride is already going (another phone, or a lost answer): show that one.
                if (result.code == "already_on_a_trip") {
                    restore()
                    _active.value?.let { return@withContext it }
                }
                throw TripRequestException(result.code)
            }
            TripCall.Unreachable -> throw TripRequestException("unreachable")
        }
    }

    // endregion

    // region Customer actions

    override suspend fun cancel() = withContext(worker) {
        val trip = _active.value ?: return@withContext
        if (trip.status !in TripStatus.CANCELLABLE) return@withContext
        when (api.cancel(trip.id)) {
            is TripCall.Ok -> {
                stopWatching()
                _active.value = null
            }
            // Too late (the ride started) or already cancelled by the rider: show how it stands.
            is TripCall.Refused -> refresh(trip.id)
            TripCall.Unreachable -> Unit
        }
        Unit
    }

    override suspend fun finish(payment: PaymentMethod, stars: Int?, tags: Set<String>, note: String) = withContext(worker) {
        val trip = _active.value ?: return@withContext
        if (trip.status != TripStatus.Completed) return@withContext
        // A rating that doesn't reach the server isn't worth keeping the customer on this screen.
        if (stars != null) api.rate(trip.id, stars.coerceIn(1, 5), tags, note.trim().ifEmpty { null })
        closed.add(trip.id)
        val done = trip.copy(stars = stars?.coerceIn(1, 5), leg = null)
        _history.update { list -> listOf(done) + list.filterNot { it.id == trip.id } }
        _active.value = null
    }

    override fun dismiss() {
        val trip = _active.value ?: return
        if (trip.status == TripStatus.NoRiderFound || trip.status == TripStatus.Cancelled) {
            _active.compareAndSet(trip, null)
        }
    }

    // endregion

    // region Following a trip

    /** The ride to show when the app opens (or after already_on_a_trip). */
    private suspend fun restore() {
        var attempt = 0
        while (true) {
            when (val result = api.current()) {
                is TripCall.Ok -> {
                    val row = result.value ?: return
                    if (row.id in closed) return
                    val trip = row.toTrip(pickup = null, destination = null, code = row.code) ?: return
                    open(trip, row.route(trip), row.riderId)
                    return
                }
                is TripCall.Refused -> return
                TripCall.Unreachable -> {
                    if (++attempt >= RESTORE_ATTEMPTS) return
                    delay(RETRY_MS)
                }
            }
        }
    }

    private suspend fun loadHistory() {
        val rows = (api.history() as? TripCall.Ok)?.value ?: return
        val trips = rows.mapNotNull { it.toTrip(pickup = null, destination = null, code = null) }
        // Keep any ride finished on this phone meanwhile.
        _history.update { local -> local + trips.filterNot { t -> local.any { it.id == t.id } } }
    }

    private fun open(trip: Trip, route: Route?, riderId: String?) {
        stopWatching()
        rideRoute = route
        approachRoute = null
        _active.value = staged(trip)
        if (riderId != null) loadRider(trip.id)
        if (trip.status !in FINAL) watch(trip.id)
    }

    private fun watch(tripId: String) {
        watchJob = scope.launch {
            launch {
                realtime.channel("trip:$tripId").collect { event ->
                    when (event) {
                        RealtimeEvent.Joined -> refresh(tripId)
                        is RealtimeEvent.Message -> when (event.event) {
                            "trip_updated" -> onTripUpdated(tripId, event.payload)
                            "position" -> onPosition(tripId, event.payload)
                            else -> Unit
                        }
                        RealtimeEvent.Lost -> Unit
                    }
                }
            }
            while (isActive) {
                delay(pollMs)
                refresh(tripId)
            }
        }
    }

    private fun stopWatching() {
        watchJob?.cancel()
        watchJob = null
        approachJob?.cancel()
        approachJob = null
    }

    private suspend fun refresh(tripId: String) {
        val row = (api.trip(tripId) as? TripCall.Ok)?.value ?: return
        val status = tripStatus(row.status) ?: return
        applyStatus(tripId, status, row.riderId, IsoTime.parseMillis(row.completedAt))
    }

    private fun onTripUpdated(tripId: String, payload: JsonObject) {
        if (payload.text("id") != tripId) return
        val status = tripStatus(payload.text("status")) ?: return
        applyStatus(tripId, status, payload.text("rider_id"), IsoTime.parseMillis(payload.text("completed_at")))
    }

    private fun applyStatus(tripId: String, status: TripStatus, riderId: String?, completedAtMillis: Long?) {
        val before = _active.value?.takeIf { it.id == tripId } ?: return
        if (before.status != status) {
            _active.update { trip ->
                if (trip == null || trip.id != tripId) trip
                else staged(trip.copy(status = status, completedAtMillis = completedAtMillis ?: trip.completedAtMillis))
            }
        }
        if (riderId != null && before.rider?.id != riderId) loadRider(tripId)
        if (status in FINAL) stopWatching()
    }

    /** What each stage shows before (or without) live positions. */
    private fun staged(trip: Trip): Trip = when (trip.status) {
        TripStatus.RiderOnTheWay -> trip.copy(leg = approachRoute)
        TripStatus.RiderArrived -> trip.copy(
            leg = approachRoute, riderLocation = trip.pickup.location, etaMinutes = 0, legProgress = 1f,
        )
        TripStatus.OnTrip -> trip.copy(
            leg = rideRoute ?: straight(trip.pickup.location, trip.destination.location, trip.durationSeconds),
            riderLocation = trip.riderLocation ?: trip.pickup.location,
            legProgress = 0f,
            etaMinutes = BodaFare.etaMinutes(trip.durationSeconds),
        )
        TripStatus.Completed -> trip.copy(
            riderLocation = trip.destination.location, etaMinutes = 0, legProgress = 1f,
            completedAtMillis = trip.completedAtMillis ?: clock(),
        )
        TripStatus.Searching, TripStatus.NoRiderFound, TripStatus.Cancelled -> trip
    }

    /** The bike's live position, sent by the rider app on the trip channel: {"lat": …, "lng": …}. */
    private fun onPosition(tripId: String, payload: JsonObject) {
        val lat = payload.double("lat") ?: return
        val lng = payload.double("lng") ?: return
        val point = runCatching { GeoPoint(lat, lng) }.getOrNull() ?: return
        val trip = _active.value?.takeIf { it.id == tripId } ?: return
        val leg = when (trip.status) {
            TripStatus.RiderOnTheWay -> approachRoute.also { if (it == null) findApproach(trip, point) }
            TripStatus.OnTrip -> trip.leg ?: rideRoute
            else -> null
        }
        _active.update { t ->
            if (t == null || t.id != tripId) return@update t
            when (t.status) {
                TripStatus.RiderOnTheWay -> {
                    val progress = leg?.progressOf(point) ?: 0f
                    t.copy(
                        riderLocation = point,
                        leg = leg,
                        legProgress = progress,
                        etaMinutes = leg?.let { etaMinutes(it, progress) } ?: straightEta(point, t.pickup.location),
                    )
                }
                TripStatus.OnTrip -> {
                    val progress = leg?.progressOf(point) ?: t.legProgress
                    t.copy(riderLocation = point, leg = leg, legProgress = progress, etaMinutes = leg?.let { etaMinutes(it, progress) })
                }
                TripStatus.RiderArrived -> t.copy(riderLocation = point)
                else -> t
            }
        }
    }

    /** The rider's road route to the pickup, worked out once from their first position. */
    private fun findApproach(trip: Trip, from: GeoPoint) {
        if (approachJob?.isActive == true) return
        approachJob = scope.launch {
            val route = try {
                routeService.route(from, trip.pickup.location)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return@launch
            approachRoute = route
            _active.update { t ->
                if (t != null && t.id == trip.id && t.status == TripStatus.RiderOnTheWay) {
                    val progress = t.riderLocation?.let { route.progressOf(it) } ?: 0f
                    t.copy(leg = route, legProgress = progress, etaMinutes = etaMinutes(route, progress))
                } else {
                    t
                }
            }
        }
    }

    private fun loadRider(tripId: String) {
        scope.launch {
            repeat(RIDER_ATTEMPTS) {
                val result = api.rider(tripId)
                if (result is TripCall.Ok) {
                    val row = result.value ?: return@launch
                    val rider = Rider(
                        id = row.id,
                        name = row.name?.takeIf { it.isNotBlank() } ?: "Your rider",
                        rating = row.rating,
                        bike = row.bike.orEmpty(),
                        plate = row.plate.orEmpty(),
                    )
                    _active.update { t -> if (t != null && t.id == tripId) t.copy(rider = rider) else t }
                    return@launch
                }
                if (result is TripCall.Refused) return@launch
                delay(RETRY_MS)
            }
        }
    }

    // endregion

    // region Mapping

    private fun TripRow.toTrip(pickup: Place?, destination: Place?, code: String?): Trip? {
        val state = tripStatus(this.status) ?: return null
        val from = pickup ?: place(pickupPlaceId ?: "trip-$id-pickup", pickupName, pickupAddress, pickupLat, pickupLng) ?: return null
        val to = destination
            ?: place(destinationPlaceId ?: "trip-$id-destination", destinationName, destinationAddress, destinationLat, destinationLng)
            ?: return null
        return Trip(
            id = id,
            status = state,
            pickup = from,
            destination = to,
            fareKes = fareKes,
            distanceMeters = distanceM,
            durationSeconds = durationS,
            code = code.orEmpty(),
            requestedAtMillis = IsoTime.parseMillis(requestedAt) ?: clock(),
            completedAtMillis = IsoTime.parseMillis(completedAt),
            payment = if (paymentMethod == "mpesa") PaymentMethod.MPesa else PaymentMethod.Cash,
            stars = myStars,
        )
    }

    private fun TripRow.route(trip: Trip): Route? =
        routePolyline?.let { Polyline.decode(it) }?.takeIf { it.size >= 2 }
            ?.let { Route(trip.pickup.location, trip.destination.location, trip.distanceMeters, trip.durationSeconds, it) }

    private fun place(id: String, name: String?, address: String?, lat: Double?, lng: Double?): Place? {
        val point = runCatching { GeoPoint(lat ?: return null, lng ?: return null) }.getOrNull() ?: return null
        return Place(id, name?.takeIf { it.isNotBlank() } ?: "Pin on the map", address.orEmpty(), point)
    }

    private fun serverRoute(pickup: Place, destination: Place, q: ServerQuote.Ready): Route? =
        q.polyline?.let { Polyline.decode(it) }?.takeIf { it.size >= 2 }
            ?.let { Route(pickup.location, destination.location, q.distanceMeters, q.durationSeconds, it) }

    // endregion

    internal companion object {
        const val POLL_MS = 10_000L
        const val RETRY_MS = 3_000L
        const val RESTORE_ATTEMPTS = 5
        const val RIDER_ATTEMPTS = 3
        /** About 20 km/h through town, for an ETA before the road route is known. */
        private const val TOWN_SPEED_MPS = 5.5

        val FINAL = setOf(TripStatus.Completed, TripStatus.NoRiderFound, TripStatus.Cancelled)

        @OptIn(ExperimentalCoroutinesApi::class)
        private val CONFINED: CoroutineContext = Dispatchers.Default.limitedParallelism(1)

        /** The database's trip_status names → the app's. */
        fun tripStatus(name: String?): TripStatus? = when (name) {
            "searching" -> TripStatus.Searching
            "rider_on_the_way" -> TripStatus.RiderOnTheWay
            "rider_arrived" -> TripStatus.RiderArrived
            "on_trip" -> TripStatus.OnTrip
            "completed" -> TripStatus.Completed
            "no_rider_found" -> TripStatus.NoRiderFound
            "cancelled" -> TripStatus.Cancelled
            else -> null
        }

        fun etaMinutes(leg: Route, progress: Float): Int =
            ceil(leg.durationSeconds * (1 - progress) / 60.0).toInt().coerceAtLeast(if (progress < 1f) 1 else 0)

        private fun straightEta(from: GeoPoint, to: GeoPoint): Int =
            ceil(from.distanceMetersTo(to) / TOWN_SPEED_MPS / 60.0).toInt().coerceAtLeast(1)

        private fun straight(from: GeoPoint, to: GeoPoint, seconds: Int) =
            Route(from, to, from.distanceMetersTo(to).toInt(), seconds, listOf(from, to))
    }
}
