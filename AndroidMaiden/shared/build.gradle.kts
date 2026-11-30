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
        commonMain.dependencies {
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
        }
        jvmTest.dependencies {
            implementation(libs.ktor.client.mock)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test-jvm:${libs.versions.kotlinx.coroutines.get()}")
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
