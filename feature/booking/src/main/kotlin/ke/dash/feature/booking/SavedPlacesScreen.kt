package ke.dash.feature.booking

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ke.dash.core.designsystem.icon.DashIcons
import ke.dash.core.designsystem.theme.raisedSurface
import ke.dash.core.maps.DashMap
import ke.dash.core.model.Place
import ke.dash.core.model.SavedKind
import ke.dash.core.model.SavedPlace

@Composable
internal fun SavedPlacesRoute(onBack: () -> Unit, viewModel: SavedPlacesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val requester = rememberLocationRequester(
        onReady = viewModel::useCurrentLocation,
        onUnavailable = viewModel::onLocationUnavailable,
    )
    BackHandler(enabled = state.isPickingOnMap) { viewModel.cancelMapPick() }
    BackHandler(enabled = !state.isPickingOnMap && state.edit != null) { viewModel.cancelEdit() }

    val edit = state.edit
    when {
        edit != null && state.isPickingOnMap -> PickOnMap(
            state = state,
            kind = edit.kind,
            onCancel = viewModel::cancelMapPick,
            onConfirm = viewModel::confirmMapPick,
        )
        edit != null -> SetPlace(
            state = state,
            edit = edit,
            onBack = viewModel::cancelEdit,
            onLabelChanged = viewModel::onLabelChanged,
            onQueryChanged = viewModel::onQueryChanged,
            onChoose = viewModel::choose,
            onUseCurrentLocation = { requester.request(userInitiated = true) },
            onChooseOnMap = viewModel::startMapPick,
            onOpenSettings = { context.openAppSettings() },
        )
        else -> SavedList(
            state = state,
            onBack = onBack,
            onEdit = viewModel::startEdit,
            onRemove = viewModel::remove,
        )
    }
}

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Row(Modifier.statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.booking_back))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun SavedList(
    state: SavedPlacesUiState,
    onBack: () -> Unit,
    onEdit: (SavedKind, SavedPlace?) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Header(stringResource(R.string.saved_title), onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 12.dp, bottom = 24.dp),
        ) {
            item(key = "home") {
                SavedRow(
                    icon = DashIcons.House,
                    title = stringResource(R.string.saved_home),
                    subtitle = state.home?.place?.describe() ?: stringResource(R.string.saved_add_home),
                    isSet = state.home != null,
                    onClick = { onEdit(SavedKind.Home, state.home) },
                    onRemove = state.home?.let { home -> { onRemove(home.id) } },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            item(key = "work") {
                SavedRow(
                    icon = DashIcons.Briefcase,
                    title = stringResource(R.string.saved_work),
                    subtitle = state.work?.place?.describe() ?: stringResource(R.string.saved_add_work),
                    isSet = state.work != null,
                    onClick = { onEdit(SavedKind.Work, state.work) },
                    onRemove = state.work?.let { work -> { onRemove(work.id) } },
                )
            }
            if (state.others.isNotEmpty()) {
                item(key = "others-title") {
                    Text(
                        stringResource(R.string.saved_other_places),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp, bottom = 4.dp),
                    )
                }
                items(state.others, key = { it.id }) { other ->
                    SavedRow(
                        icon = DashIcons.Pin,
                        title = other.label,
                        subtitle = other.place.describe(),
                        isSet = true,
                        onClick = { onEdit(SavedKind.Other, other) },
                        onRemove = { onRemove(other.id) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            item(key = "add") {
                OutlinedButton(
                    onClick = { onEdit(SavedKind.Other, null) },
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp, end = 8.dp).height(52.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.saved_add_place), fontWeight = FontWeight.Bold)
                }
            }
            item(key = "privacy") {
                Row(Modifier.padding(top = 16.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.saved_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun Place.describe(): String = if (address.isBlank()) name else "$name · $address"

@Composable
private fun SavedRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isSet: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(40.dp).background(
                    if (isSet) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    CircleShape,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (isSet) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    fontWeight = if (isSet) FontWeight.Normal else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onRemove != null) {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.saved_options, title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.saved_change)) }, onClick = { menu = false; onClick() })
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.saved_remove), color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        }
    }
}

@Composable
private fun SetPlace(
    state: SavedPlacesUiState,
    edit: SavedEdit,
    onBack: () -> Unit,
    onLabelChanged: (String) -> Unit,
    onQueryChanged: (String) -> Unit,
    onChoose: (Place) -> Unit,
    onUseCurrentLocation: () -> Unit,
    onChooseOnMap: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val title = when (edit.kind) {
        SavedKind.Home -> stringResource(R.string.saved_set_home)
        SavedKind.Work -> stringResource(R.string.saved_set_work)
        SavedKind.Other -> stringResource(if (edit.id == null) R.string.saved_add_place else R.string.saved_change_place)
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (edit.kind != SavedKind.Other) runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Header(title, onBack)
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (edit.kind == SavedKind.Other) {
                OutlinedTextField(
                    value = edit.label,
                    onValueChange = onLabelChanged,
                    label = { Text(stringResource(R.string.saved_name_label)) },
                    placeholder = { Text(stringResource(R.string.saved_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChanged,
                placeholder = { Text(stringResource(R.string.saved_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChanged("") }) { Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.booking_clear)) }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onUseCurrentLocation,
                    label = { Text(stringResource(R.string.booking_use_current_location)) },
                    leadingIcon = {
                        if (state.isLocating) {
                            CircularProgressIndicator(Modifier.size(AssistChipDefaults.IconSize), strokeWidth = 2.dp)
                        } else {
                            Icon(DashIcons.Pin, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                        }
                    },
                )
                AssistChip(
                    onClick = onChooseOnMap,
                    label = { Text(stringResource(R.string.booking_choose_on_map)) },
                )
            }
            state.locationProblem?.let { problem ->
                LocationProblemLine(problem, onOpenSettings = onOpenSettings, onChooseOnMap = onChooseOnMap)
            }
        }
        if (state.isSearching) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                items(state.results, key = { it.id }) { place ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onChoose(place) }.padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(DashIcons.Pin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(place.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (place.address.isNotBlank()) {
                                Text(place.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                item(key = "hint") {
                    Text(
                        stringResource(R.string.saved_map_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LocationProblemLine(problem: LocationProblem, onOpenSettings: () -> Unit, onChooseOnMap: () -> Unit) {
    val text = when (problem) {
        LocationProblem.PermissionDenied, LocationProblem.PermissionBlocked -> R.string.booking_problem_blocked_title
        LocationProblem.ServicesOff -> R.string.booking_problem_off_title
        LocationProblem.NoFix -> R.string.booking_problem_nofix_title
        LocationProblem.OutsideServiceArea -> R.string.booking_problem_outside_body
    }
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
            if (problem == LocationProblem.PermissionBlocked) {
                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.booking_settings)) }
            } else {
                TextButton(onClick = onChooseOnMap) { Text(stringResource(R.string.booking_choose_on_map)) }
            }
        }
    }
}

@Composable
private fun PickOnMap(state: SavedPlacesUiState, kind: SavedKind, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        DashMap(state = state.map, modifier = Modifier.fillMaxSize())
        Surface(
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.raisedSurface,
            modifier = Modifier.statusBarsPadding().padding(16.dp).fillMaxWidth(),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.saved_tap_map), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onCancel) { Text(stringResource(R.string.booking_cancel)) }
            }
        }
        state.locationProblem?.takeIf { it == LocationProblem.OutsideServiceArea }?.let {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            ) {
                Text(stringResource(R.string.booking_problem_outside_body), modifier = Modifier.padding(12.dp))
            }
        }
        state.pendingPick?.let { pick ->
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.raisedSurface,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Column(Modifier.navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pick.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(
                            stringResource(
                                when (kind) {
                                    SavedKind.Home -> R.string.saved_save_home
                                    SavedKind.Work -> R.string.saved_save_work
                                    SavedKind.Other -> R.string.saved_save_place
                                },
                            ),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
