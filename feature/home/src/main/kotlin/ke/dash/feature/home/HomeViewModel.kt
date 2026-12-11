package ke.dash.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.location.LocationRepository
import ke.dash.core.data.trip.TripRepository
import ke.dash.core.maps.DashMapState
import ke.dash.core.maps.PlaceSearch
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.ServiceArea
import ke.dash.core.model.Trip
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LocationAccess { Unknown, Granted, Denied }

@Immutable
data class HomeUiState(
    val access: LocationAccess = LocationAccess.Unknown,
    val map: DashMapState = DashMapState(),
    val isLocating: Boolean = false,
    /** Permission granted but no fix (location switched off, no signal). */
    val locationUnavailable: Boolean = false,
    /** The user is further than [ServiceArea.RADIUS_KM] km from Murang'a Town: the map stays on Murang'a. */
    val isOutsideServiceArea: Boolean = false,
    /** Places shown under "Where to?", nearest first. Replaced by real ride history once the backend exists. */
    val suggestions: List<Place> = emptyList(),
    /** A ride in progress: Home shows a card that reopens it. */
    val activeTrip: Trip? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val locationRepository: LocationRepository,
    private val placeSearch: PlaceSearch,
    private val tripRepository: TripRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()
    private var locateJob: Job? = null
    private var suggestionsJob: Job? = null

    init {
        loadSuggestions(near = null)
        viewModelScope.launch {
            tripRepository.activeTrip.collect { trip -> _state.update { it.copy(activeTrip = trip?.takeIf(Trip::isActive)) } }
        }
    }

    fun onLocationAccess(granted: Boolean) {
        val access = if (granted) LocationAccess.Granted else LocationAccess.Denied
        if (_state.value.access == access) return
        _state.update { it.copy(access = access) }
        if (granted) locate()
    }

    /** "My location" button: re-centre on the last fix, or look again if we have none. Never leaves Murang'a. */
    fun recenter() {
        val user = _state.value.map.userLocation
        when {
            user == null -> locate()
            ServiceArea.contains(user) -> moveCamera(user, USER_ZOOM)
            else -> moveCamera(ServiceArea.centre, ServiceArea.DEFAULT_ZOOM)
        }
    }

    fun locate() {
        if (_state.value.access != LocationAccess.Granted || locateJob?.isActive == true) return
        _state.update { it.copy(isLocating = true, locationUnavailable = false) }
        locateJob = viewModelScope.launch {
            val fix = locationRepository.currentLocation()
            _state.update { it.copy(isLocating = false, locationUnavailable = fix == null) }
            if (fix != null) {
                val inside = ServiceArea.contains(fix)
                _state.update { it.copy(map = it.map.copy(userLocation = fix), isOutsideServiceArea = !inside) }
                // The map always stays on Murang'a: it only follows the user inside the service area.
                if (inside) {
                    moveCamera(fix, USER_ZOOM)
                    loadSuggestions(near = fix)
                }
            }
        }
    }

    private fun loadSuggestions(near: GeoPoint?) {
        suggestionsJob?.cancel()
        suggestionsJob = viewModelScope.launch {
            val places = runCatching { placeSearch.search(query = "", near = near) }.getOrDefault(emptyList())
            val sorted = if (near == null) places else places.sortedBy { it.location.roughDistanceTo(near) }
            _state.update { it.copy(suggestions = sorted.take(MAX_SUGGESTIONS)) }
        }
    }

    private fun moveCamera(target: GeoPoint, zoom: Double) = _state.update {
        it.copy(map = it.map.copy(camera = target, zoom = zoom, cameraRequestId = it.map.cameraRequestId + 1))
    }

    companion object {
        const val USER_ZOOM = 16.0
        private const val MAX_SUGGESTIONS = 2
    }
}

/** Good enough for ordering nearby places; not for fares or ETAs. */
private fun GeoPoint.roughDistanceTo(other: GeoPoint): Double {
    val dLat = latitude - other.latitude
    val dLon = (longitude - other.longitude) * kotlin.math.cos(Math.toRadians(latitude))
    return dLat * dLat + dLon * dLon
}
