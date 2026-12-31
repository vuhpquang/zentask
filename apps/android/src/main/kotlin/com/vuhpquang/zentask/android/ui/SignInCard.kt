package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.vuhpquang.zentask.account.DeviceText
import com.vuhpquang.zentask.account.QrLink
import com.vuhpquang.zentask.account.QrModules
import com.vuhpquang.zentask.account.QrStep
import com.vuhpquang.zentask.android.ZenApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Signing this device in: the password, and in a wide window a code for the phone beside it, as on the Mac. */
@Composable
internal fun SignIn(app: ZenApp) {
    if (!LocalRoom.current.rail) { PasswordForm(app); return }
    val qr = remember { app.phoneSignIn() }
    val step by qr.step.collectAsState()
    val seen = LocalPageActive.current
    // Asked about only while somebody can see it. Coming back to a code that ended meanwhile is like opening the page: a new one.
    LifecycleStartEffect(qr, seen) {
        if (seen) { if ((qr.step.value as? QrStep.Scan)?.let { it.until < System.currentTimeMillis() } == true) qr.renew() else qr.show() }
        onStopOrDispose { qr.hide() }
    }
    DisposableEffect(qr) { onDispose { qr.close() } }
    SignInCard(step, onNewCode = qr::renew) { PasswordForm(app) }
}

/** The password field of this page, or of the page about a device that wants in while nobody is signed in here. */
@Composable
internal fun PasswordForm(app: ZenApp) {
    val ended by app.ended.collectAsState()
    PasswordForm("Sign in", "Signing in…", ended, app::signIn)
}

/** [submit] answers null when the password was right, else what to say. */
@Composable
internal fun PasswordForm(action: String, busyAction: String, notice: String?, submit: suspend (String) -> String?) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun go() {
        if (password.isEmpty() || busy) return
        busy = true
        scope.launch {
            try { error = submit(password) } finally { busy = false }
            if (error == null) password = ""
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        (error ?: notice)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        OutlinedTextField(
            password, { password = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
        )
        WideButton(if (busy) busyAction else action, enabled = password.isNotEmpty() && !busy, onClick = ::go)
    }
}

/** The one thing to do on a page, over its whole width. */
@Composable
internal fun WideButton(text: String, enabled: Boolean = true, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) {
        icon?.let { Icon(it, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

private val SQUARE = 224.dp
private val HALF = 252.dp
/** White around the code, so a scanner finds its edge. */
private val QUIET = 16.dp
private const val FADED = 0.25f

/** [now] fixes the clock, for a picture. */
@Composable
internal fun SignInCard(step: QrStep, now: Long? = null, onNewCode: () -> Unit, password: @Composable () -> Unit) {
    CardBox {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 24.dp, vertical = 20.dp), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
            if (step != QrStep.Off) PhoneHalf(step, now, onNewCode, if (step == QrStep.Done) Modifier.weight(1f) else Modifier.width(HALF))
            if (step != QrStep.Off && step != QrStep.Done) Box(Modifier.width(1.dp).fillMaxHeight().background(Zen.border))
            if (step != QrStep.Done) Box(Modifier.weight(1f)) { password() }
        }
    }
}

/** The code, then the number to pick on the phone, then how it ended: always one square under one title. */
@Composable
private fun PhoneHalf(step: QrStep, now: Long?, onNewCode: () -> Unit, modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Text(
            when (step) {
                is QrStep.Pick -> "Pick this number on your phone"
                is QrStep.Expired -> "Code expired"
                QrStep.Refused -> "Refused on your phone"
                QrStep.Done -> "Signed in"
                else -> "Scan with your phone"
            },
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
        val shape = RoundedCornerShape(16.dp)
        val square = Modifier.size(SQUARE).clip(shape)
        when (step) {
            is QrStep.Scan -> Box(square.background(Color.White).border(1.dp, Zen.border, shape), Alignment.Center) { QrCode(step.link) }
            is QrStep.Pick -> Box(square.background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                Text("${step.number}", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 88.sp, fontWeight = FontWeight.Bold)
            }
            is QrStep.Expired -> Box(square.border(1.dp, Zen.border, shape), Alignment.Center) {
                QrCode(step.link, MaterialTheme.colorScheme.onSurface, Modifier.alpha(FADED))
                NewCode(onNewCode)
            }
            QrStep.Refused -> Column(square.background(Zen.missedDay), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Close, null, Modifier.size(56.dp), Zen.missedDayInk)
                NewCode(onNewCode)
            }
            QrStep.Done -> Box(square.background(Zen.goodSoft), Alignment.Center) { Icon(Icons.Filled.Check, null, Modifier.size(72.dp), Zen.good) }
            is QrStep.Problem -> Column(square.background(Zen.chip).padding(16.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Text(step.message, textAlign = TextAlign.Center)
                Button(onNewCode) { Text("Try again") }
            }
            QrStep.Asking, QrStep.Off -> Box(square.background(Zen.chip), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp) }
        }
        if (step != QrStep.Done) Row(Modifier.height(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            if (step is QrStep.Scan) Text(QrLink.spaced(step.code), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            (step as? QrStep.Scan)?.until?.let { Left(it, now) }
            (step as? QrStep.Pick)?.until?.let { Left(it, now) }
        }
    }
}

@Composable
private fun NewCode(onClick: () -> Unit) = Button(onClick) {
    Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text("New code")
}

/** "1:48", counting down; [fixed] for a picture. */
@Composable
private fun Left(until: Long, fixed: Long?) {
    var now by remember(until) { mutableStateOf(fixed ?: System.currentTimeMillis()) }
    if (fixed == null) LaunchedEffect(until) { while (true) { delay(500); now = System.currentTimeMillis() } }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), Zen.secondary)
        Text(DeviceText.left(until, now), color = Zen.secondary, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Squares of whole pixels, so the edges stay sharp. */
@Composable
private fun QrCode(link: String, ink: Color = Color.Black, modifier: Modifier = Modifier) {
    val code = remember(link) { QrModules.of(link) }
    val side = with(LocalDensity.current) { ((SQUARE - QUIET * 2).roundToPx() / code.size).coerceAtLeast(1) }
    val total = with(LocalDensity.current) { (side * code.size).toDp() }
    Canvas(modifier.size(total).semantics { contentDescription = "QR code" }) {
        for (y in 0 until code.size) for (x in 0 until code.size) {
            if (code.dark(x, y)) drawRect(ink, Offset((x * side).toFloat(), (y * side).toFloat()), Size(side.toFloat(), side.toFloat()))
        }
    }
}
