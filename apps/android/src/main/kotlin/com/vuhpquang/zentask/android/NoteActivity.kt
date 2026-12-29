package com.vuhpquang.zentask.android

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.vuhpquang.zentask.android.ui.AddLook
import com.vuhpquang.zentask.android.ui.AddStart
import com.vuhpquang.zentask.android.ui.AddTaskCard
import com.vuhpquang.zentask.android.ui.LocalRoom
import com.vuhpquang.zentask.android.ui.ZenTaskTheme
import com.vuhpquang.zentask.android.ui.windowRoom

/**
 * A page to write one task on, opened by the system as the notes app (the pen's button, the lock screen). It can be over the
 * lock screen, so anyone can open it, and any app can: it takes nothing from the intent, and while the screen is locked it
 * shows nothing that is already in ZenTask and has no way into the app.
 */
class NoteActivity : ComponentActivity() {
    private var shownAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        // Opened by its owner it shows list names, so it must not stay on top once the screen locks.
        if (!locked) { setShowWhenLocked(false); setTurnScreenOn(false) }
        val zen = (application as ZenTaskApplication).zen
        if (savedInstanceState == null) Telemetry.feature("pen_note")
        setContent {
            val mode by zen.themeMode.collectAsState()
            val lightId by zen.themeLight.collectAsState()
            val darkId by zen.themeDark.collectAsState()
            ZenTaskTheme(mode, lightId, darkId) {
                CompositionLocalProvider(LocalRoom provides windowRoom()) {
                    AddTaskCard(zen, AddStart(), close = { finish() }, look = AddLook.Page, private = locked, added = { task ->
                        // The title without a list's name in it would tell that the list exists.
                        Toast.makeText(this, if (locked) "Task added" else "Added “${task.title}”", Toast.LENGTH_SHORT).show()
                    }, open = { id ->
                        if (!locked) startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_TASK, id)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                    })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (shownAt == 0L) shownAt = SystemClock.elapsedRealtime()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = super.dispatchKeyEvent(event) || escCloses(event)

    /** Left, or the screen went off: the page goes, the draft stays. Waking the screen can stop and start it once, right at the beginning. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && shownAt > 0 && SystemClock.elapsedRealtime() - shownAt > SETTLE_MS) finish()
    }

    private companion object { const val SETTLE_MS = 1_500L }
}
