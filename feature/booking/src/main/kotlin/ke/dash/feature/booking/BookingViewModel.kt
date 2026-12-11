package ke.dash.feature.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.location.LocationRepository
import ke.dash.core.data.maps.places.RecentPlacesRepository
import ke.dash.core.data.maps.places.SavedPlacesRepository
import ke.dash.core.data.trip.BodaFare
import ke.dash.core.data.trip.FareQuote
import ke.dash.core.data.trip.FareQuotes
import ke.dash.core.data.trip.TripRepository
import ke.dash.core.maps.DashMapState
import ke.dash.core.maps.Geocoder
import ke.dash.core.maps.PlaceSearch
import ke.dash.core.maps.RouteService
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.Route
import ke.dash.core.model.ServiceArea
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Pickup + destination booking.
 *
 * The pickup comes from the phone's location ([useCurrentLocation], called by the screen once
 * permission and location services are on), from search, or from a tap on the map. If location
 * isn't available the screen reports why ([onLocationUnavailable]) and the user sets the pickup by hand.
 */
@HiltViewModel
class BookingViewModel @Inject constructor(
    private val placeSearch: PlaceSearch,
    private val geocoder: Geocoder,
    private val routeService: RouteService,
    private val locationRepository: LocationRepository,
    private val recentPlaces: RecentPlacesRepository,
    private val tripRepository: TripRepository,
    private val savedPlaces: SavedPlacesRepository,
    /** The server's price with the Dash backend; BodaFare on the phone without it. */
    private val fareQuotes: FareQuotes,
) : ViewModel() {

    private val _state = MutableStateFlow(BookingUiState())
    val state: StateFlow<BookingUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var routeJob: Job? = null
    private var locateJob: Job? = null
    private var mapPickJob: Job? = null

    init {
        _state.update {
            it.copy(
                map = it.map.copy(
                    camera = ServiceArea.centre,
                    zoom = ORIGIN_ZOOM,
                    onMapClick = ::onMapPointClicked,
                    cameraRequestId = it.map.cameraRequestId + 1,
                ),
            )
        }
        search("", debounce = false)
        viewModelScope.launch {
            try {
                savedPlaces.saved.collect { list -> _state.update { it.copy(saved = list) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No shortcuts is fine.
            }
        }
    }

    // region Search

    fun onQueryChanged(query: String) {
        _state.update { it.copy(query = query) }
        search(query, debounce = query.isNotBlank())
    }

    /** Debounced, and each new query cancels the previous search so results never arrive out of order. */
    private fun search(query: String, debounce: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounce) delay(SEARCH_DEBOUNCE_MS)
            _state.update { it.copy(isSearching = true) }
            val near = _state.value.pickup?.location ?: GeoPoint.MurangaTown
            val found = try {
                placeSearch.search(query.trim(), near)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            // With nothing typed, the user's recent places come first.
            val recent = if (query.isBlank()) loadRecent() else emptyList()
            val recentIds = recent.mapTo(HashSet()) { it.id }
            val results = recent + found.filterNot { it.id in recentIds }
            _state.update { it.copy(places = results, recentIds = recentIds, isSearching = false) }
        }
    }

    private suspend fun loadRecent(): List<Place> = try {
        recentPlaces.recent.first()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    private fun rememberPlace(place: Place) {
        viewModelScope.launch { runCatching { recentPlaces.add(place) } }
    }

    fun focusPickup() {
        if (_state.value.activeField == EditField.Pickup && _state.value.mapPickTarget == null) return
        _state.update { it.copy(activeField = EditField.Pickup, query = "", mapPickTarget = null) }
        search("", debounce = false)
    }

    /** Back from editing the pickup to the destination. */
    fun focusDestination() {
        if (_state.value.activeField == EditField.Destination && _state.value.mapPickTarget == null) return
        _state.update { it.copy(activeField = EditField.Destination, query = "", mapPickTarget = null) }
        search("", debounce = false)
    }

    /** A search result was tapped: it fills whichever field is being edited. */
    fun selectPlace(place: Place) {
        rememberPlace(place)
        if (_state.value.activeField == EditField.Pickup) setPickup(place, PickupSource.Chosen) else selectDestination(place)
    }

    // endregion

    // region Pickup

    /** Called when permission is granted and location is on (or the user taps "Use current location"). */
    fun useCurrentLocation() {
        locateJob?.cancel()
        _state.update { it.copy(isLocating = true, locationProblem = null, mapPickTarget = null) }
        locateJob = viewModelScope.launch {
            val fix = try {
                locationRepository.currentLocation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            when {
                fix == null -> showProblem(LocationProblem.NoFix)
                // We pick up around Murang'a only.
                !ServiceArea.contains(fix) -> showProblem(LocationProblem.OutsideServiceArea)
                else -> setPickup(Place(CURRENT_LOCATION_ID, "Current location", "", fix), PickupSource.CurrentLocation)
            }
        }
    }

    /** Permission denied, location off, or no fix. The user can still choose a pickup by hand. */
    fun onLocationUnavailable(problem: LocationProblem) {
        locateJob?.cancel()
        showProblem(problem)
    }

    private fun showProblem(problem: LocationProblem) {
        _state.update {
            val needsPickup = it.pickup == null
            it.copy(
                isLocating = false,
                locationProblem = problem,
                activeField = if (needsPickup) EditField.Pickup else it.activeField,
                query = if (needsPickup && it.activeField != EditField.Pickup) "" else it.query,
            )
        }
        if (_state.value.pickup == null) search(_state.value.query, debounce = false)
    }

    fun dismissLocationProblem() {
        _state.update { it.copy(locationProblem = null) }
    }

    fun startChoosingOnMap(target: MapPickTarget) {
        if (target == MapPickTarget.Pickup) locateJob?.cancel()
        searchJob?.cancel()
        _state.update {
            it.copy(
                mapPickTarget = target,
                locationProblem = null,
                isLocating = false,
                isSearching = false,
                activeField = if (target == MapPickTarget.Pickup) EditField.Pickup else EditField.Destination,
            )
        }
    }

    fun cancelMapPick() {
        mapPickJob?.cancel()
        _state.update { it.copy(mapPickTarget = null) }
    }

    private fun onMapPointClicked(point: GeoPoint) {
        val s = _state.value
        // Without an explicit "Choose on map", a tap fills the field being edited.
        val target = s.mapPickTarget
            ?: if (s.activeField == EditField.Pickup) MapPickTarget.Pickup else MapPickTarget.Destination
        if (target == MapPickTarget.Pickup) {
            locateJob?.cancel()
            if (!ServiceArea.contains(point)) {
                _state.update { it.copy(mapPickTarget = null) }
                showProblem(LocationProblem.OutsideServiceArea)
                return
            }
        }
        mapPickJob?.cancel()
        mapPickJob = viewModelScope.launch {
            val place = try {
                geocoder.reverse(point)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: Place(PICKED_ID, "Dropped pin", "Picked on the map", point)
            // Keep the exact tapped point, even if the geocoder snapped to a nearby place.
            val picked = place.copy(location = point)
            if (target == MapPickTarget.Pickup) setPickup(picked, PickupSource.Chosen) else selectDestination(picked)
        }
    }

    private fun setPickup(place: Place, source: PickupSource) {
        if (source == PickupSource.Chosen) locateJob?.cancel()
        searchJob?.cancel()
        _state.update {
            it.copy(
                pickup = place,
                pickupSource = source,
                isLocating = false,
                locationProblem = null,
                mapPickTarget = null,
                activeField = EditField.Destination,
                query = "",
                isSearching = false,
                map = it.map.copy(
                    userLocation = if (source == PickupSource.CurrentLocation) place.location else it.map.userLocation,
                ),
            )
        }
        val destination = _state.value.selectedDestination
        if (destination != null) {
            selectDestination(destination)
        } else {
            _state.update {
                it.copy(
                    map = it.map.copy(
                        camera = place.location,
                        zoom = ORIGIN_ZOOM,
                        markers = if (source == PickupSource.Chosen) listOf(place.location) else emptyList(),
                        route = null,
                        cameraRequestId = it.map.cameraRequestId + 1,
                    ),
                )
            }
            search("", debounce = false)
        }
    }

    // endregion

    // region Destination and route

    fun selectDestination(place: Place) {
        searchJob?.cancel()
        routeJob?.cancel()
        val pickup = _state.value.pickup
        if (pickup == null) {
            // No pickup yet: show the destination and wait for one. No fare without a route.
            _state.update {
                it.copy(
                    selectedDestination = place,
                    activeField = EditField.Destination,
                    mapPickTarget = null,
                    query = "",
                    isSearching = false,
                    route = null,
                    routeStatus = RouteStatus.Idle,
                    distanceKm = null,
                    etaMinutes = null,
                    fareKes = null,
                    map = it.map.copy(
                        markers = listOf(place.location),
                        route = null,
                        camera = place.location,
                        zoom = ORIGIN_ZOOM,
                        cameraRequestId = it.map.cameraRequestId + 1,
                    ),
                )
            }
            return
        }
        val origin = pickup.location
        _state.update {
            it.copy(
                selectedDestination = place,
                activeField = EditField.Destination,
                mapPickTarget = null,
                query = "",
                isSearching = false,
                route = null,
                routeStatus = RouteStatus.Loading,
                distanceKm = null,
                etaMinutes = null,
                fareKes = null,
                map = it.map.copy(
                    markers = listOf(origin, place.location),
                    route = null,
                    camera = midpoint(origin, place.location),
                    zoom = 12.0,
                    cameraRequestId = it.map.cameraRequestId + 1,
                ),
            )
        }
        loadRoute(pickup, place)
    }

    /** "Try again" after a failed route. */
    fun retryRoute() {
        val destination = _state.value.selectedDestination ?: return
        selectDestination(destination)
    }

    /** Draws the road route, then asks for the price (the server's, with the Dash backend). */
    private fun loadRoute(pickup: Place, destination: Place) {
        routeJob?.cancel()
        routeJob = viewModelScope.launch {
            val route = try {
                routeService.route(pickup.location, destination.location)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (route == null) {
                _state.update { it.withRoute(null, null) }
                return@launch
            }
            _state.update { it.copy(map = it.map.showing(route)) }
            val quote = try {
                fareQuotes.quote(pickup, destination, route)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FareQuote.Unavailable
            }
            _state.update { it.withRoute(route, quote) }
        }
    }

    private fun BookingUiState.withRoute(route: Route?, quote: FareQuote?): BookingUiState {
        if (route == null || quote == null || quote is FareQuote.Unavailable || quote is FareQuote.OutsideArea) {
            return copy(route = null, routeStatus = RouteStatus.Failed, map = map.copy(route = null))
        }
        // The server's road route when it sent one: that's the distance the fare is for.
        val shown = (quote as? FareQuote.Ready)?.route ?: route
        return copy(
            route = shown,
            routeStatus = if (quote is FareQuote.TooFar) RouteStatus.TooFar else RouteStatus.Ready,
            distanceKm = shown.distanceMeters / 1000.0,
            etaMinutes = BodaFare.etaMinutes(shown.durationSeconds),
            fareKes = (quote as? FareQuote.Ready)?.fareKes,
            map = if (shown === route) map else map.showing(shown),
        )
    }

    private fun DashMapState.showing(route: Route) = copy(
        route = route,
        camera = midpoint(route.origin, route.destination),
        zoom = zoomFor(route.distanceMeters),
        cameraRequestId = cameraRequestId + 1,
    )

    fun clearDestination() {
        routeJob?.cancel()
        val s = _state.value
        val centre = s.pickup?.location ?: GeoPoint.MurangaTown
        val pickupMarker = s.pickup?.takeIf { s.pickupSource == PickupSource.Chosen }?.location
        _state.update {
            it.copy(
                selectedDestination = null,
                activeField = EditField.Destination,
                mapPickTarget = null,
                route = null,
                routeStatus = RouteStatus.Idle,
                distanceKm = null,
                etaMinutes = null,
                fareKes = null,
                query = "",
                map = it.map.copy(
                    camera = centre,
                    zoom = ORIGIN_ZOOM,
                    markers = listOfNotNull(pickupMarker),
                    route = null,
                    cameraRequestId = it.map.cameraRequestId + 1,
                ),
            )
        }
        search("", debounce = false)
    }

    /** Books the quoted ride. [BookingUiState.tripStarted] then tells the screen to open the trip. */
    fun requestRide() {
        val s = _state.value
        if (!s.canRequest) return
        val pickup = s.pickup ?: return
        val destination = s.selectedDestination ?: return
        val route = s.route ?: return
        val fare = s.fareKes ?: return
        _state.update { it.copy(isRequested = true) }
        viewModelScope.launch {
            val ok = try {
                tripRepository.request(pickup, destination, route, fare)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            _state.update { it.copy(isRequested = false, tripStarted = ok, requestFailed = !ok) }
        }
    }

    /** The screen has opened the trip (or shown the error). */
    fun onTripStartHandled() {
        _state.update { it.copy(tripStarted = false, requestFailed = false) }
    }

    // endregion

    companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
        internal const val CURRENT_LOCATION_ID = "current-location"
        private const val PICKED_ID = "picked"
        private const val ORIGIN_ZOOM = 14.0

        /** Rough zoom that fits a trip of this length on a phone screen. */
        internal fun zoomFor(distanceMeters: Int): Double = when {
            distanceMeters < 2_000 -> 14.5
            distanceMeters < 5_000 -> 13.5
            distanceMeters < 12_000 -> 12.5
            distanceMeters < 25_000 -> 11.5
            distanceMeters < 50_000 -> 10.5
            else -> 9.0
        }

        private fun midpoint(a: GeoPoint, b: GeoPoint) =
            GeoPoint((a.latitude + b.latitude) / 2, (a.longitude + b.longitude) / 2)
    }
}
