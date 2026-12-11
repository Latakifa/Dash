import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.lib(alias: String) = findLibrary(alias).get()
internal fun VersionCatalog.int(alias: String) = findVersion(alias).get().requiredVersion.toInt()

internal fun Project.configureApplication(ext: ApplicationExtension) = with(ext) {
    compileSdk {
        version = release(libs.int("compileSdk")) { minorApiLevel = libs.int("compileSdkMinor") }
    }
    defaultConfig {
        minSdk = libs.int("minSdk")
        targetSdk = libs.int("targetSdk")
    }
    // PropertyEscape flags the sdk.dir line in local.properties on Windows in every escaping style
    // (false positive). local.properties is machine-local and gitignored.
    lint.disable += "PropertyEscape"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

internal fun Project.configureLibrary(ext: LibraryExtension) = with(ext) {
    compileSdk {
        version = release(libs.int("compileSdk")) { minorApiLevel = libs.int("compileSdkMinor") }
    }
    defaultConfig {
        minSdk = libs.int("minSdk")
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures {
        buildConfig = true
    }
    lint.targetSdk = libs.int("targetSdk")
    testOptions.targetSdk = libs.int("targetSdk")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
