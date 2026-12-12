import org.gradle.api.GradleException
import java.io.File
import java.net.URI
import java.nio.charset.StandardCharsets

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Reads only the allowlisted public content keys. No other .env value is stored or printed.
 * Supports UTF-8 with BOM, `KEY=value`, simple quoted values, and trailing `# comments`.
 */
fun readContentEnv(file: File, keys: Set<String>): Map<String, String> {
    if (!file.isFile) return emptyMap()
    val values = mutableMapOf<String, String>()
    file.readLines(StandardCharsets.UTF_8).forEach { rawLine ->
        val line = rawLine.removePrefix("\uFEFF").trim()
        if (line.isEmpty() || line.startsWith('#')) return@forEach
        val separator = line.indexOf('=')
        if (separator <= 0) return@forEach
        val key = line.substring(0, separator).trim()
        if (key !in keys || key in values) return@forEach
        val rawValue = line.substring(separator + 1).trim()
        values[key] = when {
            rawValue.length >= 2 && (rawValue.first() == '"' || rawValue.first() == '\'') -> {
                val quote = rawValue.first()
                val end = rawValue.indexOf(quote, 1)
                if (end < 0) rawValue.substring(1) else rawValue.substring(1, end)
            }
            else -> rawValue.replace(Regex("\\s+#.*$"), "").trim()
        }
    }
    return values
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

fun resolveContentManifestUrl(
    propertyOverride: String?,
    r2PublicUrl: String,
    storagePrefix: String,
): String {
    propertyOverride?.trim()?.takeIf { it.isNotEmpty() }?.let { override ->
        requireHttpsUrl(override)
        return override
    }

    val baseValue = r2PublicUrl.trim()
    if (baseValue.isEmpty()) return ""

    val base = requireHttpsUrl(baseValue).toString().trimEnd('/')
    val prefix = storagePrefix.trim()
    if (prefix.isNotEmpty() && prefix.split('/').any { !it.matches(Regex("[A-Za-z0-9_-]+")) }) {
        throw GradleException("STORAGE_PREFIX segments may only contain letters, digits, '_' and '-'.")
    }
    val manifestUrl = if (prefix.isEmpty()) {
        "$base/android/manifest.json"
    } else {
        "$base/$prefix/android/manifest.json"
    }
    requireHttpsUrl(manifestUrl)
    return manifestUrl
}

val contentEnv = readContentEnv(
    rootProject.file(".env"),
    setOf("R2_PUBLIC_URL", "STORAGE_PREFIX"),
)
val contentManifestUrl = resolveContentManifestUrl(
    propertyOverride = providers.gradleProperty("ziyaContentManifestUrl").orNull,
    r2PublicUrl = contentEnv["R2_PUBLIC_URL"].orEmpty(),
    storagePrefix = contentEnv["STORAGE_PREFIX"].orEmpty(),
)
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
        versionCode = 4
        versionName = "1.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Only the URL assembled from the two allowlisted public fields is emitted.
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
