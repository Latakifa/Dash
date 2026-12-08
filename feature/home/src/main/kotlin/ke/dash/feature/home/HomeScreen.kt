package ke.dash.feature.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ke.dash.core.maps.DashMap

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

private fun Context.hasLocationPermission() = LOCATION_PERMISSIONS.any {
    ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
}

@Composable
internal fun HomeRoute(onWhereTo: () -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current

    var reasonAnswered by rememberSaveable { mutableStateOf(false) }
    var blockedInSettings by rememberSaveable { mutableStateOf(false) }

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

    HomeScreen(
        state = state,
        onWhereTo = onWhereTo,
        onRecenter = viewModel::recenter,
        onSignOut = viewModel::signOut,
        onEnableLocation = {
            if (blockedInSettings) {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            } else {
                launcher.launch(LOCATION_PERMISSIONS)
            }
        },
        enableLocationLabel = if (blockedInSettings) R.string.home_location_open_settings else R.string.home_location_turn_on,
        onRetryLocate = viewModel::locate,
    )
}

@Composable
internal fun HomeScreen(
    state: HomeUiState,
    onWhereTo: () -> Unit,
    onRecenter: () -> Unit,
    onSignOut: () -> Unit,
    onEnableLocation: () -> Unit,
    enableLocationLabel: Int,
    onRetryLocate: () -> Unit,
) {
    val navBars = WindowInsets.navigationBars.asPaddingValues()
    Box(Modifier.fillMaxSize()) {
        DashMap(
            state = state.map,
            modifier = Modifier.fillMaxSize(),
            // Space taken by the bottom controls, so attribution stays visible above them.
            contentPadding = PaddingValues(bottom = navBars.calculateBottomPadding() + BOTTOM_CONTROLS_HEIGHT),
        )
        // Map tiles are light in both themes; a scrim keeps the status bar icons readable.
        Box(
            Modifier.fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
        )

        Column(Modifier.statusBarsPadding().padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Surface(shape = CircleShape, shadowElevation = 2.dp) {
                IconButton(onClick = onSignOut) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = stringResource(R.string.home_sign_out))
                }
            }
            when {
                state.access == LocationAccess.Denied ->
                    Banner(stringResource(R.string.home_location_off_banner), stringResource(enableLocationLabel), onEnableLocation)
                state.locationUnavailable ->
                    Banner(stringResource(R.string.home_location_unavailable_banner), stringResource(R.string.home_location_retry), onRetryLocate)
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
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

@Composable
private fun Banner(message: String, action: String, onAction: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier.padding(top = 12.dp).fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            TextButton(onClick = onAction) { Text(action, color = MaterialTheme.colorScheme.inversePrimary) }
        }
    }
}

private val BOTTOM_CONTROLS_HEIGHT = 88.dp
