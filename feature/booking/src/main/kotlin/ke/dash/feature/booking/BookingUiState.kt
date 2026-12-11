package ke.dash.feature.booking

import androidx.compose.runtime.Immutable
import ke.dash.core.maps.DashMapState
import ke.dash.core.model.Place
import ke.dash.core.model.Route
import ke.dash.core.model.SavedPlace

enum class RouteStatus { Idle, Loading, Ready, TooFar, Failed }

/** Which field the search box and results list are filling. */
enum class EditField { Pickup, Destination }

/** What the next map tap sets. */
enum class MapPickTarget { Pickup, Destination }

/** Where the pickup came from. CurrentLocation follows the phone's position. */
enum class PickupSource { CurrentLocation, Chosen }

/** Why we couldn't use the phone's location. The user can always choose a pickup by hand. */
enum class LocationProblem { PermissionDenied, PermissionBlocked, ServicesOff, NoFix, OutsideServiceArea }

@Immutable
data class BookingUiState(
    val activeField: EditField = EditField.Destination,
    val query: String = "",
    val places: List<Place> = emptyList(),
    /** Which of [places] are the user's recent places (shown with a clock). */
    val recentIds: Set<String> = emptySet(),
    /** Home, Work and other saved places, shown as one-tap shortcuts above the results. */
    val saved: List<SavedPlace> = emptyList(),
    val isSearching: Boolean = false,

    /** Null until we have the phone's position or the user picks one. */
    val pickup: Place? = null,
    val pickupSource: PickupSource = PickupSource.CurrentLocation,
    val isLocating: Boolean = false,
    val locationProblem: LocationProblem? = null,
    val mapPickTarget: MapPickTarget? = null,

    val selectedDestination: Place? = null,
    val route: Route? = null,
    val routeStatus: RouteStatus = RouteStatus.Idle,
    /** Set when [routeStatus] is Ready or TooFar. */
    val distanceKm: Double? = null,
    val etaMinutes: Int? = null,
    /** Set only when [routeStatus] is Ready. */
    val fareKes: Int? = null,
    val map: DashMapState = DashMapState(),
    val isRequested: Boolean = false,
    /** One-off: the ride was booked, open the trip screen. */
    val tripStarted: Boolean = false,
    /** One-off: booking failed, say so. */
    val requestFailed: Boolean = false,
) {
    val isRouting: Boolean get() = routeStatus == RouteStatus.Loading
    val canRequest: Boolean get() = pickup != null && routeStatus == RouteStatus.Ready && !isRequested

    /** The results list shows while choosing a pickup, or until a destination is chosen. */
    val showsResults: Boolean
        get() = mapPickTarget == null && (activeField == EditField.Pickup || selectedDestination == null)

    /** The fare sheet shows once a destination is set, unless the pickup is being edited or a location problem is up. */
    val showsRideSheet: Boolean
        get() = selectedDestination != null && activeField == EditField.Destination &&
            mapPickTarget == null && locationProblem == null
}
