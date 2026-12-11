package ke.dash.core.maps

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Route

/** Everything a feature may ask the map to show. Provider-agnostic. */
@Immutable
data class DashMapState(
    /** Every map opens on Murang'a Town, our service area. */
    val camera: GeoPoint = GeoPoint.MurangaTown,
    val zoom: Double = 14.0,
    /**
     * The map moves to [camera]/[zoom] when first shown and whenever this id changes,
     * so features can re-centre on the same point (e.g. a "my location" button).
     */
    val cameraRequestId: Long = 0,
    /** Drawn as a "you are here" dot. Null hides it. */
    val userLocation: GeoPoint? = null,
    val markers: List<GeoPoint> = emptyList(),
    /** The rider's bike during a trip. Null hides it. */
    val vehicle: GeoPoint? = null,
    val route: Route? = null,
    val onMapClick: ((GeoPoint) -> Unit)? = null,
)

/** Implemented by a map provider module (e.g. :maps:osm) and supplied by :app. */
interface DashMapRenderer {
    /**
     * [contentPadding] is the area covered by the feature's overlays (search bars, sheets).
     * Attribution and map controls are kept inside it so they are never hidden.
     */
    @Composable
    fun Render(state: DashMapState, modifier: Modifier, contentPadding: PaddingValues)
}

val LocalDashMapRenderer = staticCompositionLocalOf<DashMapRenderer> {
    error("No DashMapRenderer provided. :app must provide one via LocalDashMapRenderer.")
}

/** The only map composable features should use. */
@Composable
fun DashMap(state: DashMapState, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues()) {
    LocalDashMapRenderer.current.Render(state, modifier, contentPadding)
}
