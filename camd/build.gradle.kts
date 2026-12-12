plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

extra["apkSlug"] = "camd"
apply(from = rootProject.file("gradle/apk-release.gradle"))

android {
    namespace = "vad.dashing.camd"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "vad.dashing.camd"
        minSdk = 28
        targetSdk = 36
        versionCode = 39

        versionName = "0.9.21"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
            }
        }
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
    buildFeatures {
        compose = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
    sourceSets.named("main") {
        java.srcDir("../shared/localaccess/java")
        java.srcDir("../shared/daynight/java")
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

// camd_grab is copied into assets by CMake; each variant must wait on its own native build.
// Use matching/configureEach so we do not look up AGP merge*Assets before they exist (sync crash).
tasks.matching { it.name == "mergeDebugAssets" }.configureEach {
    dependsOn("externalNativeBuildDebug")
}
tasks.matching { it.name == "mergeReleaseAssets" }.configureEach {
    dependsOn("externalNativeBuildRelease")
}

dependencies {
    implementation(project(":rootclient"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
}
