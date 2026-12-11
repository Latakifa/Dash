import java.util.Properties

plugins {
    alias(libs.plugins.dash.android.application)
    alias(libs.plugins.dash.android.compose)
    alias(libs.plugins.dash.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// Secrets live only in local.properties (gitignored). Missing values fall back to "".
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localProp(key: String): String = localProps.getProperty(key, "").trim()

android {
    namespace = "ke.dash.customer"

    defaultConfig {
        applicationId = "ke.dash.customer"
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "MAPLIBRE_STYLE_URL", "\"${localProp("MAPLIBRE_STYLE_URL")}\"")
        buildConfigField("String", "MAPLIBRE_API_KEY", "\"${localProp("MAPLIBRE_API_KEY")}\"")
        // Optional: a dark map for dark mode, e.g. https://tiles.openfreemap.org/styles/dark
        buildConfigField("String", "MAPLIBRE_STYLE_URL_DARK", "\"${localProp("MAPLIBRE_STYLE_URL_DARK")}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:network"))
    implementation(project(":core:maps"))
    implementation(project(":maps:osm"))
    implementation(project(":feature:auth"))
    implementation(project(":feature:home"))
    implementation(project(":feature:booking"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
}
