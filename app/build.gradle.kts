import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val signingProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseStorePath = signingProps.getProperty("storeFile")
    ?: System.getenv("WHALEBEAT_KEYSTORE")
val releaseStoreFile = releaseStorePath?.let { rootProject.file(it) }
val hasReleaseKey = releaseStoreFile?.exists() == true

android {
    namespace = "com.whalebeat.tv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.whalebeat.tv"
        minSdk = 21
        targetSdk = 34
        versionCode = 20
        versionName = "1.4.0"

        // The client is written in pure Kotlin/Java. Restricting packaged native
        // libraries to armeabi-v7a keeps the deliverable compatible with 32-bit
        // Android TV boxes while the DEX code itself stays ABI independent.
        ndk {
            abiFilters += listOf("armeabi-v7a")
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = signingProps.getProperty("storePassword")
                    ?: System.getenv("WHALEBEAT_STORE_PASSWORD").orEmpty()
                keyAlias = signingProps.getProperty("keyAlias")
                    ?: System.getenv("WHALEBEAT_KEY_ALIAS").orEmpty()
                keyPassword = signingProps.getProperty("keyPassword")
                    ?: System.getenv("WHALEBEAT_KEY_PASSWORD").orEmpty()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // Acceptance build: same minified/release pipeline (so the frame rate
        // the reviewer sees is the real one) but a separate applicationId, so it
        // can sit side by side with the installed 1.3.3 for an A/B comparison.
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev11"
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=kotlin.RequiresOptIn")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*"
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")

    implementation("androidx.compose.ui:ui:1.6.0")
    implementation("androidx.compose.ui:ui-graphics:1.6.0")
    implementation("androidx.compose.ui:ui-tooling-preview:1.6.0")
    implementation("androidx.compose.foundation:foundation:1.6.0")
    implementation("androidx.compose.animation:animation:1.6.0")
    implementation("androidx.compose.material3:material3:1.1.2")
    implementation("androidx.compose.material:material-icons-core:1.6.0")
    implementation("androidx.compose.material:material-icons-extended:1.6.0")

    implementation("io.coil-kt:coil-compose:2.5.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-common:1.3.1")

    debugImplementation("androidx.compose.ui:ui-tooling:1.6.0")
}
