plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mynotes.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mynotes.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 18
        versionName = "1.8"
    }

    buildTypes {
        // The debug build installs beside the real app, so it can be tested without touching real notes.
        debug { applicationIdSuffix = ".test" }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Personal sideloaded app: the debug key keeps updates installable over each other.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.03.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.4")
}
