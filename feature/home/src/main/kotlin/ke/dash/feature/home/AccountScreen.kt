package ke.dash.feature.home

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import ke.dash.core.data.settings.AppLanguage
import ke.dash.core.designsystem.icon.DashIcons

@Composable
internal fun AccountRoute(
    onComingSoon: () -> Unit,
    onSavedPlaces: () -> Unit,
    onEmergencyContacts: () -> Unit,
    onLanguage: () -> Unit,
    onSafety: () -> Unit,
    onSettings: () -> Unit,
    contentPadding: PaddingValues,
    viewModel: AccountViewModel = hiltViewModel(),
    photoViewModel: ProfilePhotoViewModel = hiltViewModel(),
) {
    val pickPhoto = rememberProfilePhotoPicker(photoViewModel)
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val languageName = when (AppLanguage.current(LocalContext.current)) {
        "sw" -> "Kiswahili"
        "en" -> "English"
        else -> stringResource(R.string.language_system)
    }
    AccountScreen(
        onComingSoon = onComingSoon,
        onSavedPlaces = onSavedPlaces,
        onEmergencyContacts = onEmergencyContacts,
        onLanguage = onLanguage,
        languageName = languageName,
        onSafety = onSafety,
        onSettings = onSettings,
        avatar = { ProfileAvatar(photoViewModel, size = 64.dp, onClick = pickPhoto) },
        name = profile?.fullName,
        onSignOut = viewModel::signOut,
        contentPadding = contentPadding,
    )
}

/** Account tab. Profile details arrive with the backend; until then every row except sign-out is "Coming soon". */
@Composable
internal fun AccountScreen(
    onComingSoon: () -> Unit,
    onSavedPlaces: () -> Unit,
    onEmergencyContacts: () -> Unit,
    onLanguage: () -> Unit,
    languageName: String,
    onSafety: () -> Unit,
    onSettings: () -> Unit,
    avatar: @Composable () -> Unit,
    name: String?,
    onSignOut: () -> Unit,
    contentPadding: PaddingValues,
) {
    var showMapCredits by rememberSaveable { mutableStateOf(false) }
    if (showMapCredits) MapDataCredits(onDismiss = { showMapCredits = false })

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TabTitle(stringResource(R.string.tab_account))
                if (!name.isNullOrBlank()) {
                    Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            avatar()
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction(DashIcons.Help, stringResource(R.string.account_help), onComingSoon, Modifier.weight(1f))
            QuickAction(DashIcons.Wallet, stringResource(R.string.account_payment), onComingSoon, Modifier.weight(1f))
            QuickAction(DashIcons.Shield, stringResource(R.string.services_safety), onSafety, Modifier.weight(1f))
        }

        Column {
            ListRow(DashIcons.Pin, stringResource(R.string.services_saved_places), onSavedPlaces)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ListRow(DashIcons.Contacts, stringResource(R.string.account_emergency_contacts), onEmergencyContacts)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ListRow(DashIcons.Tag, stringResource(R.string.account_promotions), onComingSoon)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ListRow(DashIcons.Globe, stringResource(R.string.account_language), onLanguage, trailing = languageName)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ListRow(Icons.Filled.Settings, stringResource(R.string.account_settings), onSettings)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ListRow(Icons.Filled.Info, stringResource(R.string.account_map_data), { showMapCredits = true })
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ListRow(Icons.AutoMirrored.Filled.ExitToApp, stringResource(R.string.home_sign_out), onSignOut, tint = MaterialTheme.colorScheme.error)
        }
    }
}

/** Credits the map and place data licences require. Keep in step with assets/places/ and the map style. */
@Composable
internal fun MapDataCredits(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_map_data)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.map_credits_osm), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.map_credits_overture), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.map_credits_foursquare), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.map_credits_routing), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.map_credits_close)) } },
    )
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}
