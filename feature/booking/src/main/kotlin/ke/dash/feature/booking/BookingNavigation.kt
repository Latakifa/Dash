package ke.dash.feature.booking

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable data object BookingDestination

/** The trip in progress: finding a rider, rider on the way, the ride, then pay and rate. */
@Serializable data object TripDestination

fun NavGraphBuilder.bookingScreen(onBack: () -> Unit, onRideRequested: () -> Unit) {
    composable<BookingDestination> { BookingRoute(onBack = onBack, onRideRequested = onRideRequested) }
}

/** Home, Work and other saved places (from Account or Services). */
@Serializable data object SavedPlacesDestination

fun NavGraphBuilder.savedPlacesScreen(onBack: () -> Unit) {
    composable<SavedPlacesDestination> { SavedPlacesRoute(onBack = onBack) }
}

fun NavGraphBuilder.tripScreen(onClose: () -> Unit, onManageContacts: () -> Unit) {
    composable<TripDestination> { TripRoute(onClose = onClose, onManageContacts = onManageContacts) }
}

/** Safety outside a trip: call 999, emergency contacts, tips (Account, Services, Home). */
@Serializable data object SafetyDestination

fun NavGraphBuilder.safetyScreen(onBack: () -> Unit, onEmergencyContacts: () -> Unit) {
    composable<SafetyDestination> { SafetyRoute(onBack = onBack, onEmergencyContacts = onEmergencyContacts) }
}

/** Up to 3 people the customer can send their trip to (from Account, or the Safety sheet). */
@Serializable data object EmergencyContactsDestination

fun NavGraphBuilder.emergencyContactsScreen(onBack: () -> Unit) {
    composable<EmergencyContactsDestination> { EmergencyContactsRoute(onBack = onBack) }
}
