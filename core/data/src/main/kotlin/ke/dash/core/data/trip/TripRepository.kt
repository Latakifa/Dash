package ke.dash.core.data.trip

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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.random.Random

/** One trip at a time per customer. The backend will push the same states over a websocket. */
interface TripRepository {
    /** The trip in progress, or null. Stays set after [TripStatus.Completed] until [finish]. */
    val activeTrip: StateFlow<Trip?>
    /** Finished trips, newest first (in memory until the backend keeps them). */
    val history: StateFlow<List<Trip>>

    suspend fun request(pickup: Place, destination: Place, quote: Route, fareKes: Int): Trip
    suspend fun cancel()
    /** After arrival: records payment and rating, clears [activeTrip]. Stars 1..5 or null to skip. */
    suspend fun finish(payment: PaymentMethod, stars: Int?, tags: Set<String>, note: String)
    /** Dismisses a trip that ended without a ride (no rider found, cancelled). */
    fun dismiss()
}

/**
 * Stand-in for the backend: finds a sample rider, drives them to the pickup along a real road route,
 * waits, then drives the trip. Times are shortened ([Timing.Demo]) so a full ride takes about 1½ minutes.
 */
@Singleton
class FakeTripRepository internal constructor(
    private val routeService: RouteService,
    private val scope: CoroutineScope,
    private val timing: Timing,
    private val random: Random,
    private val clock: () -> Long,
) : TripRepository {

    @Inject constructor(routeService: RouteService) : this(
        routeService,
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
        Timing.Demo,
        Random.Default,
        System::currentTimeMillis,
    )

    internal data class Timing(
        val searchMs: Long,
        val approachMs: Long,
        val waitAtPickupMs: Long,
        val rideMs: Long,
        val tickMs: Long,
    ) {
        companion object {
            val Demo = Timing(searchMs = 5_000, approachMs = 25_000, waitAtPickupMs = 6_000, rideMs = 45_000, tickMs = 1_000)
        }
    }

    private val _active = MutableStateFlow<Trip?>(null)
    override val activeTrip: StateFlow<Trip?> = _active.asStateFlow()
    private val _history = MutableStateFlow<List<Trip>>(emptyList())
    override val history: StateFlow<List<Trip>> = _history.asStateFlow()
    private var job: Job? = null

    override suspend fun request(pickup: Place, destination: Place, quote: Route, fareKes: Int): Trip {
        job?.cancel()
        val trip = Trip(
            id = "trip-${clock()}",
            status = TripStatus.Searching,
            pickup = pickup,
            destination = destination,
            fareKes = fareKes,
            distanceMeters = quote.distanceMeters,
            durationSeconds = quote.durationSeconds,
            code = random.nextInt(1000, 10000).toString(),
            requestedAtMillis = clock(),
        )
        _active.value = trip
        job = scope.launch { simulate(quote) }
        return trip
    }

    private suspend fun simulate(quote: Route) {
        delay(timing.searchMs)
        val pickup = _active.value?.pickup?.location ?: return
        // The rider starts about a kilometre away and rides to the pickup by road.
        val start = GeoPoint(pickup.latitude + 0.007, pickup.longitude - 0.004)
        val approach = try {
            routeService.route(start, pickup)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: Route(start, pickup, start.distanceMetersTo(pickup).toInt(), 240, listOf(start, pickup))

        _active.update {
            it?.copy(status = TripStatus.RiderOnTheWay, rider = SAMPLE_RIDERS.random(random), riderLocation = start, leg = approach)
        }
        drive(approach, timing.approachMs)

        _active.update { it?.copy(status = TripStatus.RiderArrived, riderLocation = pickup, etaMinutes = 0, legProgress = 1f) }
        delay(timing.waitAtPickupMs)

        _active.update { it?.copy(status = TripStatus.OnTrip, leg = quote, legProgress = 0f) }
        drive(quote, timing.rideMs)

        _active.update {
            it?.copy(
                status = TripStatus.Completed,
                riderLocation = it.destination.location,
                etaMinutes = 0,
                legProgress = 1f,
                completedAtMillis = clock(),
            )
        }
    }

    /** Moves the rider along [route] in [totalMs], updating position and ETA every tick. */
    private suspend fun drive(route: Route, totalMs: Long) {
        val steps = (totalMs / timing.tickMs).coerceAtLeast(1)
        for (i in 0..steps) {
            val f = i.toFloat() / steps
            _active.update {
                it?.copy(
                    riderLocation = route.pointAt(f),
                    legProgress = f,
                    etaMinutes = ceil(route.durationSeconds * (1 - f) / 60.0).toInt().coerceAtLeast(if (f < 1f) 1 else 0),
                )
            }
            if (i < steps) delay(timing.tickMs)
        }
    }

    override suspend fun cancel() {
        val trip = _active.value ?: return
        if (trip.status !in TripStatus.CANCELLABLE) return
        job?.cancel()
        _active.value = null
    }

    override suspend fun finish(payment: PaymentMethod, stars: Int?, tags: Set<String>, note: String) {
        val trip = _active.value ?: return
        if (trip.status != TripStatus.Completed) return
        _history.update { listOf(trip.copy(payment = payment, stars = stars?.coerceIn(1, 5))) + it }
        _active.value = null
    }

    override fun dismiss() {
        val trip = _active.value ?: return
        if (trip.status == TripStatus.NoRiderFound || trip.status == TripStatus.Cancelled) _active.value = null
    }

    companion object {
        private val SAMPLE_RIDERS = listOf(
            Rider("r1", "Peter M.", 4.9, "Red Boxer 150", "KMFB 123X"),
            Rider("r2", "Grace W.", 4.8, "Blue TVS HLX 125", "KMEZ 482K"),
            Rider("r3", "John K.", 4.7, "Black Haojue 150", "KMGA 907L"),
        )
    }
}

/** The point [fraction] (0..1) of the way along this route's path, by distance. */
internal fun Route.pointAt(fraction: Float): GeoPoint {
    val points = path.ifEmpty { listOf(origin, destination) }
    if (points.size == 1 || fraction <= 0f) return points.first()
    if (fraction >= 1f) return points.last()
    val segments = points.zipWithNext { a, b -> a.distanceMetersTo(b) }
    var target = segments.sum() * fraction
    for ((i, length) in segments.withIndex()) {
        if (target <= length && length > 0) {
            val t = target / length
            val a = points[i]
            val b = points[i + 1]
            return GeoPoint(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)
        }
        target -= length
    }
    return points.last()
}
