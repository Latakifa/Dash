package ke.dash.core.model

/** WGS84 coordinate. Our own type so features never depend on a map SDK. */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0) { "latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "longitude out of range: $longitude" }
    }

    companion object {
        /** Nairobi CBD (Kenyatta Avenue), used when the user's location is unknown. */
        val NairobiCbd = GeoPoint(-1.2864, 36.8172)
        /** Murang'a Town, default starting point. */
        val MurangaTown = GeoPoint(-0.7196, 37.1526)
    }
}
