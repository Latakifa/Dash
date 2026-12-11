package ke.dash.feature.booking

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ke.dash.core.data.trip.BodaFare
import ke.dash.core.designsystem.icon.DashIcons
import ke.dash.core.designsystem.theme.isDark
import ke.dash.core.designsystem.theme.raisedSurface
import ke.dash.core.maps.DashMap
import ke.dash.core.model.Place
import ke.dash.core.model.SavedKind
import ke.dash.core.model.SavedPlace

/** Pickup dot colour (green, like the "you are here" convention). */
private val PickupGreen = Color(0xFF1E8E3E)

@Composable
internal fun BookingRoute(onBack: () -> Unit, onRideRequested: () -> Unit, viewModel: BookingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val requester = rememberLocationRequester(
        onReady = viewModel::useCurrentLocation,
        onUnavailable = viewModel::onLocationUnavailable,
    )

    // First visit: show Android's permission dialog (and the "turn on location" dialog) straight away.
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!askedOnce) {
            askedOnce = true
            requester.request(userInitiated = false)
        }
    }

    // Back from Settings with permission/location now on: use it without another tap.
    LifecycleResumeEffect(state.locationProblem) {
        val problem = state.locationProblem
        val fixable = problem == LocationProblem.PermissionDenied ||
            problem == LocationProblem.PermissionBlocked ||
            problem == LocationProblem.ServicesOff
        if (fixable && requester.isReadyNow()) viewModel.useCurrentLocation()
        onPauseOrDispose { }
    }

    BackHandler(enabled = state.mapPickTarget != null) { viewModel.cancelMapPick() }
    BackHandler(enabled = state.mapPickTarget == null && state.activeField == EditField.Pickup && state.pickup != null) {
        viewModel.focusDestination()
    }

    BookingScreen(
        state = state,
        onQueryChanged = viewModel::onQueryChanged,
        onFocusPickup = viewModel::focusPickup,
        onFocusDestination = viewModel::focusDestination,
        onPlaceSelected = viewModel::selectPlace,
        onUseCurrentLocation = { requester.request(userInitiated = true) },
        onChooseOnMap = viewModel::startChoosingOnMap,
        onCancelMapPick = viewModel::cancelMapPick,
        onClearDestination = viewModel::clearDestination,
        onRetryRoute = viewModel::retryRoute,
        onProblemAction = { problem ->
            when (problem) {
                LocationProblem.PermissionBlocked -> context.openAppSettings()
                LocationProblem.OutsideServiceArea -> viewModel.startChoosingOnMap(MapPickTarget.Pickup)
                else -> requester.request(userInitiated = true)
            }
        },
        onDismissProblem = viewModel::dismissLocationProblem,
        onBack = onBack,
        onRequested = viewModel::requestRide,
    )

    val bookingFailed = stringResource(R.string.booking_request_failed)
    LaunchedEffect(state.tripStarted, state.requestFailed) {
        if (state.tripStarted) {
            viewModel.onTripStartHandled()
            onRideRequested()
        } else if (state.requestFailed) {
            viewModel.onTripStartHandled()
            Toast.makeText(context, bookingFailed, Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
internal fun BookingScreen(
    state: BookingUiState,
    onQueryChanged: (String) -> Unit,
    onFocusPickup: () -> Unit,
    onFocusDestination: () -> Unit,
    onPlaceSelected: (Place) -> Unit,
    onUseCurrentLocation: () -> Unit,
    onChooseOnMap: (MapPickTarget) -> Unit,
    onCancelMapPick: () -> Unit,
    onClearDestination: () -> Unit,
    onRetryRoute: () -> Unit,
    onProblemAction: (LocationProblem) -> Unit,
    onDismissProblem: () -> Unit,
    onBack: () -> Unit,
    onRequested: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    // Open the keyboard only when the user taps a row, not when the screen opens.
    var focusOnSwitch by remember { mutableStateOf(false) }
    LaunchedEffect(state.activeField) {
        if (focusOnSwitch) {
            focusOnSwitch = false
            runCatching { focusRequester.requestFocus() }
        }
    }
    val select: (Place) -> Unit = {
        focusManager.clearFocus()
        onPlaceSelected(it)
    }

    Box(Modifier.fillMaxSize()) {
        DashMap(state = state.map, modifier = Modifier.fillMaxSize())

        Column(Modifier.statusBarsPadding().padding(16.dp).fillMaxWidth()) {
            Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 6.dp, color = MaterialTheme.colorScheme.raisedSurface) {
                Column(Modifier.padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        IconButton(onClick = onBack, modifier = Modifier.padding(top = 4.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.booking_back))
                        }
                        Column(Modifier.weight(1f)) {
                            LocationField(
                                isPickup = true,
                                active = state.activeField == EditField.Pickup && state.mapPickTarget == null,
                                label = pickupLabel(state),
                                placeholder = stringResource(R.string.booking_pickup_placeholder),
                                query = state.query,
                                onQueryChanged = onQueryChanged,
                                focusRequester = focusRequester,
                                onActivate = {
                                    focusOnSwitch = true
                                    onFocusPickup()
                                },
                                showProgress = state.isLocating,
                            )
                            HorizontalDivider(Modifier.padding(start = 28.dp, top = 4.dp, bottom = 4.dp))
                            LocationField(
                                isPickup = false,
                                active = state.activeField == EditField.Destination &&
                                    state.mapPickTarget == null && state.selectedDestination == null,
                                label = state.selectedDestination?.name ?: stringResource(R.string.booking_search_placeholder),
                                placeholder = stringResource(R.string.booking_search_placeholder),
                                query = state.query,
                                onQueryChanged = onQueryChanged,
                                focusRequester = focusRequester,
                                onActivate = {
                                    focusOnSwitch = true
                                    if (state.selectedDestination != null) onClearDestination() else onFocusDestination()
                                },
                                trailing = if (state.selectedDestination != null && state.activeField == EditField.Destination) {
                                    { TextButton(onClick = onClearDestination) { Text(stringResource(R.string.booking_change)) } }
                                } else {
                                    null
                                },
                            )
                        }
                    }

                    if (state.mapPickTarget != null) {
                        MapPickHint(target = state.mapPickTarget, onCancel = onCancelMapPick)
                    } else if (state.activeField == EditField.Pickup) {
                        PickupShortcuts(
                            onUseCurrentLocation = {
                                focusManager.clearFocus()
                                onUseCurrentLocation()
                            },
                            onChooseOnMap = {
                                focusManager.clearFocus()
                                onChooseOnMap(MapPickTarget.Pickup)
                            },
                        )
                    }

                    if (state.showsResults) {
                        Spacer(Modifier.height(8.dp))
                        if (state.query.isBlank() && state.saved.isNotEmpty()) {
                            SavedShortcuts(state.saved, onPick = { select(it.place) })
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(
                                    if (state.activeField == EditField.Pickup) R.string.booking_pickup_suggestions else R.string.booking_popular_destinations,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (state.activeField == EditField.Destination) {
                                TextButton(onClick = {
                                    focusManager.clearFocus()
                                    onChooseOnMap(MapPickTarget.Destination)
                                }) {
                                    Text(stringResource(R.string.booking_choose_on_map), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        if (state.isSearching) {
                            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(state.places, key = { it.id }, contentType = { "place" }) { place ->
                                    PlaceRow(place = place, isRecent = place.id in state.recentIds, onClick = { select(place) })
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.locationProblem != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            // Keep showing the last problem while the popup slides away (plain holder, not state).
            val last = remember { arrayOfNulls<LocationProblem>(1) }
            state.locationProblem?.let { last[0] = it }
            last[0]?.let { problem ->
                LocationProblemPopup(
                    problem = problem,
                    onAction = { onProblemAction(problem) },
                    onChooseOnMap = { onChooseOnMap(MapPickTarget.Pickup) },
                    onDismiss = onDismissProblem,
                )
            }
        }

        if (state.showsRideSheet) {
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.raisedSurface,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Column(Modifier.navigationBarsPadding().padding(24.dp)) {
                    Text(stringResource(R.string.booking_choose_ride), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(16.dp))
                    RideOption(state = state, onRetryRoute = onRetryRoute, onSetPickup = {
                        focusOnSwitch = true
                        onFocusPickup()
                    })
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = onRequested,
                        enabled = state.canRequest,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) {
                        if (state.isRequested) {
                            CircularProgressIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.booking_request_ride))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun pickupLabel(state: BookingUiState): String = when {
    state.isLocating -> stringResource(R.string.booking_finding_location)
    state.pickup == null -> stringResource(R.string.booking_set_pickup)
    state.pickupSource == PickupSource.CurrentLocation -> stringResource(R.string.booking_current_location)
    else -> state.pickup.name
}

/** One row of the pickup/destination card: a text field while it is being edited, a label otherwise. */
@Composable
private fun LocationField(
    isPickup: Boolean,
    active: Boolean,
    label: String,
    placeholder: String,
    query: String,
    onQueryChanged: (String) -> Unit,
    focusRequester: FocusRequester,
    onActivate: () -> Unit,
    showProgress: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FieldDot(isPickup)
        Spacer(Modifier.width(12.dp))
        if (active) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChanged,
                placeholder = { Text(placeholder) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChanged("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.booking_clear))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.weight(1f).focusRequester(focusRequester),
            )
        } else {
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onActivate)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (showProgress) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            }
            trailing?.invoke()
        }
    }
}

/** Green circle for the pickup, dark square for the destination. */
@Composable
private fun FieldDot(isPickup: Boolean) {
    Box(
        Modifier
            .size(10.dp)
            .background(
                color = if (isPickup) PickupGreen else MaterialTheme.colorScheme.onSurface,
                shape = if (isPickup) CircleShape else RoundedCornerShape(2.dp),
            ),
    )
}

/** One tap for Home, Work and other saved places. */
@Composable
private fun SavedShortcuts(saved: List<SavedPlace>, onPick: (SavedPlace) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        saved.forEach { place ->
            AssistChip(
                onClick = { onPick(place) },
                label = { Text(place.label, fontWeight = FontWeight.SemiBold) },
                leadingIcon = {
                    Icon(
                        when (place.kind) {
                            SavedKind.Home -> DashIcons.House
                            SavedKind.Work -> DashIcons.Briefcase
                            SavedKind.Other -> DashIcons.Pin
                        },
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                    )
                },
            )
        }
    }
}

@Composable
private fun PickupShortcuts(onUseCurrentLocation: () -> Unit, onChooseOnMap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AssistChip(
            onClick = onUseCurrentLocation,
            label = { Text(stringResource(R.string.booking_use_current_location)) },
            leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        )
        AssistChip(
            onClick = onChooseOnMap,
            label = { Text(stringResource(R.string.booking_choose_on_map)) },
            leadingIcon = { Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        )
    }
}

@Composable
private fun MapPickHint(target: MapPickTarget, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(if (target == MapPickTarget.Pickup) R.string.booking_tap_map_pickup else R.string.booking_tap_map_destination),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onCancel) { Text(stringResource(R.string.booking_cancel)) }
    }
}

@Composable
private fun PlaceRow(place: Place, isRecent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(36.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (isRecent) DashIcons.Clock else Icons.Filled.LocationOn,
                    contentDescription = if (isRecent) stringResource(R.string.booking_recent) else null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(place.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (place.address.isNotBlank()) {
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

/** Floating card shown when we can't use the phone's location. The user can always pick by hand. */
@Composable
private fun LocationProblemPopup(
    problem: LocationProblem,
    onAction: () -> Unit,
    onChooseOnMap: () -> Unit,
    onDismiss: () -> Unit,
) {
    val (title, body, action) = when (problem) {
        LocationProblem.PermissionDenied -> Triple(R.string.booking_problem_denied_title, R.string.booking_problem_denied_body, R.string.booking_allow)
        LocationProblem.PermissionBlocked -> Triple(R.string.booking_problem_blocked_title, R.string.booking_problem_blocked_body, R.string.booking_settings)
        LocationProblem.ServicesOff -> Triple(R.string.booking_problem_off_title, R.string.booking_problem_off_body, R.string.booking_turn_on)
        LocationProblem.NoFix -> Triple(R.string.booking_problem_nofix_title, R.string.booking_problem_nofix_body, R.string.booking_retry)
        LocationProblem.OutsideServiceArea -> Triple(R.string.booking_problem_outside_title, R.string.booking_problem_outside_body, null)
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 10.dp,
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.raisedSurface,
        modifier = Modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 2.dp).size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.booking_dismiss))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onChooseOnMap) { Text(stringResource(R.string.booking_choose_on_map)) }
                if (action != null) {
                    TextButton(onClick = onAction) { Text(stringResource(action)) }
                }
            }
        }
    }
}

/** The Boda card: waiting for a pickup, route loading, fare and ETA, "too far", or a route error with retry. */
@Composable
private fun RideOption(state: BookingUiState, onRetryRoute: () -> Unit, onSetPickup: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        // A step up from the sheet it sits on, in both themes.
        color = if (MaterialTheme.colorScheme.isDark) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                state.pickup == null -> {
                    Text(stringResource(R.string.booking_set_pickup_for_fare), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onSetPickup) { Text(stringResource(R.string.booking_set_pickup)) }
                }
                state.routeStatus == RouteStatus.Idle || state.routeStatus == RouteStatus.Loading -> {
                    Text(stringResource(R.string.booking_route_loading), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                state.routeStatus == RouteStatus.Failed -> {
                    Text(
                        stringResource(R.string.booking_route_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetryRoute) { Text(stringResource(R.string.booking_retry)) }
                }
                state.routeStatus == RouteStatus.TooFar -> {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.booking_too_far_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.booking_too_far_body, BodaFare.MAX_TRIP_KM, state.distanceKm ?: 0.0),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.booking_boda_standard), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.booking_eta_distance, state.etaMinutes ?: 1, state.distanceKm ?: 0.0),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(R.string.booking_fare, state.fareKes ?: 0),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
