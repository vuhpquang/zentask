import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// ZenTask for Windows and Linux (Compose Multiplatform Desktop on the shared JVM core). Priority: after macOS and
// Android. Not released: `.github/workflows/desktop-build.yml` builds the bundles on demand, nothing is published.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    id("org.jetbrains.compose") version "1.13.0"
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
}

compose.desktop {
    application {
        mainClass = "com.vuhpquang.zentask.desktop.MainKt"
        nativeDistributions {
            // jpackage: msi/exe on Windows, deb on Linux (AppImage is not made by jpackage).
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "ZenTask"
            packageVersion = rootProject.file("VERSION").readText().trim()
            description = "ZenTask personal task manager"
            vendor = "Ha Phung Quang Vu"
            windows {
                menuGroup = "ZenTask"
                shortcut = true
                // Fixed for life: Windows uses it to recognise upgrades of this app.
                upgradeUuid = "6f1c2c5e-3d4a-4b7e-9a51-2b8d0e7f4c11"
            }
        }
    }
}
