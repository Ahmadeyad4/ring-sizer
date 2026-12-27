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
        // (workflow publishes tag v<run_number> and passes
        // -PversionCode=<run_number>), so the in-app updater can
        // compare the latest release against the installed build.
        val vc = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 6
        versionCode = vc
        versionName = vc.toString()
    }

    signingConfigs {
        // Fixed release key: the workflow decrypts the keystore from
        // signing/release.jks.enc with the KEYSTORE_PASSWORD secret
        // and passes its path/password via environment variables.
        // The key itself and its password never live in this repo.
        // Without those variables (local builds) it falls back to debug.
        create("releaseKey") {
            val ksPath = System.getenv("KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS") ?: "ringsizer"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (!System.getenv("KEYSTORE_PATH").isNullOrBlank()) {
                signingConfigs.getByName("releaseKey")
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
}

dependencies {
    // QR code generation for sharing a measurement (single small library)
    implementation("com.google.zxing:core:3.5.3")
}
