import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask

// ZenTask for Windows and Linux (Compose Multiplatform Desktop on the shared JVM core). Priority: after macOS and
// Android. `scripts/release-desktop.sh` releases it; `.github/workflows/desktop-build.yml` builds the installers and
// tries each of them on clean machines.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    id("org.jetbrains.compose") version "1.13.0"
}

// The desktop app's own version line (apps/desktop/VERSION, released as desktop-vX.Y.Z), generated into DesktopBuild.VERSION.
val desktopVersion = rootProject.file("apps/desktop/VERSION").readText().trim()
val generateDesktopBuild = tasks.register("generateDesktopBuild") {
    val outDir = layout.buildDirectory.dir("generated/desktopbuild/kotlin")
    inputs.property("version", desktopVersion)
    outputs.dir(outDir)
    doLast {
        val file = outDir.get().file("com/vuhpquang/zentask/desktop/DesktopBuild.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |package com.vuhpquang.zentask.desktop
            |
            |internal object DesktopBuild {
            |    const val VERSION: String = "$desktopVersion"
            |}
            |""".trimMargin()
        )
    }
}

kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir(generateDesktopBuild)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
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
            packageVersion = desktopVersion
            description = "ZenTask personal task manager"
            vendor = "Ha Phung Quang Vu"
            copyright = "© 2026–2027 Ha Phung Quang Vu"
            // The installed app runs on a Java cut down to these. Without java.sql 0.1.0 to 1.0.0 ended at once with "Failed to
            // launch JVM". `:desktop:suggestRuntimeModules` lists what the code names; on top of that, localedata = dates in the
            // system's language, accessibility = screen readers on Windows.
            modules("java.instrument", "java.management", "java.prefs", "java.sql", "jdk.accessibility", "jdk.localedata", "jdk.unsupported")
            windows {
                iconFile.set(file("packaging/zentask.ico"))
                menuGroup = "ZenTask"
                shortcut = true
                // Fixed for life: Windows uses it to recognise upgrades of this app.
                upgradeUuid = "6f1c2c5e-3d4a-4b7e-9a51-2b8d0e7f4c11"
            }
            linux {
                iconFile.set(file("src/main/resources/zentask.png"))
                shortcut = true
                menuGroup = "Office;ProjectManagement;"
                appCategory = "utils"
                debMaintainer = "vuhpquang@gmail.com"
            }
        }
    }
}

// What the plugin has no setting for. packaging/linux holds the menu entry and the licence file of the .deb (jpackage's own,
// filled in: the window's class, the real licence).
tasks.withType<AbstractJPackageTask>().configureEach {
    if (targetFormat != TargetFormat.AppImage) freeArgs.addAll("--about-url", "https://github.com/vuhpquang/zentask")
    if (targetFormat == TargetFormat.Deb) freeArgs.addAll("--resource-dir", file("packaging/linux").absolutePath)
}
