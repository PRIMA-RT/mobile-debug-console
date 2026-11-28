plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.kmp.library) apply false
}

// JitPack serves multi-module builds as com.github.<user>.<repo>:<artifact>:<tag>; matching group keeps Gradle metadata consistent.
val onJitPack = System.getenv("JITPACK") == "true"

allprojects {
    group = if (onJitPack) "com.github.PRIMA-RT.mobile-debug-console" else "com.alpharays"
    version = System.getenv("VERSION")?.takeIf { onJitPack } ?: "0.1.0-SNAPSHOT"
}
