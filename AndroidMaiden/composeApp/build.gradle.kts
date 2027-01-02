import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeHotReload)
}

val releaseName = "0.3.5"
val previewBuild = '-' in releaseName

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    jvm()

    /*Room does not support Web yet*/
//    js {
//        browser()
//        binaries.executable()
//    }
//
//    @OptIn(ExperimentalWasmDsl::class)
//    wasmJs {
//        browser()
//        binaries.executable()
//    }

    sourceSets {
        androidMain.dependencies {
            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.appcompat)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.koin.android)
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.session)
            implementation(libs.androidx.media3.ui)
            implementation(libs.coil.video)
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(compose.material3) // Shared UI components
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(projects.shared)
            implementation(libs.kotlinx.datetime)
            implementation(libs.material.icons.extended)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.coil.compose)
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.multiplatform.markdown)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmTest.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test-jvm:${libs.versions.kotlinx.coroutines.get()}")
            implementation(libs.androidx.room.runtime)
            implementation(libs.androidx.sqlite.bundled)
        }
        named("jvmMain") {
            resources.srcDir("src/androidMain/res/values")
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
        }
    }
}

val iosStringsDirectory = layout.buildDirectory.dir("generated/iosStringResources")
val iosStringResources by tasks.registering(Sync::class) {
    // Compose reads these as XML text, so remove Android's quote escapes.
    val quoteEscapes = mapOf("\\\"" to "\"", "\\'" to "'")
    inputs.property("quoteEscapes", quoteEscapes)
    from("src/androidMain/res") {
        include("values*/strings.xml")
        filter { line: String ->
            quoteEscapes.entries.fold(line) { text, (escaped, plain) -> text.replace(escaped, plain) }
        }
    }
    into(iosStringsDirectory)
}

compose.resources {
    customDirectory("iosMain", iosStringResources.map { iosStringsDirectory.get() })
}

android {
    namespace = "com.example.androidmaiden"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.example.androidmaiden"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 11
        // The LiteRT-LM AAR contains JNI binaries for these two Android ABIs.
        ndk { abiFilters += setOf("arm64-v8a", "x86_64") }
        versionName = releaseName
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildFeatures { buildConfig = true }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["launcherLabel"] = "AndroidMaiden Debug"
        }
        getByName("release") {
            manifestPlaceholders["launcherLabel"] = "@string/app_name"
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    debugImplementation(compose.uiTooling)
}

// These resources travel with the application, including when it is launched through a symlink.
val usbResourceDirectory = layout.buildDirectory.dir("usbTransfer/resources")
val appleSilicon = System.getProperty("os.name").startsWith("Mac") &&
    System.getProperty("os.arch") in setOf("aarch64", "arm64")
val prepareUsbTransfer by tasks.registering(Exec::class) {
    enabled = appleSilicon
    val script = rootProject.file("scripts/build-usb-helper.sh")
    val destination = usbResourceDirectory.map { it.dir("macos-arm64") }
    inputs.file(script)
    inputs.dir("src/jvmMain/native/usb-transfer")
    inputs.property("libusbPrefix", providers.environmentVariable("LIBUSB_PREFIX").orElse(""))
    outputs.dir(destination.map { it.dir("usb-transfer") })
    commandLine("/bin/bash", script, destination.get().asFile)
}
val prepareGlbViewer by tasks.registering(Exec::class) {
    enabled = appleSilicon
    val script = rootProject.file("scripts/build-glb-viewer.sh")
    val destination = usbResourceDirectory.map { it.dir("macos-arm64") }
    inputs.file(script)
    inputs.dir("src/jvmMain/native/glb-viewer")
    outputs.dir(destination.map { it.dir("glb-viewer") })
    commandLine("/bin/bash", script, destination.get().asFile)
}
val macHost = System.getProperty("os.name").startsWith("Mac")
val macResourceFolder = if (appleSilicon) "macos-arm64" else "macos-x64"
val nowPlayingLibrary = usbResourceDirectory.map { it.file("$macResourceFolder/libMaidenNowPlaying.dylib") }
val prepareNowPlaying by tasks.registering(Exec::class) {
    enabled = macHost
    val source = file("src/jvmMain/native/NowPlaying.m")
    val headers = File(System.getProperty("java.home"), "include")
    val output = nowPlayingLibrary.get().asFile
    inputs.file(source)
    outputs.file(output)
    doFirst { output.parentFile.mkdirs() }
    commandLine("xcrun", "clang", "-dynamiclib", "-fobjc-arc", "-fblocks", "-O2",
        "-arch", if (appleSilicon) "arm64" else "x86_64",
        "-I$headers", "-I$headers/darwin", "-framework", "AppKit", "-framework", "MediaPlayer",
        source, "-o", output)
}
tasks.matching { macHost && it.name in listOf("prepareAppResources", "run", "jvmTest") }.configureEach {
    dependsOn(prepareNowPlaying)
}
tasks.withType<Test>().matching { macHost && it.name == "jvmTest" }.configureEach {
    systemProperty("maiden.nowPlaying", nowPlayingLibrary.get().asFile)
}
val prepareSpeechInput by tasks.registering(Exec::class) {
    enabled = macHost
    val script = rootProject.file("scripts/build-speech-input.sh")
    val destination = usbResourceDirectory.map { it.dir("$macResourceFolder/speech-input") }
    inputs.file(script)
    inputs.dir("src/jvmMain/native/speech-input")
    outputs.dir(destination)
    commandLine("/bin/bash", script, destination.get().asFile)
}
tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(prepareUsbTransfer, prepareGlbViewer, prepareSpeechInput)
}
tasks.matching { it.name == "run" }.configureEach {
    dependsOn(prepareGlbViewer, prepareSpeechInput)
}
tasks.withType<JavaExec>().matching { it.name == "run" && macHost }.configureEach {
    systemProperty("maiden.nowPlaying", nowPlayingLibrary.get().asFile)
    systemProperty("maiden.speech.helper",
        usbResourceDirectory.get().file("$macResourceFolder/speech-input/maiden-speech-input").asFile)
}
if (macHost) {
    val packagedSpeech = layout.buildDirectory.file(
        "compose/binaries/main/app/AndroidMaiden.app/Contents/app/resources/speech-input/maiden-speech-input"
    )
    tasks.matching { it.name == "createDistributable" }.configureEach {
        doLast {
            val helper = packagedSpeech.get().asFile
            check(helper.isFile && helper.setExecutable(true, false)) {
                "The packaged speech input helper is missing or could not be made executable."
            }
        }
    }
}
if (appleSilicon) {
    val packagedResources = layout.buildDirectory.dir(
        "compose/binaries/main/app/AndroidMaiden.app/Contents/app/resources"
    )
    tasks.matching { it.name == "createDistributable" }.configureEach {
        doLast {
            // jpackage copies app resources without the executable bit.
            val resources = packagedResources.get().asFile
            val helper = resources.resolve("usb-transfer/bin/maiden-mtp")
            check(helper.isFile && helper.setExecutable(true, false)) {
                "The packaged USB helper is missing or could not be made executable."
            }
            val viewer = resources.resolve("glb-viewer/AndroidMaiden 3D Viewer.app/Contents/MacOS/Maiden3DViewer")
            check(viewer.isFile && viewer.setExecutable(true, false)) {
                "The packaged GLB viewer is missing or could not be made executable."
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.example.androidmaiden.MainKt"

        if (previewBuild) jvmArgs("-Dandroidmaiden.preview=true")
        nativeDistributions {
            appResourcesRootDir.set(usbResourceDirectory)
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "AndroidMaiden"
            packageVersion = "1.3.5" // jpackage requires a positive major version on macOS
            // Retain the JDK modules used by desktop dependencies in the packaged runtime.
            modules("java.compiler", "java.instrument", "java.management", "java.net.http",
                "java.sql", "jdk.crypto.ec", "jdk.management", "jdk.unsupported")

//  To change the icon of the packaged executable (e.g., .exe on Windows or .dmg on macOS)

            // Global icon setting
//            iconFile.set(project.file("src/desktopMain/resources/icon.ico"))

            // Platform-specific overrides
//            windows {
//                iconFile.set(project.file("icons/windows.ico"))
//            }
            macOS {
                bundleID = if (previewBuild) "com.example.androidmaiden.preview" else "com.example.androidmaiden"
                infoPlist {
                    extraKeysRawXml = """
                        <key>AndroidMaidenRelease</key>
                        <string>$releaseName</string>
                        <key>NSMicrophoneUsageDescription</key>
                        <string>Dictate text or record audio for a chat draft.</string>
                        <key>NSSpeechRecognitionUsageDescription</key>
                        <string>Transcribe audio on this Mac.</string>
                    """.trimIndent()
                }
                iconFile.set(project.file("icons/AndroidMaiden.icns"))
                // Optional: set icon via JVM argument for macOS dock
//                freeCompilerArgs += listOf("-Xdock:icon=icons/macos.icns")
            }
//            linux {
//                iconFile.set(project.file("icons/linux.png"))
//            }

        }
    }
}
