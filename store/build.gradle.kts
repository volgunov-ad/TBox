plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

extra["apkSlug"] = "store"
apply(from = rootProject.file("gradle/apk-release.gradle"))

android {
    namespace = "vad.dashing.store"
    compileSdk = 36

    defaultConfig {
        applicationId = "vad.dashing.store"
        minSdk = 28
        targetSdk = 36
        // Keep in sync with store/Changelog.dm (bump both on every Disk publish).
        versionCode = 16
        versionName = "0.2.10"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Dedicated AppStore shares (release/ + dev/ apps trees). Same keys as Monitor OTA.
        buildConfigField(
            "String",
            "STORE_PUBLIC_KEY",
            "\"https://disk.yandex.ru/d/KDaHLxbFtPAjYA\"",
        )
        // Mail.ru Cloud mirror weblink (folder listing: /api/v2/folder?weblink=…).
        // Client download fallback — see docs/APP_STORE_PLAN_RU.md §9 этап 7.
        buildConfigField(
            "String",
            "STORE_MAILRU_WEBLINK",
            "\"o49B/3BR5ZvGXA\"",
        )
        buildConfigField(
            "String",
            "STORE_MAILRU_PUBLIC_URL",
            "\"https://cloud.mail.ru/public/o49B/3BR5ZvGXA\"",
        )
    }

    flavorDimensions += "language"
    productFlavors {
        create("ru") {
            dimension = "language"
            versionNameSuffix = "-ru"
        }
        create("en") {
            dimension = "language"
            versionNameSuffix = "-en"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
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
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    sourceSets.named("main") {
        java.srcDir("../shared/daynight/java")
        java.srcDir("../shared/mailru/java")
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":adbcore"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.okhttp)
    implementation(libs.zxing)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation("org.json:json:20240303")
    debugImplementation(libs.androidx.ui.tooling)
}
