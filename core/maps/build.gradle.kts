plugins {
    alias(libs.plugins.dash.android.library)
    alias(libs.plugins.dash.android.compose)
}

android {
    namespace = "ke.dash.core.maps"
}

dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.android)
}
