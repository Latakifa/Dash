plugins {
    alias(libs.plugins.dash.android.library)
    alias(libs.plugins.dash.hilt)
}

android {
    namespace = "ke.dash.core.data"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:network"))
    api(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.tink.android)
}
