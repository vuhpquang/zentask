plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The watch app has its own version line (apps/wear/VERSION, tags wear-vX.Y.Z, scripts/release-wear.sh).
val appVersion = layout.projectDirectory.file("VERSION").asFile.readText().trim()

android {
    namespace = "com.vuhpquang.zentask.wear"
    compileSdk = 37

    defaultConfig {
        // Same id as the phone app (Wear apps are paired by package name); a separate install on the watch.
        applicationId = "com.vuhpquang.zentask"
        minSdk = 34 // Wear OS 5: SQLite with json_extract (the shared core uses it)
        targetSdk = 36
        // 1_000_000 + …: above every code the watch app had while it shared ZenTask's version (0.20.0 = 2000),
        // so a watch that installed one of those still takes 0.1.0 as an update.
        versionCode = appVersion.split(".").map { it.toInt() }.let { (a, b, c) -> 1_000_000 + a * 10_000 + b * 100 + c }
        versionName = appVersion
    }

    buildTypes {
        debug { applicationIdSuffix = ".dev" }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material.icons)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.navigation)
    implementation(libs.wear.input)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.wear.protolayout.material3)
    implementation(libs.wear.complications.source)
    implementation(libs.wear.phone.interactions)
    implementation(libs.concurrent.futures)
    implementation(libs.androidx.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    testImplementation(kotlin("test-junit"))
}
