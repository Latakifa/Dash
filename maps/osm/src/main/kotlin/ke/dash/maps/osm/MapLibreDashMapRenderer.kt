package ke.dash.maps.osm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ke.dash.core.maps.DashMapRenderer
import ke.dash.core.maps.DashMapState
import ke.dash.core.model.GeoPoint
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import javax.inject.Inject
import kotlin.coroutines.resume

/** MapLibre Native implementation of [DashMapRenderer]. The only place MapLibre is used. */
class MapLibreDashMapRenderer @Inject constructor(private val config: MapConfig) : DashMapRenderer {

    @Composable
    override fun Render(state: DashMapState, modifier: Modifier, contentPadding: PaddingValues) {
        val context = LocalContext.current
        val mapView = rememberMapViewWithLifecycle()
        var map by remember { mutableStateOf<MapLibreMap?>(null) }
        var style by remember { mutableStateOf<Style?>(null) }
        // Follows the app theme (Settings › Appearance), not only the phone.
        val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val styleUrl = remember(config, dark) { config.resolvedStyleUrl(dark) }

        Box(modifier) {
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
            OsmAttribution(
                context = context,
                modifier = Modifier.align(Alignment.BottomStart).padding(contentPadding).padding(8.dp),
            )
            if (styleUrl == null) {
                Text(
                    stringResource(R.string.maps_osm_style_missing),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
        }

        LaunchedEffect(mapView) {
            val m = mapView.awaitMap()
            m.configureForLowEndDevices()
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(state.camera.toLatLng(), state.zoom))
            map = m
            style = m.awaitStyle(
                if (styleUrl != null) Style.Builder().fromUri(styleUrl)
                else Style.Builder().fromJson(FallbackStyle.json(dark)),
            ).also(DashOverlays::install)
        }

        // MapLibre's own "i" button (tile provider credits from the style) sits just above our OSM
        // credit at bottom-start, clear of the feature's overlays.
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        LaunchedEffect(map, contentPadding) {
            val ui = map?.uiSettings ?: return@LaunchedEffect
            with(density) {
                ui.attributionGravity = Gravity.BOTTOM or Gravity.START
                ui.setAttributionMargins(
                    (contentPadding.calculateStartPadding(layoutDirection) + 4.dp).roundToPx(),
                    0, 0,
                    (contentPadding.calculateBottomPadding() + 36.dp).roundToPx(),
                )
            }
        }

        LaunchedEffect(map, state.cameraRequestId) {
            if (state.cameraRequestId == 0L) return@LaunchedEffect // initial position already applied
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(state.camera.toLatLng(), state.zoom), CAMERA_ANIMATION_MS)
        }

        LaunchedEffect(map) {
            map?.addOnMapClickListener(MapLibreMap.OnMapClickListener { latLng ->
                state.onMapClick?.invoke(GeoPoint(latLng.latitude, latLng.longitude))
                true
            })
        }

        LaunchedEffect(style, state.userLocation, state.markers, state.route, state.vehicle) {
            style?.let { DashOverlays.update(it, state.userLocation, state.markers, state.route, state.vehicle) }
        }
    }

    private fun MapLibreMap.configureForLowEndDevices() {
        uiSettings.isRotateGesturesEnabled = false
        uiSettings.isTiltGesturesEnabled = false
        uiSettings.isCompassEnabled = false
        uiSettings.isLogoEnabled = false
        uiSettings.isAttributionEnabled = true
        setPrefetchZoomDelta(PREFETCH_ZOOM_DELTA) // fewer speculative tiles on 2G/3G
        setMinZoomPreference(MIN_ZOOM)
    }

    private companion object {
        const val CAMERA_ANIMATION_MS = 600
        const val PREFETCH_ZOOM_DELTA = 2
        const val MIN_ZOOM = 5.0
    }
}

@Composable
private fun OsmAttribution(context: Context, modifier: Modifier) {
    Text(
        text = stringResource(R.string.maps_osm_attribution),
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFF1B1B1B),
        modifier = modifier
            .background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
            .clickable {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(OSM_COPYRIGHT_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

private const val OSM_COPYRIGHT_URL = "https://www.openstreetmap.org/copyright"
private const val AMBIENT_CACHE_BYTES = 50L * 1024 * 1024

/** One MapView per composition, driven by the host lifecycle and destroyed with the composition. */
@Composable
private fun rememberMapViewWithLifecycle(): MapView {
    val context = LocalContext.current
    val mapView = remember {
        MapLibreInit.ensure(context.applicationContext)
        MapView(context).apply {
            onCreate(null)
            setMaximumFps(30) // smoother on low-end GPUs and saves battery
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        var last = Lifecycle.State.CREATED
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
            last = event.targetState
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (last.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (last.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }
    return mapView
}

private object MapLibreInit {
    @Volatile private var done = false

    fun ensure(appContext: Context) {
        if (done) return
        synchronized(this) {
            if (done) return
            MapLibre.getInstance(appContext)
            // Tiles viewed once stay cached: big savings on slow, metered connections.
            OfflineManager.getInstance(appContext).setMaximumAmbientCacheSize(
                AMBIENT_CACHE_BYTES,
                object : OfflineManager.FileSourceCallback {
                    override fun onSuccess() = Unit
                    override fun onError(message: String) = Unit
                },
            )
            done = true
        }
    }
}

private suspend fun MapView.awaitMap(): MapLibreMap = suspendCancellableCoroutine { cont ->
    getMapAsync { if (cont.isActive) cont.resume(it) }
}

private suspend fun MapLibreMap.awaitStyle(builder: Style.Builder): Style = suspendCancellableCoroutine { cont ->
    setStyle(builder) { if (cont.isActive) cont.resume(it) }
}

internal fun GeoPoint.toLatLng() = LatLng(latitude, longitude)
