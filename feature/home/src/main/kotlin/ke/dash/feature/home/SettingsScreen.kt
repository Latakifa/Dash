package ke.dash.feature.home

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.maps.places.RecentPlacesRepository
import ke.dash.core.data.settings.AppLanguage
import ke.dash.core.data.settings.AppTheme
import ke.dash.core.data.settings.ThemeMode
import kotlinx.coroutines.launch
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import ke.dash.core.data.profile.PersonName
import ke.dash.core.data.profile.ProfileRepository
import ke.dash.core.data.profile.SaveResult
import ke.dash.core.data.profile.UserProfile
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val recentPlaces: RecentPlacesRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {
    val profile: StateFlow<UserProfile?> = profiles.profile

    /** Saves the name to the account; [onResult] runs on the main thread. */
    fun saveName(name: String, onResult: (SaveResult) -> Unit) {
        viewModelScope.launch { onResult(runCatching { profiles.setName(name) }.getOrDefault(SaveResult.NetworkError)) }
    }

    fun clearRecentPlaces(onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { recentPlaces.clear() }
            onDone()
        }
    }
}

/** Account › Settings: appearance, language, location and privacy, and about. */
@Composable
internal fun SettingsRoute(
    onBack: () -> Unit,
    onLanguage: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    photoViewModel: ProfilePhotoViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val pickPhoto = rememberProfilePhotoPicker(photoViewModel)
    val photo by photoViewModel.photo.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    var editingName by rememberSaveable { mutableStateOf(false) }
    val themeMode by AppTheme.mode(context).collectAsStateWithLifecycle()
    var locationAllowed by remember { mutableStateOf(context.hasLocationPermission()) }
    // Back from the phone's settings: show the new permission.
    LifecycleResumeEffect(Unit) {
        locationAllowed = context.hasLocationPermission()
        onPauseOrDispose { }
    }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var showCredits by rememberSaveable { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(false) }

    SettingsScreen(
        profile = {
            ProfileSection(
                avatar = { ProfileAvatar(photoViewModel, size = 72.dp, onClick = pickPhoto) },
                hasPhoto = photo != null,
                onPick = pickPhoto,
                onRemove = photoViewModel::remove,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingRow(
                stringResource(R.string.settings_name),
                profile?.fullName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.settings_name_missing),
                onClick = { editingName = true },
            )
        },
        themeMode = themeMode,
        onThemeMode = { AppTheme.set(context, it) },
        languageName = when (AppLanguage.current(context)) {
            "sw" -> "Kiswahili"
            "en" -> "English"
            else -> stringResource(R.string.language_system)
        },
        onLanguage = onLanguage,
        locationAllowed = locationAllowed,
        onLocation = { context.openAppDetails() },
        recentCleared = cleared,
        onClearRecent = { confirmClear = true },
        onMapData = { showCredits = true },
        version = remember { context.versionName() },
        onBack = onBack,
    )

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.settings_clear_recent_title)) },
            text = { Text(stringResource(R.string.settings_clear_recent_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearRecentPlaces { cleared = true }
                }) { Text(stringResource(R.string.settings_clear), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
    if (showCredits) MapDataCredits(onDismiss = { showCredits = false })
    if (editingName) {
        NameDialog(
            initial = profile?.fullName.orEmpty(),
            onSave = { name, onResult -> viewModel.saveName(name, onResult) },
            onDismiss = { editingName = false },
        )
    }
}

/** Edit the account name. Stays open with a message when it can't be saved. */
@Composable
private fun NameDialog(initial: String, onSave: (String, (SaveResult) -> Unit) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<SaveResult?>(null) }
    val save = {
        if (!saving) {
            saving = true
            onSave(text) { result ->
                saving = false
                if (result == SaveResult.Saved) onDismiss() else error = result
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_name_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(PersonName.MAX_LENGTH); error = null },
                singleLine = true,
                enabled = !saving,
                isError = error != null,
                supportingText = error?.let {
                    {
                        Text(
                            stringResource(
                                if (it == SaveResult.Invalid) R.string.settings_name_invalid else R.string.settings_name_network,
                            ),
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = {
            TextButton(onClick = { save() }, enabled = !saving && PersonName.normalize(text) != null) {
                Text(stringResource(R.string.settings_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

@Composable
internal fun SettingsScreen(
    profile: @Composable () -> Unit,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    languageName: String,
    onLanguage: () -> Unit,
    locationAllowed: Boolean,
    onLocation: () -> Unit,
    recentCleared: Boolean,
    onClearRecent: () -> Unit,
    onMapData: () -> Unit,
    version: String,
    onBack: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.home_back))
            }
            Text(stringResource(R.string.account_settings), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            SectionTitle(stringResource(R.string.settings_profile))
            profile()

            SectionTitle(stringResource(R.string.settings_appearance))
            Column(Modifier.selectableGroup()) {
                ThemeOption(stringResource(R.string.settings_theme_system), themeMode == ThemeMode.System) { onThemeMode(ThemeMode.System) }
                ThemeOption(stringResource(R.string.settings_theme_light), themeMode == ThemeMode.Light) { onThemeMode(ThemeMode.Light) }
                ThemeOption(stringResource(R.string.settings_theme_dark), themeMode == ThemeMode.Dark) { onThemeMode(ThemeMode.Dark) }
            }

            SectionTitle(stringResource(R.string.settings_general))
            SettingRow(stringResource(R.string.account_language), languageName, onLanguage)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingRow(
                stringResource(R.string.settings_location),
                stringResource(if (locationAllowed) R.string.settings_location_on else R.string.settings_location_off),
                onLocation,
            )

            SectionTitle(stringResource(R.string.settings_privacy))
            SettingRow(
                stringResource(R.string.settings_clear_recent),
                stringResource(if (recentCleared) R.string.settings_clear_recent_done else R.string.settings_clear_recent_sub),
                onClearRecent,
            )
            Text(
                stringResource(R.string.settings_privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )

            SectionTitle(stringResource(R.string.settings_about))
            SettingRow(stringResource(R.string.account_map_data), stringResource(R.string.settings_map_data_sub), onMapData)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingRow(stringResource(R.string.settings_version), version, onClick = null)
            Spacer(Modifier.heightIn(min = 24.dp))
        }
    }
}

/** Profile photo: add, change or remove. */
@Composable
private fun ProfileSection(avatar: @Composable () -> Unit, hasPhoto: Boolean, onPick: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        avatar()
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.profile_photo), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.profile_photo_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row {
                TextButton(onClick = onPick) {
                    Text(stringResource(if (hasPhoto) R.string.profile_photo_change else R.string.profile_photo_add), fontWeight = FontWeight.Bold)
                }
                if (hasPhoto) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.profile_photo_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun ThemeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        RadioButton(selected = selected, onClick = null)
    }
}

@Composable
private fun SettingRow(title: String, value: String, onClick: (() -> Unit)?) {
    val clickable = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Column(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).then(clickable).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Context.hasLocationPermission(): Boolean =
    listOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION).any {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

private fun Context.openAppDetails() {
    runCatching {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}

private fun Context.versionName(): String = runCatching {
    packageManager.getPackageInfo(packageName, 0).versionName
}.getOrNull().orEmpty()
