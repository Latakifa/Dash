package ke.dash.feature.booking

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

internal fun Context.hasLocationPermission(): Boolean = LOCATION_PERMISSIONS.any {
    ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
}

internal fun Context.isLocationOn(): Boolean {
    val manager = getSystemService(LocationManager::class.java) ?: return false
    return LocationManagerCompat.isLocationEnabled(manager)
}

internal fun Context.openAppSettings() {
    startActivitySafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
}

private fun Context.openLocationSettings() {
    startActivitySafely(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
}

private fun Context.startActivitySafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // Some stripped-down ROMs have no such screen. The popup stays up so the user can pick by hand.
    }
}

/**
 * Walks the user through the two Android prompts the pickup needs:
 * 1. the system permission dialog, then
 * 2. Google Play services' "Turn on location" dialog if location is switched off.
 *
 * [onReady] runs when both are fine. Otherwise [onUnavailable] says why, so the screen can show
 * its floating popup and let the user choose a pickup by hand.
 */
@Stable
internal class LocationRequester(
    private val context: Context,
    private val start: (userInitiated: Boolean) -> Unit,
) {
    /**
     * [userInitiated] is true when the user tapped something. Only then do we fall back to opening
     * the Settings app; we never jump there on our own.
     */
    fun request(userInitiated: Boolean) = start(userInitiated)

    fun isReadyNow(): Boolean = context.hasLocationPermission() && context.isLocationOn()
}

@Composable
internal fun rememberLocationRequester(
    onReady: () -> Unit,
    onUnavailable: (LocationProblem) -> Unit,
): LocationRequester {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnUnavailable by rememberUpdatedState(onUnavailable)

    val turnOnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK || context.isLocationOn()) {
            currentOnReady()
        } else {
            currentOnUnavailable(LocationProblem.ServicesOff)
        }
    }

    // Holder so the permission callback can reach the services check defined after it.
    val checkServices = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    checkServices[0] = { userInitiated ->
        if (context.isLocationOn()) {
            currentOnReady()
        } else {
            val settingsRequest = LocationSettingsRequest.Builder()
                .addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L).build())
                .setAlwaysShow(true)
                .build()
            LocationServices.getSettingsClient(context)
                .checkLocationSettings(settingsRequest)
                .addOnSuccessListener { currentOnReady() }
                .addOnFailureListener { error ->
                    val shown = (error as? ResolvableApiException)?.let { resolvable ->
                        runCatching {
                            turnOnLauncher.launch(IntentSenderRequest.Builder(resolvable.resolution).build())
                        }.isSuccess
                    } ?: false
                    if (!shown) {
                        // No Play services dialog (e.g. a phone without Google services).
                        if (userInitiated) context.openLocationSettings()
                        currentOnUnavailable(LocationProblem.ServicesOff)
                    }
                }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) {
            checkServices[0]?.invoke(false)
        } else {
            // After a denial, no rationale means "Don't ask again": only Settings can fix it.
            val blocked = activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)
            currentOnUnavailable(if (blocked) LocationProblem.PermissionBlocked else LocationProblem.PermissionDenied)
        }
    }

    return remember(context) {
        LocationRequester(context) { userInitiated ->
            if (context.hasLocationPermission()) {
                checkServices[0]?.invoke(userInitiated)
            } else {
                permissionLauncher.launch(LOCATION_PERMISSIONS)
            }
        }
    }
}
