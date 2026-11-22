plugins {
    id("com.android.application")
}

// Stand-in Instagram and TikTok with the real package names and view names, for the emulator test.
// Never released, and never to be installed on a real phone.
android {
    namespace = "com.fake.social"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0-fake"
    }

    flavorDimensions += "app"
    productFlavors {
        create("instagram") {
            dimension = "app"
            applicationId = "com.instagram.android"
        }
        create("tiktok") {
            dimension = "app"
            applicationId = "com.zhiliaoapp.musically"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}
