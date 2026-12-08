package ke.dash.core.data.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import android.os.CancellationSignal
import dagger.hilt.android.qualifiers.ApplicationContext
import ke.dash.core.model.GeoPoint
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.coroutines.resume

/**
 * Platform LocationManager (no Google Play services dependency: smaller APK, works on any phone).
 * Uses a fresh-enough last known fix first, then asks for one current fix.
 */
class PlatformLocationRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : LocationRepository {

    private val locationManager = context.getSystemService(LocationManager::class.java)

    override suspend fun currentLocation(): GeoPoint? {
        if (!hasPermission() || !LocationManagerCompat.isLocationEnabled(locationManager)) return null
        val providers = providers()
        if (providers.isEmpty()) return null

        lastKnown(providers)?.let { return it.toGeoPoint() }
        // Ask every enabled provider at once and take the first fix: indoors the network provider
        // usually wins, outdoors GPS; waiting on one provider can leave the user without a dot.
        return withTimeoutOrNull(FIX_TIMEOUT_MS) {
            channelFlow { providers.forEach { provider -> launch { currentFix(provider)?.let { send(it) } } } }
                .firstOrNull()
        }?.toGeoPoint()
    }

    private fun hasPermission(): Boolean = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ).any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    private fun providers(): List<String> {
        // Order only matters for logging/debugging; all are queried in parallel.
        val preferred = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER) // fast, low power; good enough for pickup
            add(LocationManager.GPS_PROVIDER)
        }
        return preferred.filter { locationManager.isProviderEnabled(it) }
    }

    @Suppress("MissingPermission") // checked in hasPermission()
    private fun lastKnown(providers: List<String>): Location? = providers
        .mapNotNull { runCatching { locationManager.getLastKnownLocation(it) }.getOrNull() }
        .filter { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < MAX_AGE_NANOS }
        .minByOrNull { it.accuracy }

    @Suppress("MissingPermission") // checked in hasPermission()
    private suspend fun currentFix(provider: String): Location? = suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        runCatching {
            LocationManagerCompat.getCurrentLocation(
                locationManager, provider, signal, ContextCompat.getMainExecutor(context),
            ) { location -> if (cont.isActive) cont.resume(location) }
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }

    private fun Location.toGeoPoint() = GeoPoint(latitude, longitude)

    private companion object {
        const val FIX_TIMEOUT_MS = 20_000L
        const val MAX_AGE_NANOS = 2L * 60 * 1_000_000_000 // 2 minutes
    }
}
