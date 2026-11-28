import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    `maven-publish`
}

android {
    namespace = "com.alpharays.mobiledebugconsole.noop"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // The public model classes are compiled from the real library's sources to keep both APIs identical.
    sourceSets.getByName("main").kotlin.directories.add("../debugconsole/src/commonMain/kotlin/com/alpharays/mobiledebugconsole/api")
    publishing {
        singleVariant("release") { withSourcesJar() }
    }
}

kotlin {
    explicitApi()
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    compileOnly(libs.okhttp)
}

publishing {
    publications {
        register<MavenPublication>("release") {
            artifactId = "debugconsole-noop"
            afterEvaluate { from(components["release"]) }
        }
    }
    repositories {
        maven {
            name = "remote"
            url = uri(
                providers.environmentVariable("MAVEN_REPO_URL")
                    .orElse(providers.gradleProperty("mavenRepoUrl"))
                    .getOrElse("https://maven.invalid/")
            )
            credentials {
                username = providers.environmentVariable("MAVEN_REPO_USERNAME").orNull
                password = providers.environmentVariable("MAVEN_REPO_PASSWORD").orNull
            }
        }
    }
}
