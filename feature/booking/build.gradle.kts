plugins {
    alias(libs.plugins.dash.android.feature)
}

android {
    namespace = "ke.dash.feature.booking"
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:maps"))
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    implementation(libs.play.services.location)
}
