plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ringsizer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ringsizer"
        minSdk = 24
        targetSdk = 34
        // versionCode/versionName track the GitHub release tag number
        // (workflow publishes tag v<run_number>), so the in-app updater
        // can compare the latest release against the installed build.
        // Bump both to the next run number on every push.
        versionCode = 5
        versionName = "5"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key in CI so the APK installs directly.
            // The workflow caches the debug keystore so updates keep the
            // same signature across builds.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // QR code generation for sharing a measurement (single small library)
    implementation("com.google.zxing:core:3.5.3")
}
