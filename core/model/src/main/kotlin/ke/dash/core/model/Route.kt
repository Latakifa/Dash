package ke.dash.core.model

/** A route between two points. [path] is the polyline to draw, start to end. */
data class Route(
    val origin: GeoPoint,
    val destination: GeoPoint,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val path: List<GeoPoint>,
)
