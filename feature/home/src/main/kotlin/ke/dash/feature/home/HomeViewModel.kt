package ke.dash.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.location.LocationRepository
import ke.dash.core.maps.DashMapState
import ke.dash.core.model.GeoPoint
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
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val locationRepository: LocationRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()
    private var locateJob: Job? = null

    fun onLocationAccess(granted: Boolean) {
        val access = if (granted) LocationAccess.Granted else LocationAccess.Denied
        if (_state.value.access == access) return
        _state.update { it.copy(access = access) }
        if (granted) locate()
    }

    /** "My location" button: re-centre on the last fix, or look again if we have none. */
    fun recenter() {
        val user = _state.value.map.userLocation
        if (user == null) locate() else moveCamera(user, USER_ZOOM)
    }

    fun locate() {
        if (_state.value.access != LocationAccess.Granted || locateJob?.isActive == true) return
        _state.update { it.copy(isLocating = true, locationUnavailable = false) }
        locateJob = viewModelScope.launch {
            val fix = locationRepository.currentLocation()
            _state.update { it.copy(isLocating = false, locationUnavailable = fix == null) }
            if (fix != null) {
                _state.update { it.copy(map = it.map.copy(userLocation = fix)) }
                moveCamera(fix, USER_ZOOM)
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { authRepository.signOut() }
    }

    private fun moveCamera(target: GeoPoint, zoom: Double) = _state.update {
        it.copy(map = it.map.copy(camera = target, zoom = zoom, cameraRequestId = it.map.cameraRequestId + 1))
    }

    companion object {
        const val USER_ZOOM = 16.0
    }
}
