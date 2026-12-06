plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val playDistribution = providers.gradleProperty("playDistribution").orNull == "true"

android {
    // All picker languages must be available offline on every Play installation.
    bundle.language.enableSplit = false
    buildFeatures { buildConfig = true }
    sourceSets["release"].manifest.srcFile(if (playDistribution) "src/play/AndroidManifest.xml" else "src/direct/AndroidManifest.xml")
    sourceSets["debug"].manifest.srcFile(if (playDistribution) "src/play/AndroidManifest.xml" else "src/direct/AndroidManifest.xml")
    namespace = "com.usbscreensaver"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.usbscreensaver"
        minSdk = if (playDistribution) 24 else 21
        targetSdk = if (playDistribution) 36 else 34
        versionCode = 57
        versionName = "1.3.46"
        buildConfigField("String", "GALLERY_BUCKET", "\"slideshow-864f5.firebasestorage.app\"")
        buildConfigField("boolean", "PLAY_DISTRIBUTION", playDistribution.toString())

    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = null
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-ktx:1.8.2")
}





