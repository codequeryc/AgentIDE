plugins {
    alias(libs.plugins.android.application)
    // AGP 9 has built-in Kotlin, so only the Compose compiler plugin is applied here.
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.personal.freellm"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.personal.freellm"
        minSdk = 26
        // 28 on purpose: apps targeting 29+ may not exec binaries from their own data folder,
        // which the built-in Linux build environment (files/usr) needs. Personal-use app.
        targetSdk = 28
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Personal use only: release build is signed with the debug key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // targetSdk 28 trips the Play-Store-oriented expiry check; irrelevant for a sideloaded app.
        disable += "ExpiredTargetSdkVersion"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    debugImplementation(libs.androidx.ui.tooling)
}
