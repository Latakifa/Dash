package ke.dash.feature.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ke.dash.core.designsystem.component.DashMark
import ke.dash.core.designsystem.icon.DashIcons
import ke.dash.core.designsystem.theme.DashBrand
import ke.dash.core.designsystem.theme.brandPanel
import ke.dash.core.maps.DashMap
import ke.dash.core.maps.DashMapState
import ke.dash.core.model.Place
import ke.dash.core.model.Trip
import ke.dash.core.model.TripStatus

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

private fun Context.hasLocationPermission() = LOCATION_PERMISSIONS.any {
    ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
}

/**
 * Home tab. Owns the location-permission flow, then shows either the scrolling home page
 * or, after "Open map", the full-screen map.
 */
@Composable
internal fun HomeRoute(
    onWhereTo: () -> Unit,
    onOpenTrip: () -> Unit,
    onOpenSafety: () -> Unit,
    onOpenServices: () -> Unit,
    onComingSoon: () -> Unit,
    contentPadding: PaddingValues,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current

    var reasonAnswered by rememberSaveable { mutableStateOf(false) }
    var blockedInSettings by rememberSaveable { mutableStateOf(false) }
    var showFullMap by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result.values.any { it }
        reasonAnswered = true
        // After a denial, no rationale means "Don't ask again": only Settings can fix it.
        blockedInSettings = !granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)
        viewModel.onLocationAccess(granted)
    }

    // Covers first launch and coming back from Settings.
    LifecycleResumeEffect(Unit) {
        val granted = context.hasLocationPermission()
        if (granted || reasonAnswered) viewModel.onLocationAccess(granted)
        onPauseOrDispose { }
    }

    val needsReason = !reasonAnswered && state.access != LocationAccess.Granted && !context.hasLocationPermission()
    if (needsReason) {
        LocationReasonScreen(
            onAllow = { launcher.launch(LOCATION_PERMISSIONS) },
            onNotNow = {
                reasonAnswered = true
                viewModel.onLocationAccess(false)
            },
        )
        return
    }

    val onEnableLocation: () -> Unit = {
        if (blockedInSettings) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        } else {
            launcher.launch(LOCATION_PERMISSIONS)
        }
    }
    val enableLocationLabel = if (blockedInSettings) R.string.home_location_open_settings else R.string.home_location_turn_on

    if (showFullMap) {
        BackHandler { showFullMap = false }
        FullMapScreen(
            state = state,
            contentPadding = contentPadding,
            onBack = { showFullMap = false },
            onWhereTo = onWhereTo,
            onRecenter = viewModel::recenter,
        )
    } else {
        HomeScreen(
            state = state,
            contentPadding = contentPadding,
            onWhereTo = onWhereTo,
            onOpenTrip = onOpenTrip,
            onOpenSafety = onOpenSafety,
            // Booking can't take a preset destination yet, so a suggestion opens the search like "Where to?".
            onPlaceClick = { onWhereTo() },
            onOpenServices = onOpenServices,
            onComingSoon = onComingSoon,
            onOpenMap = { showFullMap = true },
            onEnableLocation = onEnableLocation,
            enableLocationLabel = enableLocationLabel,
            onRetryLocate = viewModel::locate,
        )
    }
}

@Composable
internal fun HomeScreen(
    state: HomeUiState,
    contentPadding: PaddingValues,
    onWhereTo: () -> Unit,
    onOpenTrip: () -> Unit,
    onOpenSafety: () -> Unit,
    onPlaceClick: (Place) -> Unit,
    onOpenServices: () -> Unit,
    onComingSoon: () -> Unit,
    onOpenMap: () -> Unit,
    onEnableLocation: () -> Unit,
    @StringRes enableLocationLabel: Int,
    onRetryLocate: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "header", contentType = "header") { HomeHeader(onNotifications = onComingSoon) }
        state.activeTrip?.let { trip ->
            item(key = "trip", contentType = "trip") { ActiveTripCard(trip, onOpenTrip) }
        }
        item(key = "title", contentType = "title") { TabTitle(stringResource(R.string.home_title)) }
        item(key = "search", contentType = "search") { WhereToPill(onWhereTo = onWhereTo, onSchedule = onComingSoon) }

        if (state.access == LocationAccess.Denied) {
            item(key = "banner", contentType = "banner") {
                Banner(stringResource(R.string.home_location_off_banner), stringResource(enableLocationLabel), onEnableLocation)
            }
        } else if (state.locationUnavailable) {
            item(key = "banner", contentType = "banner") {
                Banner(stringResource(R.string.home_location_unavailable_banner), stringResource(R.string.home_location_retry), onRetryLocate)
            }
        } else if (state.isOutsideServiceArea) {
            item(key = "banner", contentType = "banner") {
                Banner(stringResource(R.string.home_outside_area_banner), stringResource(R.string.home_outside_area_action), onWhereTo)
            }
        }

        if (state.suggestions.isNotEmpty()) {
            item(key = "places", contentType = "places") { SuggestedPlaces(state.suggestions, onPlaceClick) }
        }
        item(key = "services", contentType = "services") {
            ServiceShortcuts(onBoda = onWhereTo, onSeeAll = onOpenServices, onComingSoon = onComingSoon)
        }
        item(key = "safety", contentType = "safety") { SafetyCard(onLearnMore = onOpenSafety) }
        item(key = "around", contentType = "around") { AroundYouCard(state.map, onOpenMap) }
    }
}

@Composable
private fun HomeHeader(onNotifications: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DashMark(height = 28.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.home_brand),
            fontSize = 24.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            modifier = Modifier.weight(1f),
        )
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            IconButton(onClick = onNotifications) {
                Icon(Icons.Filled.Notifications, contentDescription = stringResource(R.string.home_notifications))
            }
        }
    }
}

@Composable
private fun WhereToPill(onWhereTo: () -> Unit, onSchedule: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(role = Role.Button, onClick = onWhereTo)
                    .padding(start = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.home_where_to), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Surface(
                onClick = onSchedule,
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.padding(end = 8.dp).height(40.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(DashIcons.Clock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.home_now), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SuggestedPlaces(places: List<Place>, onPlaceClick: (Place) -> Unit) {
    Column {
        places.forEachIndexed { index, place ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button) { onPlaceClick(place) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                IconCircle(DashIcons.Pin)
                Column(Modifier.weight(1f)) {
                    Text(place.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        place.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ServiceShortcuts(onBoda: () -> Unit, onSeeAll: () -> Unit, onComingSoon: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.home_suggestions), stringResource(R.string.home_see_all), onSeeAll)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ServiceTile(DashIcons.Boda, stringResource(R.string.service_boda), onBoda, Modifier.weight(1f), highlighted = true, iconSize = 38.dp)
            ServiceTile(DashIcons.Parcel, stringResource(R.string.service_parcel), onComingSoon, Modifier.weight(1f), soon = true)
            ServiceTile(DashIcons.Cab, stringResource(R.string.service_cab), onComingSoon, Modifier.weight(1f), soon = true)
            ServiceTile(DashIcons.Calendar, stringResource(R.string.service_schedule), onComingSoon, Modifier.weight(1f), soon = true)
        }
    }
}

/** Brand colours: a deep-green panel in both themes (lifted a little in dark mode). */
@Composable
private fun SafetyCard(onLearnMore: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.brandPanel, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.home_safety_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                Text(stringResource(R.string.home_safety_body), style = MaterialTheme.typography.bodyMedium, color = SafetyBodyText)
                Button(
                    onClick = onLearnMore,
                    colors = ButtonDefaults.buttonColors(containerColor = DashBrand.Mint, contentColor = DashBrand.Forest),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    Text(stringResource(R.string.home_learn_more), fontWeight = FontWeight.Bold)
                }
            }
            Icon(DashIcons.Shield, contentDescription = null, tint = DashBrand.Mint, modifier = Modifier.size(56.dp))
        }
    }
}

private val SafetyBodyText = Color(0xFFCFE9DC)

/**
 * A small, non-interactive map preview. The overlay takes taps (opens the full map) and keeps
 * vertical drags for the list, so the page still scrolls over the map.
 */
@Composable
private fun AroundYouCard(map: DashMapState, onOpenMap: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(stringResource(R.string.home_around_you))
        Box(
            Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(16.dp)),
        ) {
            DashMap(state = map, modifier = Modifier.matchParentSize())
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.home_open_map), onClick = onOpenMap),
            )
            Surface(
                onClick = onOpenMap,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shadowElevation = 2.dp,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
                Text(
                    stringResource(R.string.home_open_map),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

/** The previous full-screen home map, now one tap away. */
@Composable
private fun FullMapScreen(
    state: HomeUiState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onWhereTo: () -> Unit,
    onRecenter: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        DashMap(
            state = state.map,
            modifier = Modifier.fillMaxSize(),
            // Space taken by the bottom controls, so attribution stays visible above them.
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + BOTTOM_CONTROLS_HEIGHT),
        )
        Surface(
            shape = CircleShape,
            shadowElevation = 2.dp,
            modifier = Modifier.padding(top = contentPadding.calculateTopPadding() + 12.dp, start = 16.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.home_back))
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding())
                .padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.access == LocationAccess.Granted) {
                SmallFloatingActionButton(onClick = onRecenter) {
                    if (state.isLocating) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.LocationOn, contentDescription = stringResource(R.string.home_recenter))
                    }
                }
            }
            WhereToBar(onClick = onWhereTo)
        }
    }
}

@Composable
private fun WhereToBar(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().height(56.dp).clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.home_where_to),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/** A ride in progress. Tapping anywhere reopens the trip screen. */
@Composable
private fun ActiveTripCard(trip: Trip, onOpen: () -> Unit) {
    val title = when (trip.status) {
        TripStatus.Searching -> stringResource(R.string.home_trip_searching)
        TripStatus.RiderOnTheWay -> stringResource(R.string.home_trip_coming, trip.rider?.name ?: "", trip.etaMinutes ?: 1)
        TripStatus.RiderArrived -> stringResource(R.string.home_trip_arrived, trip.rider?.name ?: "")
        TripStatus.OnTrip -> stringResource(R.string.home_trip_on_trip, trip.destination.name, trip.etaMinutes ?: 1)
        else -> stringResource(R.string.home_trip_done)
    }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.brandPanel,
        contentColor = Color.White,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(DashIcons.Boda, contentDescription = null, tint = DashBrand.Mint, modifier = Modifier.size(32.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_trip_open), style = MaterialTheme.typography.bodySmall, color = SafetyBodyText)
            }
        }
    }
}

@Composable
private fun Banner(message: String, action: String, onAction: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            TextButton(onClick = onAction) { Text(action, color = MaterialTheme.colorScheme.inversePrimary) }
        }
    }
}

private val BOTTOM_CONTROLS_HEIGHT = 88.dp
