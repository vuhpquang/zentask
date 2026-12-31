package com.vuhpquang.zentask.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.vuhpquang.zentask.account.QrLink
import com.vuhpquang.zentask.account.QrModules
import com.vuhpquang.zentask.account.QrStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Typing a password on a watch is the slow way in, so this comes first. */
@Composable
internal fun PhoneButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = BigButtonHeight),
        icon = { Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(28.dp)) },
        label = { Text("Sign in with a phone", maxLines = 2) },
    )
}

/** The code fills the screen, then the number to pick on the phone, then how it ended. */
@Composable
internal fun PhoneSignInScreen(zen: WearZen, onLeave: () -> Unit) {
    val qr = remember { zen.phoneSignIn() }
    val step by qr.step.collectAsState()
    val leave by rememberUpdatedState(onLeave)
    val haptics = LocalHapticFeedback.current
    // Asked about only while the screen is on. Coming back to a code that ended meanwhile: a new one.
    LifecycleStartEffect(qr) {
        if ((qr.step.value as? QrStep.Scan)?.let { it.until < System.currentTimeMillis() } == true) qr.renew() else qr.show()
        onStopOrDispose { qr.hide() }
    }
    DisposableEffect(qr) { onDispose { qr.close() } }
    if (step is QrStep.Scan || step is QrStep.Pick) KeepScreenOn()
    LaunchedEffect(step) {
        when (step) {
            is QrStep.Pick -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            QrStep.Done -> { haptics.performHapticFeedback(HapticFeedbackType.Confirm); delay(WearZen.TICK_MS); leave() }
            else -> {}
        }
    }
    PhoneSignIn(step, onNewCode = qr::renew, onPassword = onLeave)
}

@Composable
internal fun PhoneSignIn(step: QrStep, onNewCode: () -> Unit, onPassword: () -> Unit) {
    // No clock over the code.
    if (step is QrStep.Scan) { ScreenScaffold(timeText = {}) { Code(step) }; return }
    ScreenScaffold {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 10.dp),
        ) {
            when (step) {
                is QrStep.Pick -> {
                    Title("Pick on your phone")
                    Text("${step.number}", color = Accent, fontSize = 72.sp, fontWeight = FontWeight.Bold)
                }
                is QrStep.Expired -> { Mark(Icons.Rounded.Schedule, Muted); Title("Code expired"); Choice("New code", onNewCode) }
                QrStep.Refused -> { Mark(Icons.Rounded.Close, MaterialTheme.colorScheme.error); Title("Refused on your phone"); Choice("New code", onNewCode) }
                QrStep.Done -> { Mark(Icons.Rounded.Check, Accent); Title("Signed in") }
                is QrStep.Problem -> { Title(step.message); Choice("Try again", onNewCode) }
                QrStep.Off -> { Title("Signing in with a phone is off"); Choice("Password", onPassword) }
                else -> CircularProgressIndicator(Modifier.size(32.dp))
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)

@Composable
private fun Mark(icon: ImageVector, tint: Color) = Box(Modifier.size(44.dp).background(AddedTile, CircleShape), Alignment.Center) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
}

private val CHOICE_WIDTH = 124.dp

@Composable
private fun Choice(text: String, onClick: () -> Unit) = Button(
    onClick = onClick,
    // Low on a round screen: as wide as the curve leaves.
    modifier = Modifier.width(CHOICE_WIDTH).height(44.dp),
    contentPadding = PaddingValues(horizontal = 12.dp),
    label = { Text(text, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.fillMaxWidth()) },
)

/** How much of a round screen's width the code takes: its corners keep more than three squares of white. */
private const val CODE_WIDTH = 0.61f

/** Black on a white screen, in whole pixels: small enough already. The code under it can be typed on the phone. */
@Composable
private fun Code(step: QrStep.Scan) {
    val code = remember(step.link) { QrModules.of(step.link, small = true) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.White)) {
        val density = LocalDensity.current
        val side = with(density) { (minOf(maxWidth, maxHeight).toPx() * CODE_WIDTH / code.size).toInt().coerceAtLeast(1) }
        Canvas(Modifier.align(Alignment.Center).size(with(density) { (side * code.size).toDp() }).semantics { contentDescription = "QR code" }) {
            for (y in 0 until code.size) for (x in 0 until code.size) {
                if (code.dark(x, y)) drawRect(Color.Black, Offset((x * side).toFloat(), (y * side).toFloat()), Size(side.toFloat(), side.toFloat()))
            }
        }
        // The curve of the screen leaves no room for a larger font size.
        Text(
            QrLink.spaced(step.code), color = Color.Black, fontSize = with(density) { 11.dp.toSp() }, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
        )
    }
}

@Composable
internal fun SignIn(zen: WearZen) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp)).padding(12.dp),
        ) {
            if (password.isEmpty()) Text("Password", color = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                value = password, onValueChange = { password = it; error = null },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)) }
        Button(
            onClick = {
                busy = true
                scope.launch { try { error = zen.signIn(password) } finally { busy = false }; if (error == null) password = "" }
            },
            enabled = password.isNotBlank() && !busy,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            label = { Text(if (busy) "Signing in…" else "Sign in") },
        )
    }
}
