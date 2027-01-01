plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.rakaat.counter"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.rakaat.counter"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "1.4-library-calendar-preview"
    }

    buildTypes {
        release {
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
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    // One local-file audio player for the ayah recitations (1.3.x still builds with compileSdk 34).
    implementation("androidx.media3:media3-exoplayer:1.3.1")
}
