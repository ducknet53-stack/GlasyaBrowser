plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.glasya.browser"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.glasya.browser"
        // Galaxy S3 (Android 4.1-4.3, API 16-18) dahil eski cihazlar:
        // minSdk 16. API 11 (Android 3.0 Honeycomb, tablet) modern
        // Gradle/Kotlin/AndroidX ile derlenemez, o yüzden alt sınır 16.
        minSdk = 16
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        vectorDrawables.useSupportLibrary = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    }
}

dependencies {
    // API 16 uyumlu son sürümler: appcompat 1.3.1 / core-ktx 1.3.2
    // (yeni sürümler minSdk 19+ istiyor). Material kaldırıldı,
    // tema AppCompat DayNight kullanıyor.
    implementation("androidx.core:core-ktx:1.3.2")
    implementation("androidx.appcompat:appcompat:1.3.1")
}
