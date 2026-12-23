plugins {
    id("com.android.application")
}

// Version lives in BuildInfo.java so the Gradle and on-device (build.sh) builds always agree.
val buildInfo = file("src/main/java/app/buddy/assistant/BuildInfo.java").readText()
val appVersionName = Regex("""VERSION = "([^"]+)"""").find(buildInfo)!!.groupValues[1]
val appVersionCode = Regex("""VERSION_CODE = (\d+)""").find(buildInfo)!!.groupValues[1].toInt()

android {
    // proot for the built-in Linux ships as native libraries and must be extracted to disk to run
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
    namespace = "app.buddy.assistant"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.buddy.assistant"
        minSdk = 30
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    // Release signing comes from environment variables (set as GitHub Actions secrets).
    // Without them, assembleRelease produces an unsigned APK.
    val keystorePath = System.getenv("BUDDY_KEYSTORE")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("BUDDY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BUDDY_KEY_ALIAS") ?: "buddy"
                keyPassword = System.getenv("BUDDY_KEY_PASSWORD") ?: System.getenv("BUDDY_KEYSTORE_PASSWORD")
            }
        }
    }

    // github: the release on GitHub, which updates itself from GitHub releases.
    // fdroid: built and signed by F-Droid from this source; the same app without the self-updater (F-Droid updates it).
    // device: target-specific adaptation (UI/perf/ABI). Keep one codebase.
    flavorDimensions += listOf("store", "device")
    productFlavors {
        create("github") { dimension = "store" }
        create("fdroid") { dimension = "store" }

        create("realmeC33") {
            dimension = "device"
            // Realme C33 (RMX3624) - Android 13, arm64-v8a, compact phone.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            resValue("string", "buddy_device_profile", "realme_c33")
            buildConfigField("String", "BUDDY_DEVICE_PROFILE", "\"realme_c33\"")
            buildConfigField("String", "BUDDY_DEVICE_LABEL", "\"Realme C33\"")
        }
        create("realmePad73") {
            dimension = "device"
            // Realme Pad 73 (tablet) - larger screen / density / touch-first.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            resValue("string", "buddy_device_profile", "realme_pad_73")
            buildConfigField("String", "BUDDY_DEVICE_PROFILE", "\"realme_pad_73\"")
            buildConfigField("String", "BUDDY_DEVICE_LABEL", "\"Realme Pad 73\"")
        }
        create("blissOsX86") {
            dimension = "device"
            // Bliss OS on PC (x86_64) - mouse/keyboard/large screens/windows.
            ndk { abiFilters += listOf("x86_64", "x86") }
            resValue("string", "buddy_device_profile", "bliss_x86_64")
            buildConfigField("String", "BUDDY_DEVICE_PROFILE", "\"bliss_x86_64\"")
            buildConfigField("String", "BUDDY_DEVICE_LABEL", "\"Bliss OS x86_64\"")
        }
    }

    // No Google-only dependency blob and no git details in the APK: F-Droid requires the first, and both keep the
    // fdroid APK the same whoever builds it (F-Droid's reproducible build compares its APK with the one on GitHub).
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            vcsInfo.include = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    // the formula engine (JLaTeXMath), kept as source under third_party/ (see third_party/README.md)
    sourceSets {
        getByName("main") {
            java.srcDir("../third_party/jlatexmath/java")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }
}

dependencies {
    // On-device OCR for VisionEngine (bundled model, no Play Services download required at runtime).
    implementation("com.google.mlkit:text-recognition:16.0.1")
}
