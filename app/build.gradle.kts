import java.time.LocalDate
import java.time.ZoneOffset

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// The app's version. Bump this for each release; the build number comes from CI.
val appVersion = "2.0.0-beta"

// Version 2 is developed on the v2 branch and installs as a separate "cdcat beta" app next to 1.0.
// When v2 replaces 1.0: remove the suffix, set returnScheme back to "cdcat", and rename in strings.xml.
val betaSuffix = ".beta"
val returnScheme = "cdcatbeta"

// CI signs with a stable key when these env vars are present (see README),
// so new APKs install over old ones without losing data.
val releaseKeystore: String? = System.getenv("CDCAT_KEYSTORE")
val releaseKeystorePassword: String? = System.getenv("CDCAT_KEYSTORE_PASSWORD")

android {
    namespace = "io.github.ffx271.cdcat"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.ffx271.cdcat"
        applicationIdSuffix = betaSuffix
        manifestPlaceholders["returnScheme"] = returnScheme
        buildConfigField("String", "RETURN_SCHEME", "\"$returnScheme\"")
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = appVersion
        buildConfigField(
            "String",
            "BUILD_DATE",
            "\"" + LocalDate.now(ZoneOffset.UTC).toString() + "\"",
        )
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("cdcat") {
                storeFile = file(releaseKeystore)
                storePassword = releaseKeystorePassword
                keyAlias = "cdcat"
                keyPassword = releaseKeystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (releaseKeystore != null) {
                signingConfigs.getByName("cdcat")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.browser:browser:1.8.0")

    val camerax = "1.4.1"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // On-device text recognition (Latin script, model bundled in the app: works offline).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    testImplementation("junit:junit:4.13.2")
}
