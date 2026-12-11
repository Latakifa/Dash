package ke.dash.feature.home

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ke.dash.core.designsystem.icon.DashIcons
import kotlinx.coroutines.launch

internal enum class MainTab(@StringRes val label: Int) {
    Home(R.string.tab_home),
    Services(R.string.tab_services),
    Activity(R.string.tab_activity),
    Account(R.string.tab_account),
}

/** Signed-in shell: four tabs with a bottom bar. Tabs switch in place; booking is a separate destination. */
@Composable
internal fun MainTabsRoute(
    onWhereTo: () -> Unit,
    onOpenTrip: () -> Unit,
    onOpenSavedPlaces: () -> Unit,
    onOpenEmergencyContacts: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenSafety: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(MainTab.Home) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val comingSoon = stringResource(R.string.coming_soon)
    val onComingSoon: () -> Unit = remember(scope, snackbar, comingSoon) {
        {
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(comingSoon)
            }
        }
    }

    // Back from another tab returns to Home before leaving the app.
    BackHandler(enabled = tab != MainTab.Home) { tab = MainTab.Home }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { DashBottomBar(selected = tab, onSelect = { tab = it }) },
    ) { padding ->
        when (tab) {
            MainTab.Home -> HomeRoute(
                onWhereTo = onWhereTo,
                onOpenTrip = onOpenTrip,
                onOpenSafety = onOpenSafety,
                onOpenServices = { tab = MainTab.Services },
                onComingSoon = onComingSoon,
                contentPadding = padding,
            )
            MainTab.Services -> ServicesScreen(onBoda = onWhereTo, onSavedPlaces = onOpenSavedPlaces, onSafety = onOpenSafety, onComingSoon = onComingSoon, contentPadding = padding)
            MainTab.Activity -> ActivityRoute(onBookRide = onWhereTo, contentPadding = padding)
            MainTab.Account -> AccountRoute(
                onComingSoon = onComingSoon,
                onSavedPlaces = onOpenSavedPlaces,
                onEmergencyContacts = onOpenEmergencyContacts,
                onLanguage = onOpenLanguage,
                onSafety = onOpenSafety,
                onSettings = onOpenSettings,
                contentPadding = padding,
            )
        }
    }
}

@Composable
private fun DashBottomBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column {
        HorizontalDivider(color = colors.outlineVariant)
        NavigationBar(containerColor = colors.surfaceContainerLowest, tonalElevation = 0.dp) {
            MainTab.entries.forEach { tab ->
                val isSelected = tab == selected
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { onSelect(tab) },
                    icon = { Icon(tab.icon(isSelected), contentDescription = null) },
                    label = {
                        Text(stringResource(tab.label), fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.onSurface,
                        selectedTextColor = colors.onSurface,
                        indicatorColor = colors.secondaryContainer,
                        unselectedIconColor = colors.onSurfaceVariant,
                        unselectedTextColor = colors.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

private fun MainTab.icon(selected: Boolean): ImageVector = when (this) {
    MainTab.Home -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
    MainTab.Services -> DashIcons.Grid
    MainTab.Activity -> DashIcons.Receipt
    MainTab.Account -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
}
