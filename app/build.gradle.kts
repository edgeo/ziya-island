import org.gradle.api.GradleException
import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

fun requireHttpsUrl(raw: String): URI {
    val uri = try {
        URI(raw.trim())
    } catch (error: Exception) {
        throw GradleException("Content URL is not a valid URI.")
    }
    if (!"https".equals(uri.scheme, ignoreCase = true)) {
        throw GradleException("Content URL must use HTTPS.")
    }
    if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) {
        throw GradleException("Content URL must not contain userinfo, query, or fragment.")
    }
    if (uri.host.isNullOrBlank()) {
        throw GradleException("Content URL has no valid host.")
    }
    return uri
}

val contentManifestUrl = requireHttpsUrl(
    providers.gradleProperty("ziyaContentManifestUrl").orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: "https://raw.githubusercontent.com/edgeo/ziya-island/content-dist/android/manifest.json",
).toString()
val releaseStoreFile = providers.environmentVariable("ZIYA_SIGNING_STORE_FILE").orNull

android {
    namespace = "com.example.ziya"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.ziya"
        minSdk = 29
        targetSdk = 37
        versionCode = 5
        versionName = "1.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Defaults to GitHub; override with -PziyaContentManifestUrl.
        buildConfigField("String", "CONTENT_MANIFEST_URL", "\"$contentManifestUrl\"")
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = providers.environmentVariable("ZIYA_SIGNING_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("ZIYA_SIGNING_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("ZIYA_SIGNING_KEY_PASSWORD").get()
            }
        }
    }
    buildTypes {
        release {
            if (releaseStoreFile != null) signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    androidResources {
        noCompress += "mp3"
    }
    sourceSets.getByName("androidTest").assets.srcDir(rootProject.file("content"))
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
