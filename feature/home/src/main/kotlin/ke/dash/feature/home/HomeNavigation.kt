package ke.dash.feature.home

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable data object HomeDestination

/** Account › Language. */
@Serializable data object LanguageDestination

fun NavGraphBuilder.languageScreen(onBack: () -> Unit) {
    composable<LanguageDestination> { LanguageRoute(onBack = onBack) }
}

/** Account › Settings. */
@Serializable data object SettingsDestination

fun NavGraphBuilder.settingsScreen(onBack: () -> Unit, onLanguage: () -> Unit) {
    composable<SettingsDestination> { SettingsRoute(onBack = onBack, onLanguage = onLanguage) }
}

/** The signed-in home: Home, Services, Activity and Account tabs with a bottom bar. */
fun NavGraphBuilder.homeScreen(
    onWhereTo: () -> Unit,
    onOpenTrip: () -> Unit,
    onOpenSavedPlaces: () -> Unit,
    onOpenEmergencyContacts: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenSafety: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    composable<HomeDestination> {
        MainTabsRoute(
            onWhereTo = onWhereTo,
            onOpenTrip = onOpenTrip,
            onOpenSavedPlaces = onOpenSavedPlaces,
            onOpenEmergencyContacts = onOpenEmergencyContacts,
            onOpenLanguage = onOpenLanguage,
            onOpenSafety = onOpenSafety,
            onOpenSettings = onOpenSettings,
        )
    }
}
