@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.home

import ke.dash.core.data.location.LocationRepository
import ke.dash.core.data.trip.TripRepository
import ke.dash.core.maps.PlaceSearch
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.PaymentMethod
import ke.dash.core.model.Place
import ke.dash.core.model.Route
import ke.dash.core.model.Trip
import ke.dash.core.model.TripStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    /** Near Mukuyu, inside the service area. */
    private val mukuyu = GeoPoint(-0.7300, 37.1600)
    private val westlands = GeoPoint(-1.2676, 36.8108) // Nairobi: outside the service area

    private val murangaTown = Place("m", "Murang'a Town Centre", "Murang'a County", GeoPoint(-0.7196, 37.1526))
    private val stage = Place("s", "Mukuyu Bus Station", "Stage", GeoPoint(-0.7302, 37.1603))
    private val kenol = Place("k", "Kenol", "Town or village", GeoPoint(-0.9930, 37.1400))

    private class FakeLocation(var fix: GeoPoint?) : LocationRepository {
        var calls = 0
        override suspend fun currentLocation(): GeoPoint? { calls++; delay(100); return fix }
    }

    private class FakeSearch(private val places: List<Place>) : PlaceSearch {
        override suspend fun search(query: String, near: GeoPoint?): List<Place> = places
    }

    private class FakeTrips : TripRepository {
        override val activeTrip = MutableStateFlow<Trip?>(null)
        override val history = MutableStateFlow<List<Trip>>(emptyList())
        override suspend fun request(pickup: Place, destination: Place, quote: Route, fareKes: Int): Trip = error("not used")
        override suspend fun cancel() = Unit
        override suspend fun finish(payment: PaymentMethod, stars: Int?, tags: Set<String>, note: String) = Unit
        override fun dismiss() = Unit
    }

    private val trips = FakeTrips()
    private val location = FakeLocation(mukuyu)
    private val search = FakeSearch(listOf(kenol, murangaTown, stage))
    private lateinit var vm: HomeViewModel

    @Before fun setUp() { Dispatchers.setMain(dispatcher); vm = HomeViewModel(location, search, trips) }
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun startsAtMurangaWithoutUserDot() {
        assertEquals(GeoPoint.MurangaTown, vm.state.value.map.camera)
        assertNull(vm.state.value.map.userLocation)
    }

    @Test fun grantedCentresOnUser() = runTest(dispatcher) {
        vm.onLocationAccess(granted = true)
        assertTrue(vm.state.value.isLocating)
        advanceUntilIdle()
        val map = vm.state.value.map
        assertEquals(mukuyu, map.userLocation)
        assertEquals(mukuyu, map.camera)
        assertEquals(HomeViewModel.USER_ZOOM, map.zoom, 0.0)
        assertEquals(1L, map.cameraRequestId)
        assertFalse(vm.state.value.isLocating)
    }

    @Test fun deniedNeverAsksForLocation() = runTest(dispatcher) {
        vm.onLocationAccess(granted = false)
        vm.locate()
        advanceUntilIdle()
        assertEquals(LocationAccess.Denied, vm.state.value.access)
        assertEquals(0, location.calls)
    }

    @Test fun noFixShowsUnavailable() = runTest(dispatcher) {
        location.fix = null
        vm.onLocationAccess(granted = true)
        advanceUntilIdle()
        assertTrue(vm.state.value.locationUnavailable)
        assertEquals(GeoPoint.MurangaTown, vm.state.value.map.camera)
    }

    @Test fun repeatedGrantDoesNotRelocate() = runTest(dispatcher) {
        vm.onLocationAccess(true)
        advanceUntilIdle()
        vm.onLocationAccess(true) // e.g. every onResume
        advanceUntilIdle()
        assertEquals(1, location.calls)
    }

    @Test fun recenterReusesLastFixAndBumpsRequest() = runTest(dispatcher) {
        vm.onLocationAccess(true)
        advanceUntilIdle()
        vm.recenter()
        assertEquals(2L, vm.state.value.map.cameraRequestId)
        assertEquals(1, location.calls)
    }

    @Test fun showsTwoSuggestionsBeforeAnyFix() = runTest(dispatcher) {
        advanceUntilIdle()
        assertEquals(2, vm.state.value.suggestions.size)
    }

    @Test fun suggestionsAreNearestFirstAfterFix() = runTest(dispatcher) {
        vm.onLocationAccess(true)
        advanceUntilIdle()
        assertEquals(listOf(stage, murangaTown), vm.state.value.suggestions)
    }

    @Test fun userOutsideServiceAreaKeepsMapOnMuranga() = runTest(dispatcher) {
        location.fix = westlands
        vm.onLocationAccess(true)
        advanceUntilIdle()
        val s = vm.state.value
        assertTrue(s.isOutsideServiceArea)
        assertEquals(westlands, s.map.userLocation)
        assertEquals(GeoPoint.MurangaTown, s.map.camera)

        vm.recenter()
        assertEquals(GeoPoint.MurangaTown, vm.state.value.map.camera)
    }

    @Test fun activeTripShowsOnHome() = runTest(dispatcher) {
        val trip = Trip(
            id = "t", status = TripStatus.RiderOnTheWay, pickup = stage, destination = kenol, fareKes = 950,
            distanceMeters = 30_000, durationSeconds = 2_000, code = "4729", requestedAtMillis = 0,
        )
        trips.activeTrip.value = trip
        advanceUntilIdle()
        assertEquals(trip, vm.state.value.activeTrip)
        trips.activeTrip.value = null
        advanceUntilIdle()
        assertNull(vm.state.value.activeTrip)
    }
}
