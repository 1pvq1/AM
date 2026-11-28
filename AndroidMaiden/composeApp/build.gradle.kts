import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeHotReload)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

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
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.generativeai)
            implementation(libs.koin.android)
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.ui)
            implementation(libs.coil.video)
            implementation(libs.androidx.work.runtime)
            implementation("androidx.documentfile:documentfile:1.0.1")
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
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.coil.compose)
            implementation(libs.androidx.room.runtime) // Caching
            implementation(libs.androidx.datastore.preferences) // UI Settings
            implementation(libs.androidx.sqlite.bundled) // Required for shared driver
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
        }
        named("jvmMain") {
            resources.srcDir("src/androidMain/res/values")
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
            implementation(libs.ktor.client.java)
            implementation(libs.litertlm.jvm)

        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        jsMain.dependencies {
        }
        wasmJsMain.dependencies {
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
        versionCode = 1
        versionName = "0.1.0-alpha" // (Developer Preview)
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    room {
        schemaDirectory("$projectDir/schemas")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    debugImplementation(compose.uiTooling)
    // Add for each platform you support, u actually run the DB on
    add("kspAndroid", libs.androidx.room.compiler)
    add("kspIosArm64", libs.androidx.room.compiler)
    add("kspIosSimulatorArm64", libs.androidx.room.compiler)
    add("kspJvm", libs.androidx.room.compiler) // For Desktop
//    add("kspJs", libs.androidx.room.compiler)
//    add("kspWasmJs", libs.androidx.room.compiler)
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
    outputs.dir(destination)
    commandLine("/bin/bash", script, destination.get().asFile)
}
tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(prepareUsbTransfer)
}
if (appleSilicon) {
    val bundledHelper = layout.buildDirectory.file(
        "compose/binaries/main/app/AndroidMaiden.app/Contents/app/resources/usb-transfer/bin/maiden-mtp"
    )
    tasks.matching { it.name == "createDistributable" }.configureEach {
        doLast {
            // jpackage copies app resources without the executable bit.
            val helper = bundledHelper.get().asFile
            check(helper.isFile && helper.setExecutable(true, false)) {
                "The packaged USB helper is missing or could not be made executable."
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.example.androidmaiden.MainKt"

        nativeDistributions {
            appResourcesRootDir.set(usbResourceDirectory)
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "AndroidMaiden"
            packageVersion = "1.0.0"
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
                bundleID = "com.example.androidmaiden"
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
