package com.vuhpquang.zentask.android.ui

import android.content.Context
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

/** There is a pen, and the keyboard in use turns what it writes into text. Not every keyboard does, so nothing is promised without it. */
private fun canWrite(context: Context): Boolean {
    val pen = context.getSystemService(InputManager::class.java).let { m -> m.inputDeviceIds.any { m.getInputDevice(it)?.supportsSource(InputDevice.SOURCE_STYLUS) == true } }
    return pen && context.getSystemService(InputMethodManager::class.java).isStylusHandwritingAvailable
}

/** Whether a pen can write here right now; asked again on coming back (another keyboard may have been picked). */
@Composable
fun penWrites(): Boolean {
    val context = LocalContext.current
    var can by remember { mutableStateOf(canWrite(context)) }
    LifecycleResumeEffect(Unit) { can = canWrite(context); onPauseOrDispose { } }
    return can
}

/** Writing with the pen here goes to the add card that [open] shows (its field takes over the stroke). Without a pen that can write, nothing. */
@Composable
fun Modifier.penWritesTo(open: () -> Unit): Modifier = if (penWrites()) handwritingDetector(open) else this
