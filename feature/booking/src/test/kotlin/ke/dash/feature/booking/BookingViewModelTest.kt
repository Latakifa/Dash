@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.booking

import ke.dash.core.data.location.LocationRepository
import ke.dash.core.data.maps.places.RecentPlacesRepository
import ke.dash.core.data.maps.places.SavedPlacesRepository
import ke.dash.core.model.SavedKind
import ke.dash.core.model.SavedPlace
import ke.dash.core.data.trip.LocalFareQuotes
import ke.dash.core.data.trip.TripRepository
import ke.dash.core.model.PaymentMethod
import ke.dash.core.model.Trip
import ke.dash.core.model.TripStatus
import ke.dash.core.maps.Geocoder
import ke.dash.core.maps.PlaceSearch
import ke.dash.core.maps.RouteService
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.Route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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

class BookingViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private val murangaStage = GeoPoint(-0.7210, 37.1530)
    private val kenol = Place("k", "Kenol", "Murang'a County", GeoPoint(-0.9930, 37.1400))
    private val hospital = Place("h", "Murang'a Level 5 Hospital", "Murang'a Town", GeoPoint(-0.7160, 37.1500))

    private class FakeLocation(var fix: GeoPoint?) : LocationRepository {
        var calls = 0
        override suspend fun currentLocation(): GeoPoint? { calls++; delay(100); return fix }
    }

    private class FakeSearch(private val places: List<Place>) : PlaceSearch {
        override suspend fun search(query: String, near: GeoPoint?): List<Place> = places
    }

    private class FakeGeocoder : Geocoder {
        override suspend fun reverse(point: GeoPoint): Place? = Place("g", "Near the stage", "Murang'a", point)
    }

    private class FakeRoutes : RouteService {
        val requests = mutableListOf<Pair<GeoPoint, GeoPoint>>()
        override suspend fun route(origin: GeoPoint, destination: GeoPoint): Route {
            requests += origin to destination
            return Route(origin, destination, distanceMeters = 3_000, durationSeconds = 420, path = listOf(origin, destination))
        }
    }

    private class FakeRecent : RecentPlacesRepository {
        val flow = MutableStateFlow<List<Place>>(emptyList())
        override val recent: Flow<List<Place>> = flow
        override suspend fun add(place: Place) { flow.value = listOf(place) + flow.value.filterNot { it.id == place.id } }
        override suspend fun clear() { flow.value = emptyList() }
    }

    private val location = FakeLocation(murangaStage)
    private val recent = FakeRecent()

    private class FakeTrips : TripRepository {
        override val activeTrip = MutableStateFlow<Trip?>(null)
        override val history = MutableStateFlow<List<Trip>>(emptyList())
        var requested: Trip? = null
        override suspend fun request(pickup: Place, destination: Place, quote: Route, fareKes: Int): Trip =
            Trip("t", TripStatus.Searching, pickup, destination, fareKes, quote.distanceMeters, quote.durationSeconds, "1234", 0)
                .also { requested = it; activeTrip.value = it }
        override suspend fun cancel() = Unit
        override suspend fun finish(payment: PaymentMethod, stars: Int?, tags: Set<String>, note: String) = Unit
        override fun dismiss() = Unit
    }

    private val trips = FakeTrips()

    private class FakeSaved : SavedPlacesRepository {
        override val saved = MutableStateFlow<List<SavedPlace>>(emptyList())
        override suspend fun save(kind: SavedKind, label: String, place: Place, id: String?) =
            SavedPlace(id ?: "s", kind, label, place).also { saved.value = saved.value + it }
        override suspend fun remove(id: String) = Unit
        override suspend fun clear() = Unit
    }

    private val savedPlaces = FakeSaved()
    private val routes = FakeRoutes()
    private lateinit var vm: BookingViewModel

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = BookingViewModel(FakeSearch(listOf(kenol, hospital)), FakeGeocoder(), routes, location, recent, trips, savedPlaces, LocalFareQuotes())
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun startsWithoutPickupAndCannotRequest() = runTest(dispatcher) {
        advanceUntilIdle()
        val s = vm.state.value
        assertNull(s.pickup)
        assertFalse(s.canRequest)
        assertEquals(0, location.calls) // the screen asks for permission first
    }

    @Test fun currentLocationBecomesPickup() = runTest(dispatcher) {
        vm.useCurrentLocation()
        assertTrue(vm.state.value.isLocating)
        advanceUntilIdle()
        val s = vm.state.value
        assertFalse(s.isLocating)
        assertEquals(murangaStage, s.pickup?.location)
        assertEquals(PickupSource.CurrentLocation, s.pickupSource)
        assertEquals(murangaStage, s.map.userLocation)
        assertEquals(EditField.Destination, s.activeField)
    }

    @Test fun noFixShowsProblemAndOpensPickupField() = runTest(dispatcher) {
        location.fix = null
        vm.useCurrentLocation()
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(LocationProblem.NoFix, s.locationProblem)
        assertNull(s.pickup)
        assertEquals(EditField.Pickup, s.activeField)
    }

    @Test fun fixOutsideKenyaIsRejected() = runTest(dispatcher) {
        location.fix = GeoPoint(51.5, -0.12) // London
        vm.useCurrentLocation()
        advanceUntilIdle()
        assertEquals(LocationProblem.OutsideServiceArea, vm.state.value.locationProblem)
        assertNull(vm.state.value.pickup)
    }

    @Test fun deniedPermissionStillLetsUserChoosePickup() = runTest(dispatcher) {
        vm.onLocationUnavailable(LocationProblem.PermissionDenied)
        advanceUntilIdle()
        assertEquals(LocationProblem.PermissionDenied, vm.state.value.locationProblem)
        assertEquals(EditField.Pickup, vm.state.value.activeField)

        vm.selectPlace(hospital)
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(hospital, s.pickup)
        assertEquals(PickupSource.Chosen, s.pickupSource)
        assertNull(s.locationProblem)
        assertEquals(EditField.Destination, s.activeField)
    }

    @Test fun destinationBeforePickupWaitsThenRoutesFromPickup() = runTest(dispatcher) {
        vm.selectDestination(kenol)
        advanceUntilIdle()
        assertEquals(RouteStatus.Idle, vm.state.value.routeStatus)
        assertTrue(routes.requests.isEmpty())
        assertFalse(vm.state.value.canRequest)

        vm.focusPickup()
        vm.selectPlace(hospital)
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(RouteStatus.Ready, s.routeStatus)
        assertEquals(hospital.location to kenol.location, routes.requests.last())
        assertTrue(s.canRequest)
        assertTrue(s.showsRideSheet)
    }

    @Test fun choosePickupOnMap() = runTest(dispatcher) {
        vm.startChoosingOnMap(MapPickTarget.Pickup)
        assertEquals(MapPickTarget.Pickup, vm.state.value.mapPickTarget)
        val tapped = GeoPoint(-0.7200, 37.1510)
        vm.state.value.map.onMapClick!!.invoke(tapped)
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(tapped, s.pickup?.location)
        assertEquals("Near the stage", s.pickup?.name)
        assertNull(s.mapPickTarget)
        assertEquals(listOf(tapped), s.map.markers)
    }

    @Test fun choosingPickupCancelsPendingLocationLookup() = runTest(dispatcher) {
        vm.useCurrentLocation()
        vm.focusPickup()
        vm.selectPlace(hospital) // before the fix arrives
        advanceUntilIdle()
        assertEquals(hospital, vm.state.value.pickup)
        assertEquals(PickupSource.Chosen, vm.state.value.pickupSource)
    }

    @Test fun changingPickupReroutes() = runTest(dispatcher) {
        vm.useCurrentLocation()
        advanceUntilIdle()
        vm.selectDestination(kenol)
        advanceUntilIdle()
        assertEquals(murangaStage to kenol.location, routes.requests.last())

        vm.focusPickup()
        assertFalse(vm.state.value.showsRideSheet)
        vm.selectPlace(hospital)
        advanceUntilIdle()
        assertEquals(hospital.location to kenol.location, routes.requests.last())
        assertTrue(vm.state.value.showsRideSheet)
    }

    @Test fun pickedPlacesComeBackFirstAsRecent() = runTest(dispatcher) {
        vm.selectPlace(hospital) // destination
        advanceUntilIdle()
        vm.clearDestination()
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(hospital, s.places.first())
        assertTrue(hospital.id in s.recentIds)
        assertEquals(1, s.places.count { it.id == hospital.id })
    }

    @Test fun requestRideBooksTheQuotedTrip() = runTest(dispatcher) {
        vm.useCurrentLocation()
        advanceUntilIdle()
        vm.selectDestination(hospital)
        advanceUntilIdle()
        assertTrue(vm.state.value.canRequest)
        vm.requestRide()
        advanceUntilIdle()
        assertTrue(vm.state.value.tripStarted)
        assertEquals(hospital, trips.requested?.destination)
        assertEquals(vm.state.value.fareKes, trips.requested?.fareKes)
        vm.onTripStartHandled()
        assertFalse(vm.state.value.tripStarted)
    }

    @Test fun savedPlacesBecomeShortcuts() = runTest(dispatcher) {
        savedPlaces.save(SavedKind.Home, "Home", hospital, null)
        advanceUntilIdle()
        assertEquals(listOf("Home"), vm.state.value.saved.map { it.label })
    }

    @Test fun dismissHidesProblem() = runTest(dispatcher) {
        vm.onLocationUnavailable(LocationProblem.ServicesOff)
        vm.dismissLocationProblem()
        assertNull(vm.state.value.locationProblem)
    }
}
