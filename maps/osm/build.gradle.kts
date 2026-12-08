plugins {
    alias(libs.plugins.dash.android.library)
    alias(libs.plugins.dash.android.compose)
    alias(libs.plugins.dash.hilt)
}

android {
    namespace = "ke.dash.maps.osm"
}

dependencies {
    implementation(project(":core:maps"))
    implementation(libs.maplibre.android)
    implementation(libs.androidx.lifecycle.runtime.compose)
}
