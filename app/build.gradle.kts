plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.salimtv.app"
    val play = project.hasProperty("play")
    compileSdk = if (play) 35 else 34

    defaultConfig {
        applicationId = "com.salimtv.app"
        minSdk = 24
        targetSdk = if (play) 35 else 34
        versionCode = 24
        versionName = "2.13.1"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    // Play upload key: comes from CI secrets only (UPLOAD_KS_PATH / UPLOAD_KS_PASS). Never commit a keystore or a password.
    signingConfigs {
        create("upload") {
            val ksPath = System.getenv("UPLOAD_KS_PATH")
            if (ksPath != null) {
                storeFile = file(ksPath)
                storePassword = System.getenv("UPLOAD_KS_PASS")
                keyAlias = "upload"
                keyPassword = System.getenv("UPLOAD_KS_PASS")
            }
        }
    }

    // Sideload (Downloader) key: CI secrets only (SIDELOAD_KS_PATH / SIDELOAD_KS_PASS).
    signingConfigs {
        create("sideload") {
            val ksPath = System.getenv("SIDELOAD_KS_PATH")
            if (ksPath != null) {
                storeFile = file(ksPath)
                storePassword = System.getenv("SIDELOAD_KS_PASS")
                keyAlias = "sideload"
                keyPassword = System.getenv("SIDELOAD_KS_PASS")
            }
        }
    }

    buildTypes {
        create("sideload") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("sideload")
            matchingFallbacks += "release"
        }
        debug { signingConfig = signingConfigs.getByName("debug") }
        release {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("upload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.3.1")
    implementation("androidx.media3:media3-ui:1.3.1")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
}
