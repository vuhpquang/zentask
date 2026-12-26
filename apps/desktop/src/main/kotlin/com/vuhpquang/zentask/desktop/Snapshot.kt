package com.vuhpquang.zentask.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.vuhpquang.zentask.desktop.ui.DarkZen
import com.vuhpquang.zentask.desktop.ui.LightZen
import com.vuhpquang.zentask.desktop.ui.LocalZen
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/**
 * Development only (`ZENTASK_DESKTOP_SNAPSHOT=<dir>`): renders the screens offscreen, light and dark, to PNG files and
 * exits, like the Mac app's `ZENTASK_SNAPSHOT`. Nothing is drawn on the screen and no window is needed.
 */
internal object Snapshot {
    val dir: File? get() = System.getenv("ZENTASK_DESKTOP_SNAPSHOT")?.takeIf { it.isNotBlank() }?.let(::File)

    fun render(name: String, dark: Boolean, content: @Composable () -> Unit) {
        val out = File(dir!!, "$name-${if (dark) "dark" else "light"}.png").apply { parentFile.mkdirs() }
        val scene = ImageComposeScene(width = 1280, height = 800, density = Density(1f)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalZen provides if (dark) DarkZen else LightZen) {
                MaterialTheme { content() }
            }
        }
        try {
            val image = scene.render(System.nanoTime())
            out.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            println("snapshot: ${out.absolutePath}")
        } finally {
            scene.close()
        }
    }
}
