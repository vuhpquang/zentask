import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Copies the drawn habit, reward and badge art (`art/habits`, one set of files for the Mac and Android) into the app's
 * assets, in the folder "habits". Never copied by hand.
 */
abstract class HabitArtTask @Inject constructor(private val files: FileSystemOperations) : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val art: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copyArt() {
        files.sync { from(art); into(output.dir("habits")) }
    }
}

val habitArt = tasks.register<HabitArtTask>("habitArt") {
    art.from(listOf("habit-icons", "reward-icons", "art").map { rootProject.layout.projectDirectory.file("art/habits/$it.json") })
}

val appVersion = rootProject.layout.projectDirectory.file("VERSION").asFile.readText().trim()

android {
    namespace = "com.vuhpquang.zentask.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.vuhpquang.zentask"
        minSdk = 34 // Android 14: SQLite with json_extract built in (the shared core uses it)
        targetSdk = 36
        // 0.8.0 -> 800, 1.2.3 -> 10203
        versionCode = appVersion.split(".").map { it.toInt() }.let { (a, b, c) -> a * 10_000 + b * 100 + c }
        versionName = appVersion
    }

    buildTypes {
        debug { applicationIdSuffix = ".dev" }
        release {
            isMinifyEnabled = false
            // Signed with the debug key until a release key is set up (personal sideload).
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

androidComponents {
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(habitArt, HabitArtTask::output) }
}

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.play.services.location)
    implementation(libs.play.services.code.scanner)
    implementation(libs.osmdroid)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(kotlin("test-junit"))
}
