rootProject.name = "mobile-debug-console"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

include(":debugconsole")
include(":debugconsole-noop")
include(":sample-shared")
include(":sample-android")
