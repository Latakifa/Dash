plugins {
    alias(libs.plugins.dash.android.library)
    alias(libs.plugins.dash.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "ke.dash.core.network"
}

dependencies {
    api(libs.retrofit)
    api(libs.okhttp)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
}
