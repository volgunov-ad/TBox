import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

extra["apkSlug"] = "rootsvc"
apply(from = rootProject.file("gradle/apk-release.gradle"))

android {
    namespace = "vad.dashing.rootsvc"
    compileSdk = 36

    defaultConfig {
        applicationId = "vad.dashing.rootsvc"
        minSdk = 28
        targetSdk = 36
        versionCode = 11
        versionName = "1.1.3"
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
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            java.srcDir("../shared/rootsvc/java")
        }
        getByName("test") {
            java.srcDir("daemon/policy")
        }
    }
}

abstract class BuildDaemonDexTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classesDir: DirectoryProperty

    @get:Input
    abstract val d8Executable: Property<String>

    @get:Input
    abstract val androidJarPath: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val execOps: ExecOperations

    @TaskAction
    fun run() {
        val dest = outputDir.get().asFile
        dest.mkdirs()
        dest.listFiles()?.forEach { it.delete() }
        val classesRoot = classesDir.get().asFile
        val classFiles = classesRoot.walkTopDown()
            .filter { it.isFile && it.extension == "class" }
            .sortedBy { it.absolutePath }
            .toList()
        require(classFiles.isNotEmpty()) { "No daemon classes compiled" }

        // Pack into one jar so d8 gets a short argv. Listing every .class path
        // exceeds Windows cmd.exe / CreateProcess ~8191-char limit after the
        // dclwm port (~76 classes; typical absolute paths push past 9k chars).
        val jarFile = dest.resolve("daemon-classes.jar")
        JarOutputStream(FileOutputStream(jarFile)).use { jos ->
            for (file in classFiles) {
                val entryName = file.relativeTo(classesRoot).invariantSeparatorsPath
                jos.putNextEntry(JarEntry(entryName))
                file.inputStream().use { it.copyTo(jos) }
                jos.closeEntry()
            }
        }

        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        val result = execOps.exec {
            commandLine(
                d8Executable.get(),
                "--min-api", "28",
                "--lib", androidJarPath.get(),
                "--output", dest.absolutePath,
                jarFile.absolutePath,
            )
            standardOutput = stdout
            errorOutput = stderr
            isIgnoreExitValue = true
        }
        jarFile.delete()
        if (result.exitValue != 0) {
            val outText = stdout.toString(Charsets.UTF_8).trim()
            val errText = stderr.toString(Charsets.UTF_8).trim()
            throw GradleException(
                buildString {
                    append("d8 failed (exit ").append(result.exitValue).append(')')
                    append(" for ").append(classFiles.size).append(" class files")
                    append(" via ").append(d8Executable.get())
                    if (errText.isNotEmpty()) {
                        append("\n--- d8 stderr ---\n").append(errText)
                    }
                    if (outText.isNotEmpty()) {
                        append("\n--- d8 stdout ---\n").append(outText)
                    }
                    if (errText.isEmpty() && outText.isEmpty()) {
                        append("\n(no d8 stdout/stderr; check Windows command-line length / launcher)")
                    }
                },
            )
        }
    }
}

val androidJar: File =
    File(android.sdkDirectory, "platforms/android-36/android.jar").also {
        require(it.isFile) { "Missing $it — install platforms;android-36" }
    }
val d8: File = run {
    val tools = File(android.sdkDirectory, "build-tools").listFiles()
        ?.filter { it.isDirectory && !it.name.contains("rc", ignoreCase = true) }
        ?.sortedBy { it.name }
        ?: emptyList()
    val dir = tools.lastOrNull()
        ?: error("No stable build-tools under ${android.sdkDirectory}/build-tools")
    val bat = dir.resolve("d8.bat")
    val bin = dir.resolve("d8")
    val windows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    when {
        // Prefer the native launcher: d8.bat on Windows, shell script elsewhere.
        // Do not pick d8.bat first on every OS — a copied tree can contain both.
        windows && bat.isFile -> bat
        bin.isFile -> bin
        bat.isFile -> bat
        else -> error("d8 not found in $dir")
    }
}

val daemonClasses = layout.buildDirectory.dir("daemon/classes")
val daemonDexOut = layout.buildDirectory.dir("daemon/dex")

val compileDaemonJava by tasks.registering(JavaCompile::class) {
    group = "build"
    description = "Compile rootsvc app_process daemon against android.jar"
    source = fileTree("daemon/src") {
        include("**/*.java")
    }
    source(fileTree("daemon/policy") {
        include("**/*.java")
    })
    // Shared client (WireCodec / Allowlist / Protocol) ships inside the same dex
    // so the boot script can PING with CLASSPATH=rootsvc.dex.
    source(fileTree("../shared/rootsvc/java") {
        include("**/*.java")
    })
    classpath = files(androidJar)
    destinationDirectory.set(daemonClasses)
    options.encoding = "UTF-8"
    sourceCompatibility = "1.8"
    targetCompatibility = "1.8"
}

val buildDaemonDex by tasks.registering(BuildDaemonDexTask::class) {
    group = "build"
    description = "d8 rootsvc.dex into assets"
    dependsOn(compileDaemonJava)
    classesDir.set(daemonClasses)
    d8Executable.set(d8.absolutePath)
    androidJarPath.set(androidJar.absolutePath)
    outputDir.set(daemonDexOut)
}

val copyDaemonDex by tasks.registering(Copy::class) {
    dependsOn(buildDaemonDex)
    from(daemonDexOut.map { it.file("classes.dex") })
    into(layout.projectDirectory.dir("src/main/assets"))
    rename { "rootsvc.dex" }
}

/** Force LF in shell assets so Windows checkouts / editors cannot ship CRLF into the APK. */
val normalizeShellAssets by tasks.registering {
    group = "build"
    description = "Rewrite rootsvc shell assets as LF-only"
    dependsOn(copyDaemonDex)
    val assetsDir = layout.projectDirectory.dir("src/main/assets")
    inputs.files(fileTree(assetsDir) { include("*.sh") })
    outputs.files(fileTree(assetsDir) { include("*.sh") })
    doLast {
        assetsDir.asFile.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".sh") }
            ?.forEach { file ->
                val text = file.readText(Charsets.UTF_8)
                    .replace("\r\n", "\n")
                    .replace("\r", "\n")
                file.writeText(text, Charsets.UTF_8)
            }
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(normalizeShellAssets)
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(normalizeShellAssets)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
}
