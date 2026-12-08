plugins {
    alias(libs.plugins.dash.android.library)
    alias(libs.plugins.dash.android.compose)
}

android {
    namespace = "ke.dash.core.designsystem"
}

dependencies {
    api(libs.androidx.compose.material.icons.core)
}
