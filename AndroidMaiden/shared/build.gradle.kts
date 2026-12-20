import androidx.room.gradle.RoomArgumentProvider
import androidx.room.gradle.RoomOptions
import androidx.room.gradle.RoomSchemaCopyTask
import com.google.devtools.ksp.gradle.KspAATask
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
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
    
    iosArm64()
    iosSimulatorArm64()
    
    jvm()

    /*Room does not support Web yet*/
//    js {
//        browser()
//    }
//
//    @OptIn(ExperimentalWasmDsl::class)
//    wasmJs {
//        browser()
//    }
    
    sourceSets {
        androidMain { kotlin.srcDir("src/androidJvm/kotlin") }
        jvmMain { kotlin.srcDir("src/androidJvm/kotlin") }
        commonMain.dependencies {
            api("com.squareup.okio:okio:3.9.1")
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.androidx.room.runtime)
            implementation(libs.androidx.sqlite.bundled)
            api(libs.androidx.datastore.preferences)
            implementation(libs.koin.core)
        }
        androidMain.dependencies {
            implementation(libs.litertlm.android)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.generativeai)
            implementation(libs.koin.android)
            implementation(libs.androidx.work.runtime)
            implementation("androidx.documentfile:documentfile:1.0.1")
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.coroutinesSwing)
            implementation(libs.ktor.client.java)
            implementation(libs.litertlm.jvm)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${libs.versions.kotlinx.coroutines.get()}")
        }
        jvmTest.dependencies {
            implementation(libs.ktor.client.mock)
        }
    }
}

val roomSchemas = layout.projectDirectory.dir("schemas")
room {
    schemaDirectory(roomSchemas)
}

// This Room plugin version configures KSP1 tasks. Attach its schema handling to KSP2 as well.
val roomKspTasks = listOf(
    "kspDebugKotlinAndroid",
    "kspReleaseKotlinAndroid",
    "kspKotlinJvm",
    "kspKotlinIosArm64",
    "kspKotlinIosSimulatorArm64",
)
val copyKsp2RoomSchemas by tasks.registering(RoomSchemaCopyTask::class) {
    schemaDirectory.set(roomSchemas)
    roomKspTasks.forEach { apTaskSchemaOutputDirectories.add(layout.buildDirectory.dir("room/schemas/$it")) }
}
tasks.withType<KspAATask>().configureEach {
    if (name in roomKspTasks) {
        val schemaOutput = layout.buildDirectory.dir("room/schemas/$name")
        commandLineArgumentProviders.add(
            RoomArgumentProvider(true, providers.provider { roomSchemas }, schemaOutput, RoomOptions(null))
        )
        finalizedBy(copyKsp2RoomSchemas)
    }
}

dependencies {
    add("kspAndroid", libs.androidx.room.compiler)
    add("kspIosArm64", libs.androidx.room.compiler)
    add("kspIosSimulatorArm64", libs.androidx.room.compiler)
    add("kspJvm", libs.androidx.room.compiler)
}

android {
    namespace = "com.example.androidmaiden.shared"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
    }
}

// Opt-in development harness. Audio and reports remain on the developer's machine.
val voiceFile = providers.gradleProperty("voiceFile")
val voiceLocale = providers.gradleProperty("voiceLocale")
val voiceHelper = providers.gradleProperty("voiceHelper")
tasks.named<Test>("jvmTest") {
    voiceFile.orNull?.let {
        val input = rootProject.file(it)
        inputs.file(input)
        systemProperty("maiden.voice.file", input.absolutePath)
        systemProperty("maiden.voice.locale", voiceLocale.orElse("").get())
        voiceHelper.orNull?.let { helper -> systemProperty("maiden.speech.helper", rootProject.file(helper).absolutePath) }
        providers.gradleProperty("voiceModel").orNull?.let { path ->
            val model = rootProject.file(path)
            systemProperty("maiden.voice.model", model.absolutePath)
            systemProperty("maiden.voice.model.modified", model.lastModified())
            for (option in listOf("voiceStartSeconds", "voiceMaxSeconds", "voiceTranslationLocale")) {
                providers.gradleProperty(option).orNull?.let { value -> systemProperty("maiden.$option", value) }
            }
        }
    }
}
