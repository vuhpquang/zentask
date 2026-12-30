package com.vuhpquang.zentask.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.vuhpquang.zentask.android.ui.AddStart
import com.vuhpquang.zentask.android.ui.AddTaskCard
import com.vuhpquang.zentask.android.ui.ZenTaskTheme
import java.time.LocalDate

/**
 * The floating quick-add card over the home screen (launcher shortcut "Add task", "+ List" home icons, the widgets'
 * "+"). Translucent, out of Recents and in its own task, so adding a task never brings the full app forward.
 */
class QuickAddActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val zen = (application as ZenTaskApplication).zen
        if (savedInstanceState == null) Telemetry.feature("quick_add_card")
        val projectId = intent.getStringExtra(EXTRA_PROJECT)
        val today = intent.getStringExtra(EXTRA_TODAY) != null || intent.getBooleanExtra(EXTRA_TODAY, false)
        // An hour tapped on a widget; only together with the day.
        val minute = intent.getStringExtra(EXTRA_MINUTE)?.toIntOrNull()?.takeIf { today && it in 0 until 24 * 60 }
        setContent {
            val mode by zen.themeMode.collectAsState()
            val lightId by zen.themeLight.collectAsState()
            val darkId by zen.themeDark.collectAsState()
            ZenTaskTheme(mode, lightId, darkId) {
                AddTaskCard(zen, AddStart(listId = projectId, day = if (today) LocalDate.now() else null, minute = minute), close = { finish() }, added = { task ->
                    Toast.makeText(this, "Added “${task.title}”", Toast.LENGTH_SHORT).show()
                }, open = { id ->
                    startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_TASK, id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                })
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = super.dispatchKeyEvent(event) || escCloses(event)

    /** Leaving (Home, another app) closes the card; the draft is already saved. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, android.R.anim.fade_out)
    }

    companion object {
        const val EXTRA_PROJECT = "projectId"
        const val EXTRA_TODAY = "today"
        /** Minutes after midnight, as text (a widget's parameters are all of one kind). */
        const val EXTRA_MINUTE = "minute"

        fun intent(c: Context, projectId: String? = null, today: Boolean = false): Intent =
            Intent(c, QuickAddActivity::class.java).setAction(Intent.ACTION_VIEW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .apply { projectId?.let { putExtra(EXTRA_PROJECT, it) }; if (today) putExtra(EXTRA_TODAY, true) }
    }
}
