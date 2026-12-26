rootProject.name = "zentask"

pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":shared")
include(":server")
// The Android app (P7) builds only where an Android SDK is installed (not in the server's Docker build).
if (System.getenv("ANDROID_HOME") != null || file("local.properties").exists()) {
    include(":android")
    project(":android").projectDir = file("apps/android")
    include(":wear")
    project(":wear").projectDir = file("apps/wear")
}

// Windows and Linux desktop app (Compose Desktop). Needs no Android SDK; not built by the server's Docker image.
include(":desktop")
project(":desktop").projectDir = file("apps/desktop")
