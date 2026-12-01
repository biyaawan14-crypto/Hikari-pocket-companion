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
        versionCode = 10
        versionName = "0.8.0"

        vectorDrawables {
            useSupportLibrary = true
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
