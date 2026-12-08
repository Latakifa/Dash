plugins {
    alias(libs.plugins.dash.android.feature)
}

android {
    namespace = "ke.dash.feature.auth"
}

dependencies {
    implementation(project(":core:data"))
}
