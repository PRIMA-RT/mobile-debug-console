import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "com.alpharays.mobiledebugconsole.sample.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "SampleShared"
            isStatic = true
            // One Kotlin framework per app: the library is exported through this one so Swift can call DebugConsole.
            export(project(":debugconsole"))
        }
    }

    sourceSets {
        commonMain.dependencies {
            // compileOnly on Android so sample-android can swap in debugconsole-noop for release.
            compileOnly(project(":debugconsole"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.ktor.client.core)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            compileOnly(libs.okhttp)
        }
        iosMain.dependencies {
            api(project(":debugconsole"))
            implementation(libs.ktor.client.darwin)
        }
    }
}
