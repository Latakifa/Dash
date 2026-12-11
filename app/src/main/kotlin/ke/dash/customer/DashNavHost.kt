package ke.dash.customer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import ke.dash.feature.auth.navigation.AuthGraph
import ke.dash.feature.auth.navigation.authGraph
import ke.dash.feature.auth.navigation.ProfileSetupDestination
import ke.dash.feature.auth.navigation.profileSetupScreen
import ke.dash.feature.booking.BookingDestination
import ke.dash.feature.booking.EmergencyContactsDestination
import ke.dash.feature.booking.SafetyDestination
import ke.dash.feature.booking.SavedPlacesDestination
import ke.dash.feature.booking.safetyScreen
import ke.dash.feature.booking.emergencyContactsScreen
import ke.dash.feature.booking.TripDestination
import ke.dash.feature.booking.savedPlacesScreen
import ke.dash.feature.booking.bookingScreen
import ke.dash.feature.booking.tripScreen
import ke.dash.feature.home.HomeDestination
import ke.dash.feature.home.LanguageDestination
import ke.dash.feature.home.SettingsDestination
import ke.dash.feature.home.settingsScreen
import ke.dash.feature.home.languageScreen
import ke.dash.feature.home.homeScreen

/**
 * [signedIn] picks the start destination. Sign-in goes to profile setup, which moves on to Home
 * at once if the account already has a name. A later sign-out (from anywhere) sends the user back
 * to auth with a cleared back stack; [needsProfile] (signed in, account without a name) sends
 * them to profile setup.
 */
@Composable
fun DashNavHost(signedIn: Boolean, needsProfile: Boolean, navController: NavHostController = rememberNavController()) {
    val startSignedIn = remember { mutableStateOf(signedIn) }
    NavHost(navController, startDestination = if (startSignedIn.value) HomeDestination else AuthGraph) {
        authGraph(navController, onSignedIn = { navController.navigateClearingBackStack(ProfileSetupDestination) })
        profileSetupScreen(onDone = { navController.navigateClearingBackStack(HomeDestination) })
        homeScreen(
            onWhereTo = { navController.navigate(BookingDestination) },
            onOpenTrip = { navController.navigate(TripDestination) { launchSingleTop = true } },
            onOpenSavedPlaces = { navController.navigate(SavedPlacesDestination) { launchSingleTop = true } },
            onOpenEmergencyContacts = { navController.navigate(EmergencyContactsDestination) { launchSingleTop = true } },
            onOpenLanguage = { navController.navigate(LanguageDestination) { launchSingleTop = true } },
            onOpenSafety = { navController.navigate(SafetyDestination) { launchSingleTop = true } },
            onOpenSettings = { navController.navigate(SettingsDestination) { launchSingleTop = true } },
        )
        languageScreen(onBack = { navController.popBackStack() })
        settingsScreen(
            onBack = { navController.popBackStack() },
            onLanguage = { navController.navigate(LanguageDestination) { launchSingleTop = true } },
        )
        safetyScreen(
            onBack = { navController.popBackStack() },
            onEmergencyContacts = { navController.navigate(EmergencyContactsDestination) { launchSingleTop = true } },
        )
        savedPlacesScreen(onBack = { navController.popBackStack() })
        emergencyContactsScreen(onBack = { navController.popBackStack() })
        bookingScreen(
            onBack = { navController.popBackStack() },
            // Booking leaves the back stack: back from the trip goes home, where the trip card reopens it.
            onRideRequested = {
                navController.navigate(TripDestination) {
                    popUpTo<BookingDestination> { inclusive = true }
                    launchSingleTop = true
                }
            },
        )
        tripScreen(
            onClose = { if (!navController.popBackStack<HomeDestination>(inclusive = false)) navController.navigate(HomeDestination) },
            onManageContacts = { navController.navigate(EmergencyContactsDestination) { launchSingleTop = true } },
        )
    }
    LaunchedEffect(signedIn) {
        val inAuth = navController.currentDestination?.hierarchy?.any { it.hasRoute<AuthGraph>() } == true
        if (!signedIn && !inAuth) navController.navigateClearingBackStack(AuthGraph)
    }
    LaunchedEffect(signedIn, needsProfile) {
        val destination = navController.currentDestination
        val inAuth = destination?.hierarchy?.any { it.hasRoute<AuthGraph>() } == true
        val inSetup = destination?.hasRoute<ProfileSetupDestination>() == true
        if (signedIn && needsProfile && !inAuth && !inSetup) navController.navigateClearingBackStack(ProfileSetupDestination)
    }
}

private fun NavHostController.navigateClearingBackStack(route: Any) = navigate(route) {
    popUpTo(graph.id) { inclusive = true }
    launchSingleTop = true
}
