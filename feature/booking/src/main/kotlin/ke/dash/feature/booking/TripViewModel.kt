package ke.dash.feature.booking

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.safety.EmergencyContactsRepository
import ke.dash.core.data.trip.TripRepository
import ke.dash.core.maps.DashMapState
import ke.dash.core.model.EmergencyContact
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.PaymentMethod
import ke.dash.core.model.Trip
import ke.dash.core.model.TripStatus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class TripUiState(
    val trip: Trip? = null,
    val map: DashMapState = DashMapState(),
    /** True once there is no trip any more (finished, cancelled): the screen closes. */
    val ended: Boolean = false,
    /** For the Safety sheet: send the trip to these people by SMS. */
    val contacts: List<EmergencyContact> = emptyList(),
)

@HiltViewModel
class TripViewModel @Inject constructor(
    private val tripRepository: TripRepository,
    emergencyContacts: EmergencyContactsRepository,
) : ViewModel() {

    private var cameraFor: TripStatus? = null
    private var cameraRequestId = 0L

    val state: StateFlow<TripUiState> = combine(
        tripRepository.activeTrip,
        emergencyContacts.contacts.catch { emit(emptyList()) },
    ) { trip, contacts ->
        if (trip == null) TripUiState(ended = true) else TripUiState(trip = trip, map = mapFor(trip), contacts = contacts)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripUiState(trip = tripRepository.activeTrip.value))

    fun cancel() {
        viewModelScope.launch { tripRepository.cancel() }
    }

    fun finish(payment: PaymentMethod, stars: Int?, tags: Set<String>, note: String) {
        viewModelScope.launch { tripRepository.finish(payment, stars, tags, note.trim().take(MAX_NOTE)) }
    }

    /**
     * The map for each stage. The camera moves only when the stage changes, so it doesn't jump every
     * time the bike moves; people can pan freely in between.
     */
    private fun mapFor(trip: Trip): DashMapState {
        val pickup = trip.pickup.location
        val destination = trip.destination.location
        val rider = trip.riderLocation
        if (cameraFor != trip.status) {
            cameraFor = trip.status
            cameraRequestId++
        }
        return when (trip.status) {
            TripStatus.Searching, TripStatus.NoRiderFound, TripStatus.Cancelled -> DashMapState(
                camera = pickup, zoom = 15.0, cameraRequestId = cameraRequestId,
                markers = listOf(pickup, destination),
            )
            TripStatus.RiderOnTheWay, TripStatus.RiderArrived -> DashMapState(
                camera = if (rider != null) midpoint(rider, pickup) else pickup, zoom = 15.0,
                cameraRequestId = cameraRequestId,
                markers = listOf(pickup), vehicle = rider, route = trip.leg,
            )
            TripStatus.OnTrip -> DashMapState(
                camera = midpoint(pickup, destination), zoom = BookingViewModel.zoomFor(trip.distanceMeters),
                cameraRequestId = cameraRequestId,
                markers = listOf(destination), vehicle = rider, route = trip.leg,
            )
            TripStatus.Completed -> DashMapState(
                camera = destination, zoom = 15.0, cameraRequestId = cameraRequestId,
                markers = listOf(destination),
            )
        }
    }

    private companion object {
        const val MAX_NOTE = 500
        fun midpoint(a: GeoPoint, b: GeoPoint) = GeoPoint((a.latitude + b.latitude) / 2, (a.longitude + b.longitude) / 2)
    }
}
