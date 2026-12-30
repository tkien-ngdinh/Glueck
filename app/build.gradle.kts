import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val useFirebaseEmulator = localProps.getProperty("USE_FIREBASE_EMULATOR", "false").toBoolean()
val useFirebaseCloud = localProps.getProperty("USE_FIREBASE_CLOUD", "false").toBoolean()
val hasCloudConfig = file("google-services.json").exists()
if (hasCloudConfig) {
    apply(plugin = "com.google.gms.google-services")
}
if (useFirebaseCloud && !useFirebaseEmulator && !hasCloudConfig) {
    throw GradleException("USE_FIREBASE_CLOUD=true needs app/google-services.json (see docs/SETUP.md, section 5).")
}
val firebaseEmulatorHost = localProps.getProperty("FIREBASE_EMULATOR_HOST", "10.0.2.2")
val vietmapApiKey = localProps.getProperty("VIETMAP_API_KEY", "").trim()
val defaultGlueckBackendBaseUrl = if (useFirebaseEmulator) "" else "https://glueck.onrender.com"
val glueckBackendBaseUrl = localProps.getProperty("GLUECK_BACKEND_BASE_URL", defaultGlueckBackendBaseUrl).trim()

android {
    namespace = "com.glueck.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.glueck.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // LiveKit, MapLibre and ML Kit ship large .so files. 32-bit x86 has no target device, and
        // packaging it is what pushes :app:packageDebug over the edge on CI.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }

        buildConfigField("boolean", "USE_FIREBASE_EMULATOR", useFirebaseEmulator.toString())
        buildConfigField("boolean", "USE_FIREBASE_CLOUD", useFirebaseCloud.toString())
        buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"$firebaseEmulatorHost\"")
        buildConfigField("String", "VIETMAP_API_KEY", "\"$vietmapApiKey\"")
        buildConfigField("String", "GLUECK_BACKEND_BASE_URL", "\"$glueckBackendBaseUrl\"")
    }

    buildTypes {
        release {
            // R8 stays off until the release build has been run on a device; the keep rules are
            // ready for when it is turned on.
            optimization {
                enable = false
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation("androidx.sqlite:sqlite-bundled:2.5.2")
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.biometric)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.functions)
    implementation(libs.firebase.messaging)
    implementation(libs.livekit.android)
    implementation(libs.maplibre.android)
    implementation(libs.play.services.location)
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    // android.jar only stubs org.json; the C11 HTTP client parses JSON in unit tests.
    testImplementation("org.json:json:20240303")

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
