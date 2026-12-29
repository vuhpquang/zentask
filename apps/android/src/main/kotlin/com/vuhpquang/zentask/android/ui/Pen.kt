package com.vuhpquang.zentask.android.ui

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.text.handwriting.handwritingDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

private fun hasPen(context: Context): Boolean =
    context.getSystemService(InputManager::class.java).let { m -> m.inputDeviceIds.any { m.getInputDevice(it)?.supportsSource(InputDevice.SOURCE_STYLUS) == true } }

/** There is a pen, and the keyboard in use turns what it writes into text. Not every keyboard does, so nothing is promised without it. */
private fun canWrite(context: Context): Boolean = hasPen(context) && context.getSystemService(InputMethodManager::class.java).isStylusHandwritingAvailable

/** Whether a pen can write here right now; asked again on coming back (another keyboard may have been picked). */
@Composable
fun penWrites(): Boolean {
    val context = LocalContext.current
    var can by remember { mutableStateOf(canWrite(context)) }
    LifecycleResumeEffect(Unit) { can = canWrite(context); onPauseOrDispose { } }
    return can
}

/** ZenTask as the system's notes app: its page to write a task on ([com.vuhpquang.zentask.android.NoteActivity]) opens from the pen and over the lock screen. */
class NotesRole private constructor(val held: Boolean, /** The system's page of default apps: an app can't ask for this one itself. */ val change: () -> Unit) {
    companion object {
        private const val NAME = "android.app.role.NOTES"

        /** Null where there is no pen or the system has no such thing, so nothing is offered that can't work. */
        @Composable
        fun now(): NotesRole? {
            val context = LocalContext.current
            val roles = remember { context.getSystemService(RoleManager::class.java) }
            val offered = remember { hasPen(context) && roles.isRoleAvailable(NAME) }
            var held by remember { mutableStateOf(offered && roles.isRoleHeld(NAME)) }
            LifecycleResumeEffect(Unit) { held = offered && roles.isRoleHeld(NAME); onPauseOrDispose { } }
            if (!offered) return null
            return NotesRole(held) { runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) } }
        }
    }
}

/** Writing with the pen here goes to the add card that [open] shows (its field takes over the stroke). Without a pen that can write, nothing. */
@Composable
fun Modifier.penWritesTo(open: () -> Unit): Modifier = if (penWrites()) handwritingDetector(open) else this
