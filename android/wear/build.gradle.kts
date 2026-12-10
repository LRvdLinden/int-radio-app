import java.io.File
import java.util.Properties

// Tunr voor Wear OS (zie README.md in deze map). Zelfde applicationId als de telefoon-app (zelfde Play-vermelding,
// en de Wearable Data Layer werkt alleen tussen apps met dezelfde id en dezelfde sleutel).
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val buildNumber = (findProperty("TUNR_BUILD") as String?)?.toIntOrNull() ?: 1
val marketing = (findProperty("TUNR_VERSION") as String?) ?: "1.0.0"

val localProps = Properties().apply {
    val f = File(rootDir, "local.properties"); if (f.exists()) f.inputStream().use { load(it) }
}
fun key(name: String): String = (System.getenv(name) ?: localProps.getProperty(name) ?: "").trim().replace("\"", "")

android {
    namespace = "nl.lrvdlinden.tunr.wear"
    compileSdk = 35

    defaultConfig {
        applicationId = "nl.lrvdlinden.tunr"
        minSdk = 30
        targetSdk = 35
        // Eigen reeks naast de telefoon-app: TUNR_BUILD * 10 + 1 (build 52 → 521), zie README.md
        versionCode = buildNumber * 10 + 1
        versionName = marketing
        buildConfigField("int", "TUNR_BUILD", buildNumber.toString())
    }

    val keystorePath = key("TUNR_KEYSTORE")
    val hasKeystore = keystorePath.isNotEmpty() && file(keystorePath).exists()
    signingConfigs {
        if (hasKeystore) create("tunr") {
            storeFile = file(keystorePath)
            storePassword = key("TUNR_KEYSTORE_PASSWORD")
            keyAlias = key("TUNR_KEY_ALIAS").ifEmpty { "tunr" }
            keyPassword = key("TUNR_KEY_PASSWORD").ifEmpty { key("TUNR_KEYSTORE_PASSWORD") }
        }
    }

    buildTypes {
        release {
            // Klein houden voor het horloge (o.a. material-icons-extended): R8 + ongebruikte resources weg
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasKeystore) signingConfigs.getByName("tunr") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources { excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES") }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")

    // Compose for Wear OS
    val wearCompose = "1.4.0"
    implementation("androidx.wear.compose:compose-material:$wearCompose")
    implementation("androidx.wear.compose:compose-foundation:$wearCompose")
    implementation("androidx.wear.compose:compose-navigation:$wearCompose")
    implementation("androidx.wear:wear-input:1.1.0")
    implementation("androidx.wear:wear-remote-interactions:1.0.0")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Afspelen op het horloge (Bluetooth-audio): ExoPlayer + MediaSessionService
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-session:$media3")

    // Koppeling met de telefoon-app (Wearable Data Layer)
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
}
