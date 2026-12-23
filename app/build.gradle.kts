import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.services.BuildService
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

extra["apkSlug"] = "tbox-monitor"
apply(from = rootProject.file("gradle/apk-release.gradle"))

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(FileInputStream(localPropertiesFile))
}
/** Built-in MapKit key; override with MAPKIT_API_KEY in local.properties or in-app setting. */
val mapkitApiKeyDefault = "ea04053c-558f-419e-8ccc-1a2bc3d3fcf0"
val mapkitApiKeyRaw = localProperties.getProperty("MAPKIT_API_KEY", "").ifBlank {
    mapkitApiKeyDefault
}
val mapkitApiKeyFromLocal =
    mapkitApiKeyRaw.replace("\\", "\\\\").replace("\"", "\\\"")
/**
 * Flip to `true` to ship Yandex MapKit (~26 MB native lib per ABI) and the
 * online basemap toggle. Off = Canvas-only road-match map; SDK code stays in
 * `src/mapkitEnabled/` for a later re-enable.
 */
val mapkitEnabled = false

android {
    namespace = "vad.dashing.tbox"
    compileSdk = 36

    defaultConfig {
        applicationId = "vad.dashing.tbox"
        minSdk = 28
        targetSdk = 36
        versionCode = 10093
        versionName = "1.2.57"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField(
            "String",
            "TBOX_PROXY_VERSION",
            "\"${libs.versions.tboxProxy.get()}\""
        )
        // Legacy OTA release share — road maps (/maps/) only. Monitor APK OTA uses STORE_*.
        buildConfigField(
            "String",
            "UPDATE_RELEASE_PUBLIC_KEY",
            "\"https://disk.yandex.ru/d/v-6n17wSRbVQsw\""
        )
        // Same AppStore shares as :store (docs/APP_STORE_PLAN_RU.md §0).
        buildConfigField(
            "String",
            "STORE_PUBLIC_KEY",
            "\"https://disk.yandex.ru/d/KDaHLxbFtPAjYA\""
        )
        buildConfigField(
            "String",
            "STORE_MAILRU_WEBLINK",
            "\"o49B/3BR5ZvGXA\""
        )
        buildConfigField(
            "String",
            "STORE_MAILRU_PUBLIC_URL",
            "\"https://cloud.mail.ru/public/o49B/3BR5ZvGXA\""
        )
        buildConfigField(
            "String",
            "UPDATE_SIGNING_CERT_SHA256",
            "\"\""
        )
        buildConfigField(
            "String",
            "MAPKIT_API_KEY",
            "\"$mapkitApiKeyFromLocal\"",
        )
        multiDexKeepProguard = file("multidex-keep.pro")
        buildConfigField(
            "boolean",
            "MAPKIT_ENABLED",
            mapkitEnabled.toString(),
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
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            isMinifyEnabled = true
            isShrinkResources = true
        }
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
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
    lint {
        // ComponentActivity / Compose Activity Result API; this app does not use Fragment.
        // The detector still requires androidx.fragment >= 1.3.0 on the classpath.
        disable += "InvalidFragmentVersionForActivityResult"
    }
    sourceSets {
        getByName("main") {
            java.srcDir(
                if (mapkitEnabled) "src/mapkitEnabled/java" else "src/mapkitDisabled/java",
            )
        }
    }
}


// android.hardware.radio is a SystemApi and is absent from the public SDK.
// Compile the A9 radio helper against stubs; the HU framework supplies the real classes.
val radioStubSdkDir = localProperties.getProperty("sdk.dir")
    ?: System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")
    ?: ""
val radioStubAndroidJar = listOf("android-36", "android-35", "android-34", "android-28")
    .map { file("$radioStubSdkDir/platforms/$it/android.jar") }
    .firstOrNull { it.isFile }
    ?: file("$radioStubSdkDir/platforms/android-36/android.jar")
val compileRadioStubs = tasks.register<JavaCompile>("compileRadioStubs") {
    source = fileTree("radio-stubs")
    classpath = files(radioStubAndroidJar)
    destinationDirectory.set(layout.buildDirectory.dir("radio-stubs/classes"))
    sourceCompatibility = "17"
    targetCompatibility = "17"
}
val radioStubsJar = tasks.register<Jar>("radioStubsJar") {
    dependsOn(compileRadioStubs)
    from(compileRadioStubs.map { it.destinationDirectory })
    archiveFileName.set("radio-stubs.jar")
    destinationDirectory.set(layout.buildDirectory.dir("radio-stubs"))
}

dependencies {

    compileOnly(files(radioStubsJar.map { it.archiveFile }).builtBy(radioStubsJar))
    implementation(project(":monitor-api"))
    implementation(project(":monitor-shared"))
    implementation(project(":adbcore"))
    implementation(project(":rootclient"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.protolite.well.known.types)
    implementation(libs.androidx.datastore.core)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.material)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.common)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.savedstate)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.androidx.profileinstaller.profileinstaller)
    implementation(libs.okhttp)
    implementation(libs.zxing)
    implementation(libs.snakeyaml.engine)
    if (mapkitEnabled) {
        implementation(libs.yandex.mapkit.lite)
    }
    val tboxProxyLocalAar = providers.gradleProperty("tboxProxyLocalAar").orNull
    if (tboxProxyLocalAar != null) {
        implementation(files(tboxProxyLocalAar))
    } else {
        implementation(libs.tbox.proxy)
    }
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation(libs.androidx.ui.test.manifest)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

// One :app Kotlin compile needs about 3 GiB of the shared Kotlin daemon. Two variants in one
// invocation (ru + en release for OTA, debug + release) would run side by side and exceed the
// heap from gradle.properties, so they take turns.
abstract class AppKotlinCompileSlot : BuildService<BuildServiceParameters.None>

val appKotlinCompileSlot = gradle.sharedServices.registerIfAbsent(
    "appKotlinCompileSlot",
    AppKotlinCompileSlot::class,
) { maxParallelUsages.set(1) }

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    usesService(appKotlinCompileSlot)
}

// AGP 8.11 runs R8 and lintVital inside the Gradle daemon. Release builds of both
// flavors schedule them together and the daemon OOMs. Keep these tasks in one chain.
val memoryHeavyReleaseTasks = listOf(
    "minifyRuReleaseWithR8",
    "lintVitalAnalyzeRuRelease",
    "minifyEnReleaseWithR8",
    "lintVitalAnalyzeEnRelease",
)

tasks.configureEach {
    val index = memoryHeavyReleaseTasks.indexOf(name)
    if (index > 0) {
        mustRunAfter(memoryHeavyReleaseTasks[index - 1])
    }
}
