plugins {
    id("com.android.application")
}

android {
    namespace = "app.lockart"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.lockart"
        minSdk = 33          // the Pixel 7a shipped with Android 13
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// No third-party dependencies: everything uses the Android platform itself.
