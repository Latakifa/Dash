package ke.dash.feature.booking

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.location.LocationRepository
import ke.dash.core.data.maps.places.SavedPlacesRepository
import ke.dash.core.maps.DashMapState
import ke.dash.core.maps.Geocoder
import ke.dash.core.maps.PlaceSearch
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.SavedKind
import ke.dash.core.model.SavedPlace
import ke.dash.core.model.ServiceArea
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What is being set: a new or existing Home, Work or other place. */
@Immutable
data class SavedEdit(
    val kind: SavedKind,
    /** Set when changing an existing place. */
    val id: String? = null,
    /** The name of an "other" place, typed by the customer. */
    val label: String = "",
)

@Immutable
data class SavedPlacesUiState(
    val saved: List<SavedPlace> = emptyList(),
    val edit: SavedEdit? = null,
    val query: String = "",
    val results: List<Place> = emptyList(),
    val isSearching: Boolean = false,
    val isLocating: Boolean = false,
    val locationProblem: LocationProblem? = null,
    /** Choosing on the map: the next tap proposes [pendingPick]. */
    val isPickingOnMap: Boolean = false,
    val pendingPick: Place? = null,
    val map: DashMapState = DashMapState(),
) {
    val home: SavedPlace? get() = saved.firstOrNull { it.kind == SavedKind.Home }
    val work: SavedPlace? get() = saved.firstOrNull { it.kind == SavedKind.Work }
    val others: List<SavedPlace> get() = saved.filter { it.kind == SavedKind.Other }
}

@HiltViewModel
class SavedPlacesViewModel @Inject constructor(
    private val savedPlaces: SavedPlacesRepository,
    private val placeSearch: PlaceSearch,
    private val geocoder: Geocoder,
    private val locationRepository: LocationRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SavedPlacesUiState())
    val state: StateFlow<SavedPlacesUiState> = _state.asStateFlow()
    private var searchJob: Job? = null
    private var locateJob: Job? = null

    init {
        viewModelScope.launch {
            savedPlaces.saved.collect { list -> _state.update { it.copy(saved = list) } }
        }
        _state.update { it.copy(map = it.map.copy(onMapClick = ::onMapClick)) }
    }

    fun startEdit(kind: SavedKind, existing: SavedPlace? = null) {
        _state.update {
            it.copy(
                edit = SavedEdit(kind, existing?.id, existing?.label?.takeIf { kind == SavedKind.Other }.orEmpty()),
                query = "", locationProblem = null, isPickingOnMap = false, pendingPick = null,
            )
        }
        search("", debounce = false)
    }

    fun cancelEdit() {
        searchJob?.cancel()
        locateJob?.cancel()
        _state.update { it.copy(edit = null, query = "", results = emptyList(), isLocating = false, isPickingOnMap = false, pendingPick = null, locationProblem = null) }
    }

    fun onLabelChanged(label: String) {
        _state.update { s -> s.copy(edit = s.edit?.copy(label = label.take(40))) }
    }

    fun onQueryChanged(query: String) {
        _state.update { it.copy(query = query) }
        search(query, debounce = query.isNotBlank())
    }

    private fun search(query: String, debounce: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounce) delay(BookingViewModel.SEARCH_DEBOUNCE_MS)
            _state.update { it.copy(isSearching = true) }
            val found = try {
                placeSearch.search(query.trim(), ServiceArea.centre)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            _state.update { it.copy(results = found, isSearching = false) }
        }
    }

    fun choose(place: Place) {
        val edit = _state.value.edit ?: return
        viewModelScope.launch {
            runCatching { savedPlaces.save(edit.kind, edit.label, place, edit.id) }
            cancelEdit()
        }
    }

    /** Called once location permission and services are on. */
    fun useCurrentLocation() {
        locateJob?.cancel()
        _state.update { it.copy(isLocating = true, locationProblem = null) }
        locateJob = viewModelScope.launch {
            val fix = try {
                locationRepository.currentLocation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            when {
                fix == null -> _state.update { it.copy(isLocating = false, locationProblem = LocationProblem.NoFix) }
                !ServiceArea.contains(fix) -> _state.update { it.copy(isLocating = false, locationProblem = LocationProblem.OutsideServiceArea) }
                else -> {
                    val place = nameFor(fix)
                    _state.update { it.copy(isLocating = false) }
                    choose(place)
                }
            }
        }
    }

    fun onLocationUnavailable(problem: LocationProblem) {
        locateJob?.cancel()
        _state.update { it.copy(isLocating = false, locationProblem = problem) }
    }

    fun startMapPick() {
        _state.update {
            it.copy(
                isPickingOnMap = true, pendingPick = null, locationProblem = null,
                map = it.map.copy(camera = ServiceArea.centre, zoom = ServiceArea.DEFAULT_ZOOM, markers = emptyList(), cameraRequestId = it.map.cameraRequestId + 1),
            )
        }
    }

    fun cancelMapPick() {
        _state.update { it.copy(isPickingOnMap = false, pendingPick = null, map = it.map.copy(markers = emptyList())) }
    }

    private fun onMapClick(point: GeoPoint) {
        if (!_state.value.isPickingOnMap) return
        if (!ServiceArea.contains(point)) {
            _state.update { it.copy(locationProblem = LocationProblem.OutsideServiceArea) }
            return
        }
        viewModelScope.launch {
            val place = nameFor(point)
            _state.update { it.copy(pendingPick = place, locationProblem = null, map = it.map.copy(markers = listOf(point))) }
        }
    }

    fun confirmMapPick() {
        val place = _state.value.pendingPick ?: return
        choose(place)
    }

    fun remove(id: String) {
        viewModelScope.launch { runCatching { savedPlaces.remove(id) } }
    }

    /** The exact point, named after the nearest known place ("Near Kahuro"). */
    private suspend fun nameFor(point: GeoPoint): Place {
        val named = try {
            geocoder.reverse(point)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return (named ?: Place("pin", "Pin on the map", "", point)).copy(id = "saved-${point.latitude},${point.longitude}", location = point)
    }
}
