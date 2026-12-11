@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.core.data.supabase

import ke.dash.core.data.supabase.realtime.RealtimeChannels
import ke.dash.core.data.supabase.realtime.RealtimeEvent
import ke.dash.core.data.trip.ClosedTrips
import ke.dash.core.data.trip.FareQuote
import ke.dash.core.data.trip.TripRequestException
import ke.dash.core.maps.RouteService
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.PaymentMethod
import ke.dash.core.model.Place
import ke.dash.core.model.Route
import ke.dash.core.model.TripStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.coroutines.EmptyCoroutineContext

class SupabaseTripRepositoryTest {
    private val pickup = Place("p", "Murang'a Stage", "", GeoPoint(-0.7196, 37.1526))
    private val destination = Place("d", "Kenol", "", GeoPoint(-0.7500, 37.1600))
    private val appRoute = Route(pickup.location, destination.location, 5_000, 600, listOf(pickup.location, destination.location))

    private val api = FakeTripsApi()
    private val realtime = FakeRealtime()
    private val sessions = FakeSessions()
    private val closed = MemoryClosedTrips()

    private object StraightRoutes : RouteService {
        override suspend fun route(origin: GeoPoint, destination: GeoPoint) =
            Route(origin, destination, 1_000, 240, listOf(origin, destination))
    }

    private fun TestScope.repo() = SupabaseTripRepository(
        api, realtime, StraightRoutes, sessions, closed, backgroundScope, EmptyCoroutineContext, { testScheduler.currentTime },
    ).also { runCurrent() }

    private fun row(status: String, riderId: String? = null, completedAt: String? = null, code: String? = "4821") = TripRow(
        id = TRIP, status = status, riderId = riderId,
        pickupName = "Murang'a Stage", pickupLat = -0.7196, pickupLng = 37.1526,
        destinationName = "Kenol", destinationLat = -0.75, destinationLng = 37.16,
        distanceM = 5_000, durationS = 600, routePolyline = null, fareKes = 200,
        requestedAt = "2026-12-11T09:00:00+00:00", completedAt = completedAt, code = code,
    )

    private fun updated(status: String, riderId: String? = null) = RealtimeEvent.Message("trip_updated", buildJsonObject {
        put("id", TRIP)
        put("status", status)
        put("rider_id", riderId)
    })

    private fun position(lat: Double, lng: Double) = RealtimeEvent.Message("position", buildJsonObject {
        put("lat", lat)
        put("lng", lng)
    })

    @Test fun serverPriceIsTheQuote() = runTest {
        val repo = repo()
        api.quote = TripCall.Ok(ServerQuote.Ready(fareKes = 230, distanceMeters = 5_400, durationSeconds = 700, polyline = "_p~iF~ps|U_ulLnnqC"))
        val quote = repo.quote(pickup, destination, appRoute) as FareQuote.Ready
        assertEquals(230, quote.fareKes)
        assertEquals(5_400, quote.route?.distanceMeters)
        assertEquals(2, quote.route?.path?.size)

        api.quote = TripCall.Ok(ServerQuote.TooFar(40))
        assertEquals(FareQuote.TooFar(40), repo.quote(pickup, destination, appRoute))
        api.quote = TripCall.Unreachable
        assertEquals(FareQuote.Unavailable, repo.quote(pickup, destination, appRoute))
    }

    @Test fun bookingFollowsTheTripThroughEveryStage() = runTest {
        val repo = repo()
        api.book = TripCall.Ok(BookedTrip(row("searching", code = null), code = "4821", polyline = null))
        val trip = repo.request(pickup, destination, appRoute, fareKes = 200)
        runCurrent()
        assertEquals(TripStatus.Searching, trip.status)
        assertEquals("4821", trip.code)
        assertEquals(listOf("trip:$TRIP"), realtime.joined)

        api.riderRow = RiderRow(id = RIDER, name = "Otieno", bike = "Black Haojue", plate = "KMEC 789D", rating = null)
        realtime.events.emit(updated("rider_on_the_way", RIDER))
        runCurrent()
        val onTheWay = repo.activeTrip.value!!
        assertEquals(TripStatus.RiderOnTheWay, onTheWay.status)
        assertEquals("Otieno", onTheWay.rider?.name)
        assertNull(onTheWay.rider?.rating)

        realtime.events.emit(position(-0.7130, 37.1490))
        runCurrent()
        val moving = repo.activeTrip.value!!
        assertEquals(GeoPoint(-0.7130, 37.1490), moving.riderLocation)
        assertNotNull(moving.leg) // the rider's road route to the pickup
        assertTrue(moving.etaMinutes!! >= 1)

        realtime.events.emit(updated("rider_arrived", RIDER))
        runCurrent()
        assertEquals(TripStatus.RiderArrived, repo.activeTrip.value?.status)
        assertEquals(0, repo.activeTrip.value?.etaMinutes)

        realtime.events.emit(updated("on_trip", RIDER))
        runCurrent()
        val riding = repo.activeTrip.value!!
        assertEquals(TripStatus.OnTrip, riding.status)
        assertEquals(appRoute, riding.leg)

        realtime.events.emit(updated("completed", RIDER))
        runCurrent()
        assertEquals(TripStatus.Completed, repo.activeTrip.value?.status)
        assertEquals(destination.location, repo.activeTrip.value?.riderLocation)

        repo.finish(PaymentMethod.Cash, stars = 5, tags = setOf("polite"), note = "  Asante ")
        assertEquals(listOf(Rating(TRIP, 5, setOf("polite"), "Asante")), api.ratings)
        assertNull(repo.activeTrip.value)
        assertEquals(5, repo.history.value.first().stars)
        assertTrue(TRIP in closed)
    }

    @Test fun aMissedMessageIsCaughtByTheNextReRead() = runTest {
        val repo = repo()
        api.book = TripCall.Ok(BookedTrip(row("searching"), code = "4821", polyline = null))
        repo.request(pickup, destination, appRoute, fareKes = 200)
        runCurrent()
        api.rows[TRIP] = row("no_rider_found")
        advanceTimeBy(SupabaseTripRepository.POLL_MS + 1)
        assertEquals(TripStatus.NoRiderFound, repo.activeTrip.value?.status)
        repo.dismiss()
        assertNull(repo.activeTrip.value)
    }

    @Test fun reJoiningReReadsTheTrip() = runTest {
        val repo = repo()
        api.book = TripCall.Ok(BookedTrip(row("searching"), code = "4821", polyline = null))
        repo.request(pickup, destination, appRoute, fareKes = 200)
        runCurrent()
        api.rows[TRIP] = row("rider_on_the_way", riderId = RIDER)
        api.riderRow = RiderRow(id = RIDER, name = "Otieno", rating = 4.8)
        realtime.events.emit(RealtimeEvent.Joined)
        runCurrent()
        assertEquals(TripStatus.RiderOnTheWay, repo.activeTrip.value?.status)
        assertEquals(4.8, repo.activeTrip.value?.rider?.rating)
    }

    @Test fun openingTheAppShowsTheRideInProgress() = runTest {
        api.current = TripCall.Ok(row("on_trip", riderId = RIDER, code = null))
        api.riderRow = RiderRow(id = RIDER, name = "Otieno")
        val repo = repo()
        val trip = repo.activeTrip.value!!
        assertEquals(TripStatus.OnTrip, trip.status)
        assertEquals(-0.75, trip.destination.location.latitude, 1e-9)
        assertEquals("Otieno", trip.rider?.name)
        assertEquals(listOf("trip:$TRIP"), realtime.joined)
    }

    @Test fun aRideClosedOnThisPhoneIsNotOfferedAgain() = runTest {
        closed.add(TRIP)
        api.current = TripCall.Ok(row("completed", riderId = RIDER, completedAt = "2026-12-11T09:20:00Z"))
        val repo = repo()
        assertNull(repo.activeTrip.value)
    }

    @Test fun signingOutForgetsTheRide() = runTest {
        api.current = TripCall.Ok(row("searching"))
        val repo = repo()
        assertNotNull(repo.activeTrip.value)
        sessions.userId.value = null
        runCurrent()
        assertNull(repo.activeTrip.value)
    }

    @Test fun cancellingAsksTheServer() = runTest {
        val repo = repo()
        api.book = TripCall.Ok(BookedTrip(row("searching"), code = "4821", polyline = null))
        repo.request(pickup, destination, appRoute, fareKes = 200)
        repo.cancel()
        assertEquals(listOf(TRIP), api.cancelled)
        assertNull(repo.activeTrip.value)
    }

    @Test fun alreadyOnATripShowsThatTrip() = runTest {
        val repo = repo()
        api.book = TripCall.Refused("already_on_a_trip")
        api.current = TripCall.Ok(row("rider_on_the_way", riderId = RIDER))
        val trip = repo.request(pickup, destination, appRoute, fareKes = 200)
        assertEquals(TripStatus.RiderOnTheWay, trip.status)
    }

    @Test fun refusedBookingSaysWhy() = runTest {
        val repo = repo()
        api.book = TripCall.Refused("outside_service_area")
        try {
            repo.request(pickup, destination, appRoute, fareKes = 200)
            fail("expected a refusal")
        } catch (e: TripRequestException) {
            assertEquals("outside_service_area", e.code)
        }
        assertNull(repo.activeTrip.value)
    }

    private companion object {
        const val TRIP = "0b0e6f6a-3a51-4b3c-9d0e-2f1a7c9e5d11"
        const val RIDER = "77777777-7777-7777-7777-777777777777"
    }
}

data class Rating(val tripId: String, val stars: Int, val tags: Set<String>, val comment: String?)

class FakeTripsApi : TripsApi {
    var quote: TripCall<ServerQuote> = TripCall.Unreachable
    var book: TripCall<BookedTrip> = TripCall.Unreachable
    var current: TripCall<TripRow?> = TripCall.Ok(null)
    val rows = mutableMapOf<String, TripRow>()
    var riderRow: RiderRow? = null
    val cancelled = mutableListOf<String>()
    val ratings = mutableListOf<Rating>()

    override suspend fun quote(pickup: Place, destination: Place) = quote
    override suspend fun book(pickup: Place, destination: Place) = book
    override suspend fun current() = current
    override suspend fun trip(id: String): TripCall<TripRow> = rows[id]?.let { TripCall.Ok(it) } ?: TripCall.Unreachable
    override suspend fun history(): TripCall<List<TripRow>> = TripCall.Ok(emptyList())
    override suspend fun rider(tripId: String): TripCall<RiderRow?> = TripCall.Ok(riderRow)
    override suspend fun cancel(tripId: String): TripCall<Unit> {
        cancelled += tripId
        return TripCall.Ok(Unit)
    }
    override suspend fun rate(tripId: String, stars: Int, tags: Set<String>, comment: String?): TripCall<Unit> {
        ratings += Rating(tripId, stars, tags, comment)
        return TripCall.Ok(Unit)
    }
}

class FakeRealtime : RealtimeChannels {
    val events = MutableSharedFlow<RealtimeEvent>()
    val joined = mutableListOf<String>()
    override fun channel(name: String): Flow<RealtimeEvent> = flow {
        joined += name
        emitAll(events)
    }
}

class FakeSessions : SessionProvider {
    override val userId = MutableStateFlow<String?>("customer-1")
    override suspend fun accessToken(): String? = if (userId.value != null) "token" else null
}

class MemoryClosedTrips : ClosedTrips {
    private val ids = mutableSetOf<String>()
    override fun contains(tripId: String) = tripId in ids
    override fun add(tripId: String) {
        ids += tripId
    }
    override fun clear() = ids.clear()
}
