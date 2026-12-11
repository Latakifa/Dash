import java.util.Properties

plugins {
    alias(libs.plugins.dash.android.library)
    alias(libs.plugins.dash.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// Machine-local settings live only in local.properties (gitignored). Blank means "use the fake".
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localProp(key: String): String = localProps.getProperty(key, "").trim()

android {
    namespace = "ke.dash.core.data"

    defaultConfig {
        // Routing server, e.g. http://localhost:5000 (debug, via adb reverse) or https://routing.example.com.
        buildConfigField("String", "OSRM_BASE_URL", "\"${localProp("OSRM_BASE_URL")}\"")
        // Supabase project (https://<ref>.supabase.co) and its publishable key. Blank: fake sign-in.
        buildConfigField("String", "SUPABASE_URL", "\"${localProp("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${localProp("SUPABASE_PUBLISHABLE_KEY")}\"")
    }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:maps"))
    implementation(project(":core:network"))
    api(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.tink.android)
    implementation(libs.kotlinx.serialization.json)
}
