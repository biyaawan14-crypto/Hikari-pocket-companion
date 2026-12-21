plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hikari.pocketcompanion"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hikari.pocketcompanion"
        minSdk = 31 // Android 12 - sesuai prioritas kompatibilitas
        targetSdk = 34
        // Tiap build CI naik versi supaya bisa dipasang menimpa versi lama.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.plus(100)) ?: 11
        versionName = "0.8.1"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // Kunci debug TETAP: APK dari tiap build CI bertanda tangan sama, jadi update bisa
    // dipasang menimpa yang lama (izin Termux & data tidak hilang). File kunci TIDAK ada
    // di repo; CI menulisnya dari secret HIKARI_DEBUG_KEYSTORE. Tanpa file -> kunci debug biasa.
    val fixedDebugKeystore = file("hikari-debug.keystore")
    signingConfigs {
        if (fixedDebugKeystore.exists()) {
            create("fixedDebug") {
                storeFile = fixedDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            if (fixedDebugKeystore.exists()) signingConfig = signingConfigs.getByName("fixedDebug")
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
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    // Dependensi sengaja minimal untuk tahap awal.
    // Tambahkan hanya setelah kebutuhan fitur dipastikan.
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // Model lokal (bundled) - tidak mengirim gambar ke mana pun
    implementation("com.google.mlkit:image-labeling:17.0.9")
    // SceneView 3D integration ditunda - perlu penyesuaian API/build
}
