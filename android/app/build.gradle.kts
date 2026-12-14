import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Firebase is ready, but only active when google-services.json exists (it is not in git).
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// The release script (release.sh) counts the version up. Each release needs a higher versionCode,
// else the in-app update does not see it and Android refuses it.
val appVersion = Properties().apply {
    rootProject.file("version.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "de.gayjetlag.schule"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.gayjetlag.schule"
        minSdk = 29
        targetSdk = 35
        versionCode = appVersion.getProperty("versionCode", "1").toInt()
        versionName = appVersion.getProperty("versionName", "0.1.0")
        // S24 = arm64. x86_64 only for an emulator on the PC.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    signingConfigs {
        val store = local.getProperty("schule.store")
        if (store != null && file(store).exists()) {
            create("release") {
                storeFile = file(store)
                storePassword = local.getProperty("schule.storePassword")
                keyAlias = local.getProperty("schule.keyAlias")
                keyPassword = local.getProperty("schule.keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // ./gradlew assembleDebug -PbaseUrl=https://schule.gayjetlag.de talks to the real server (no adb reverse needed)
            val debugUrl = (project.findProperty("baseUrl") as String?) ?: "http://localhost:8000"
            buildConfigField("String", "BASE_URL", "\"$debugUrl\"")
            // -Pbench: not debuggable, so that ART compiles it like a release (for frame measurements)
            isDebuggable = !project.hasProperty("bench")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("String", "BASE_URL", "\"https://schule.gayjetlag.de\"")
            // Own release key from local.properties, else the debug key so that the build still works
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    // Installs the baseline profile (src/main/baseline-prof.txt) also for an APK from the in-app update
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.security:security-crypto:1.0.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
