plugins {
    alias(libs.plugins.dash.android.feature)
}

android {
    namespace = "ke.dash.feature.home"
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:maps"))
}
