@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.core.data.trip

import ke.dash.core.maps.RouteService
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.PaymentMethod
import ke.dash.core.model.Place
import ke.dash.core.model.Route
import ke.dash.core.model.TripStatus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FakeTripRepositoryTest {
    private val pickup = Place("p", "Murang'a Bus Park", "", GeoPoint(-0.7210, 37.1530))
    private val destination = Place("d", "Kenol", "", GeoPoint(-0.9930, 37.1400))
    private val quote = Route(pickup.location, destination.location, 33_300, 2_040, listOf(pickup.location, destination.location))

    private object StraightRoutes : RouteService {
        override suspend fun route(origin: GeoPoint, destination: GeoPoint) =
            Route(origin, destination, 900, 180, listOf(origin, destination))
    }

    private val timing = FakeTripRepository.Timing(searchMs = 1_000, approachMs = 4_000, waitAtPickupMs = 1_000, rideMs = 4_000, tickMs = 1_000)

    private fun TestScope.repo() = FakeTripRepository(StraightRoutes, this, timing, Random(7), { currentTime })

    @Test fun goesThroughEveryStageInOrder() = runTest {
        val repo = repo()
        val trip = repo.request(pickup, destination, quote, fareKes = 950)
        assertEquals(TripStatus.Searching, repo.activeTrip.value?.status)
        assertEquals(4, trip.code.length)

        advanceTimeBy(1_001); runCurrent()
        val arriving = repo.activeTrip.value!!
        assertEquals(TripStatus.RiderOnTheWay, arriving.status)
        assertNotNull(arriving.rider)
        assertTrue(arriving.etaMinutes!! >= 1)

        advanceTimeBy(4_000); runCurrent()
        assertEquals(TripStatus.RiderArrived, repo.activeTrip.value?.status)
        assertEquals(pickup.location, repo.activeTrip.value?.riderLocation)

        advanceTimeBy(1_000); runCurrent()
        assertEquals(TripStatus.OnTrip, repo.activeTrip.value?.status)

        advanceUntilIdle()
        val done = repo.activeTrip.value!!
        assertEquals(TripStatus.Completed, done.status)
        assertEquals(destination.location, done.riderLocation)
        assertEquals(0, done.etaMinutes)
    }

    @Test fun cancelWhileSearchingStopsEverything() = runTest {
        val repo = repo()
        repo.request(pickup, destination, quote, 950)
        repo.cancel()
        advanceUntilIdle()
        assertNull(repo.activeTrip.value)
    }

    @Test fun cannotCancelOnceRiding() = runTest {
        val repo = repo()
        repo.request(pickup, destination, quote, 950)
        advanceTimeBy(6_500); runCurrent()
        assertEquals(TripStatus.OnTrip, repo.activeTrip.value?.status)
        repo.cancel()
        assertEquals(TripStatus.OnTrip, repo.activeTrip.value?.status)
    }

    @Test fun finishMovesTheTripToHistory() = runTest {
        val repo = repo()
        repo.request(pickup, destination, quote, 950)
        advanceUntilIdle()
        repo.finish(PaymentMethod.Cash, stars = 5, tags = setOf("Safe riding"), note = "")
        assertNull(repo.activeTrip.value)
        assertEquals(5, repo.history.value.single().stars)
    }

    @Test fun pointAtWalksThePathByDistance() {
        val route = Route(GeoPoint(0.0, 0.0), GeoPoint(0.0, 0.02), 2_000, 200, listOf(GeoPoint(0.0, 0.0), GeoPoint(0.0, 0.01), GeoPoint(0.0, 0.02)))
        assertEquals(0.01, route.pointAt(0.5f).longitude, 1e-6)
        assertEquals(GeoPoint(0.0, 0.02), route.pointAt(1f))
    }
}
