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
        versionCode = 40
        versionName = "2.28.1"
        // Test build (-PtestBuild): separate app next to the published one, label always says "test"
        if (project.hasProperty("testBuild")) {
            applicationId = "com.salimtv.app.test"
            versionName = "2.28.1 test"
        }
        manifestPlaceholders["appLabel"] = if (project.hasProperty("testBuild")) "Salim TV Test" else "Salim TV"
        buildConfigField("String", "AI_URL", "\"${(project.findProperty("aiUrl") as String?) ?: ""}\"")
        buildConfigField("String", "UPDATE_URL", "\"${(project.findProperty("updateUrl") as String?) ?: ""}\"")
        buildConfigField("String", "LICENSE_URL", "\"${(project.findProperty("licenseUrl") as String?) ?: "https://salimtv-license.ahmedsalem00118.workers.dev"}\"")
        buildConfigField("String", "LICENSE_PUB", "\"${(project.findProperty("licensePub") as String?) ?: "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEApqNyhW0KALEMItqm+i8DwSs4EweeektjDaxK8gJOZbMnjq6E77FzeFBRfQDU940ElLKWVcpFd3iGc9ixLSRmlD1qJ/EEHQa9KK0g7Rebk5GCCCWd1znsF5h1HFcoNAUUJVgAbS4KlqXhLL2D1qIdXiDEapguZ8ieFY6rJ6Wzx8WUGuDya7HkTklBPT9aH4jJuJGMnu+1kkyeZoe0gIO+hqYfLnBDuSMrj4X/sL8KFF4g4dyxW+c05MPVCrTdKatFooZoa1KBPSqHyUjvKShC5LDvNd+UzdUG3oSK8DZAcCjgxMh5kTTapkkc3gAveaslAqF+v3CPGKMNOCNwZmiO0QIDAQAB"}\"")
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
    buildFeatures { compose = true; buildConfig = true }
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
