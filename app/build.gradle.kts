plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ytdlpAndroid = "0.18.1"
val keystore: String? = System.getenv("REELDECK_KEYSTORE")

android {
    namespace = "io.github.andreiculeva.reeldeck"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.andreiculeva.reeldeck"
        minSdk = 29
        // 34 on purpose: from 35 on, Android stops background work after six hours a day
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("REELDECK_KEYSTORE_PASSWORD")
            keyAlias = "reeldeck"
            keyPassword = System.getenv("REELDECK_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            // yt-dlp's library finds its classes by name, and readable crash reports are worth more than a smaller file
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    // One APK for each kind of processor: phones, old phones, and emulators
    splits.abi {
        isEnable = true
        reset()
        include("arm64-v8a", "armeabi-v7a", "x86_64")
        isUniversalApk = false
    }

    packaging { jniLibs { useLegacyPackaging = true } }   // Python and FFmpeg have to be unpacked to run
    androidResources { noCompress += listOf("ttf") }

    // The app does without AndroidX widgets
    lint { checkReleaseBuilds = false; abortOnError = true; disable += "AppCompatCustomView" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdlpAndroid")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdlpAndroid")
    // Finds the subject of a photo on the phone itself. Its model comes from Google Play services the first time.
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    testImplementation(kotlin("test-junit"))
}
