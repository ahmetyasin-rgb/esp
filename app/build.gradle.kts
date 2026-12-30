plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.qrses.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.qrses.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // Sabit imza: yeni APK eskisinin ustune kurulur, kayitlar silinmez
    val anahtar = file("debug.keystore")
    if (anahtar.exists()) {
        signingConfigs.getByName("debug") {
            storeFile = anahtar
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
