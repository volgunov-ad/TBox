plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

extra["apkSlug"] = "camda10"
apply(from = rootProject.file("gradle/apk-release.gradle"))

android {
    namespace = "vad.dashing.camda10"
    compileSdk = 36

    defaultConfig {
        applicationId = "vad.dashing.camda10"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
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
        jvmTarget = JavaVersion.VERSION_17.toString()
    }
}
