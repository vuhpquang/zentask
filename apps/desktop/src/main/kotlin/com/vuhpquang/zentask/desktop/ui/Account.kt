package com.vuhpquang.zentask.desktop.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.vuhpquang.zentask.account.DeviceKind
import com.vuhpquang.zentask.account.DeviceText
import com.vuhpquang.zentask.account.QrLink
import com.vuhpquang.zentask.account.QrModules
import com.vuhpquang.zentask.account.QrStep
import com.vuhpquang.zentask.sync.AccountInfo
import com.vuhpquang.zentask.sync.DeviceInfo
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The sign-in card, as in the Mac's Account & sync: a code for the phone beside the password. */
@Composable
fun SignInCard(step: QrStep, error: String?, busy: Boolean, now: Long? = null, onNewCode: () -> Unit, onPassword: (String) -> Unit) {
    CardBox(Modifier.width(Zen.SignIn.card)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(Zen.Space.l), verticalAlignment = Alignment.CenterVertically) {
            if (step != QrStep.Off) PhoneHalf(step, now, onNewCode, if (step == QrStep.Done) Modifier.weight(1f) else Modifier.width(Zen.SignIn.half))
            if (step != QrStep.Off && step != QrStep.Done) {
                Spacer(Modifier.width(Zen.Space.l))
                Box(Modifier.width(1.dp).fillMaxHeight().background(Zen.colors.line))
                Spacer(Modifier.width(Zen.Space.l))
            }
            if (step != QrStep.Done) PasswordForm(error, busy, onPassword, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PasswordForm(error: String?, busy: Boolean, onPassword: (String) -> Unit, modifier: Modifier) {
    var password by remember { mutableStateOf("") }
    val submit = { if (password.isNotBlank() && !busy) onPassword(password) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Zen.Space.s)) {
        OutlinedTextField(
            password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { submit() }), modifier = Modifier.fillMaxWidth(),
        )
        error?.let { Text(it, color = Zen.colors.high, fontSize = 12.sp) }
        Button(submit, Modifier.align(Alignment.End), enabled = password.isNotBlank() && !busy, colors = accentButton()) { Text(if (busy) "Signing in…" else "Sign in") }
    }
}

/** The code, then the number to pick on the phone, then how it ended: always one square under one title. */
@Composable
private fun PhoneHalf(step: QrStep, now: Long?, onNewCode: () -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Zen.Space.m)) {
        Text(
            when (step) {
                is QrStep.Pick -> "Pick this number on your phone"
                is QrStep.Expired -> "Code expired"
                QrStep.Refused -> "Refused on your phone"
                QrStep.Done -> "Signed in"
                else -> "Scan with your phone"
            },
            color = Zen.colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp, maxLines = 1,
        )
        val shape = RoundedCornerShape(Zen.Card.radius)
        val square = Modifier.size(Zen.SignIn.square).clip(shape)
        when (step) {
            is QrStep.Scan -> Box(square.background(Color.White).border(Zen.Card.border, Zen.colors.line, shape), contentAlignment = Alignment.Center) { QrCode(step.link) }
            is QrStep.Pick -> Box(square.background(Zen.colors.selected), contentAlignment = Alignment.Center) {
                Text("${step.number}", color = Zen.colors.accentInk, fontSize = Zen.SignIn.number, fontWeight = FontWeight.Bold)
            }
            is QrStep.Expired -> Box(square.border(Zen.Card.border, Zen.colors.line, shape), contentAlignment = Alignment.Center) {
                QrCode(step.link, Zen.colors.text, Modifier.alpha(Zen.SignIn.ENDED))
                NewCode(onNewCode)
            }
            QrStep.Refused -> Column(square.background(Zen.colors.badSoft), Arrangement.spacedBy(Zen.Space.l, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Close, null, Modifier.size(Zen.SignIn.mark), Zen.colors.badInk)
                NewCode(onNewCode)
            }
            QrStep.Done -> Box(square.background(Zen.colors.goodSoft), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Check, null, Modifier.size(Zen.SignIn.mark), Zen.colors.goodInk) }
            is QrStep.Problem -> Column(square.background(Zen.colors.chip).padding(Zen.Space.l), Arrangement.spacedBy(Zen.Space.m, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Text(step.message, color = Zen.colors.text, fontSize = 12.sp, textAlign = TextAlign.Center)
                OutlinedButton(onNewCode) { Text("Try again") }
            }
            QrStep.Asking, QrStep.Off -> Box(square.background(Zen.colors.chip), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(Zen.Space.xl), color = Zen.colors.accent, strokeWidth = 2.dp) }
        }
        if (step != QrStep.Done) Row(Modifier.height(Zen.SignIn.footer), Arrangement.spacedBy(Zen.Space.l), Alignment.CenterVertically) {
            if (step is QrStep.Scan) Text(QrLink.spaced(step.code), color = Zen.colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            (step as? QrStep.Scan)?.until?.let { Left(it, now) }
            (step as? QrStep.Pick)?.until?.let { Left(it, now) }
        }
    }
}

@Composable
private fun NewCode(onClick: () -> Unit) = Button(onClick, colors = accentButton()) {
    Icon(Icons.Outlined.Refresh, null, Modifier.size(Zen.Space.l))
    Spacer(Modifier.width(Zen.Space.s))
    Text("New code")
}

/** "1:48", counting down; [fixed] for a picture. */
@Composable
private fun Left(until: Long, fixed: Long?) {
    var now by remember(until) { mutableStateOf(fixed ?: System.currentTimeMillis()) }
    if (fixed == null) LaunchedEffect(until) { while (true) { delay(500); now = System.currentTimeMillis() } }
    Row(horizontalArrangement = Arrangement.spacedBy(Zen.Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Schedule, null, Modifier.size(14.dp), Zen.colors.secondary)
        Text(DeviceText.left(until, now), color = Zen.colors.secondary, fontSize = 13.sp)
    }
}

/** Squares of whole pixels, so the edges stay sharp. */
@Composable
private fun QrCode(link: String, ink: Color = Color.Black, modifier: Modifier = Modifier) {
    val code = remember(link) { QrModules.of(link) }
    val side = with(LocalDensity.current) { ((Zen.SignIn.square - Zen.SignIn.quiet * 2).roundToPx() / code.size).coerceAtLeast(1) }
    val total = with(LocalDensity.current) { (side * code.size).toDp() }
    Canvas(modifier.size(total).semantics { contentDescription = "QR code" }) {
        for (y in 0 until code.size) for (x in 0 until code.size) {
            if (code.dark(x, y)) drawRect(ink, Offset((x * side).toFloat(), (y * side).toFloat()), Size(side.toFloat(), side.toFloat()))
        }
    }
}

// ---- Devices ----

/** The signed-in devices with the switch, for Settings. */
@Composable
fun DevicesCards(info: AccountInfo?, problem: String?, onRetry: () -> Unit, onSignOut: (DeviceInfo, withLetIn: Boolean) -> Unit, onSignOutOthers: () -> Unit, onSwitch: (Boolean) -> Unit) {
    var leaving by remember { mutableStateOf<DeviceInfo?>(null) }
    var leavingOthers by remember { mutableStateOf(false) }
    CardCaption("Devices")
    CardBox {
        info?.devices?.forEach { DeviceRow(it) { leaving = it } }
        if (problem != null) SettingRow(problem) { OutlinedButton(onRetry) { Text("Try again") } } else if (info == null) EmptyLine("Loading…")
    }
    if (info != null) CardBox {
        SettingRow("Sign in with a phone") {
            Switch(info.phoneSignIn, onSwitch, colors = SwitchDefaults.colors(checkedTrackColor = Zen.colors.accent, checkedThumbColor = Zen.colors.onAccent))
        }
        if (info.devices.size > 1) SettingRow("Other devices") { OutlinedButton({ leavingOthers = true }) { Text("Sign out all…", color = Zen.colors.overdue) } }
    }

    leaving?.let { device ->
        val letIn = info?.devices.orEmpty().filter { it.id in device.letIn }
        Ask(
            "Sign out ${device.name}?", if (letIn.isEmpty()) null else "It let in ${DeviceText.names(letIn)}",
            yes = if (letIn.isEmpty()) "Sign out" else "Sign out all ${letIn.size + 1}", onYes = { onSignOut(device, letIn.isNotEmpty()) },
            other = if (letIn.isEmpty()) null else "Only ${device.name}", onOther = { onSignOut(device, false) }, onDismiss = { leaving = null },
        )
    }
    if (leavingOthers && info != null) Ask(
        "Sign out all other devices?", "${DeviceText.names(info.devices.filter { !it.current })} will have to sign in again",
        yes = "Sign out ${info.devices.size - 1}", onYes = onSignOutOthers, onDismiss = { leavingOthers = false },
    )
}

@Composable
private fun DeviceRow(device: DeviceInfo, onSignOut: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Zen.Card.rowPadding, vertical = 6.dp), Arrangement.spacedBy(Zen.Space.m), Alignment.CenterVertically) {
        Icon(device.icon(), null, Modifier.size(Zen.SignIn.deviceIcon), Zen.colors.secondary)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Zen.Space.s), verticalAlignment = Alignment.CenterVertically) {
                Text(device.name, Modifier.weight(1f, fill = false), color = Zen.colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (device.current) Text(
                    "This computer", Modifier.clip(RoundedCornerShape(6.dp)).background(Zen.colors.goodSoft).padding(horizontal = 6.dp, vertical = 1.dp),
                    color = Zen.colors.goodInk, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Text(device.detail(), color = Zen.colors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(onSignOut, Modifier.semantics { contentDescription = "Sign out ${device.name}" }) { Text("Sign out") }
    }
}

/** "Yesterday 21:30, let in by Pixel 9". */
private fun DeviceInfo.detail(): String {
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(lastSeenAt).atZone(ZoneId.systemDefault()))
    return "${DeviceText.day(lastSeenAt)} $time" + (approvedByName?.let { ", let in by $it" } ?: "")
}

private fun DeviceInfo.icon(): ImageVector = when (DeviceText.kind(this)) {
    DeviceKind.MAC -> Icons.Outlined.LaptopMac
    DeviceKind.COMPUTER -> Icons.Outlined.DesktopWindows
    DeviceKind.PHONE -> Icons.Outlined.PhoneAndroid
    DeviceKind.TABLET -> Icons.Outlined.TabletAndroid
    DeviceKind.WATCH -> Icons.Outlined.Watch
    DeviceKind.AI -> Icons.Outlined.AutoAwesome
    DeviceKind.OTHER -> Icons.Outlined.Devices
}

@Composable
private fun SettingRow(title: String, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Zen.Card.rowPadding, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Zen.colors.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** "MacBook signed in", over the window until it is answered. */
@Composable
fun ArrivalBar(device: DeviceInfo, onKnown: () -> Unit, onSignOut: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Zen.colors.selected).padding(horizontal = Zen.Space.l, vertical = Zen.Space.s), Arrangement.spacedBy(Zen.Space.m), Alignment.CenterVertically) {
        Icon(device.icon(), null, Modifier.size(Zen.SignIn.deviceIcon), Zen.colors.accentInk)
        Column(Modifier.weight(1f)) {
            Text("${device.name} signed in", color = Zen.colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(DeviceText.arrival(device), color = Zen.colors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onSignOut) { Text("Sign it out", color = Zen.colors.overdue) }
        OutlinedButton(onKnown) { Text("It was me") }
    }
}

@Composable
private fun Ask(title: String, text: String?, yes: String, onYes: () -> Unit, other: String? = null, onOther: () -> Unit = {}, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.width(400.dp).clip(RoundedCornerShape(Zen.Card.radius)).background(Zen.colors.card).padding(Zen.Space.l), verticalArrangement = Arrangement.spacedBy(Zen.Space.m)) {
            Text(title, color = Zen.colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            text?.let { Text(it, color = Zen.colors.secondary, fontSize = 13.sp) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Zen.Space.s), Alignment.CenterVertically) {
                TextButton(onDismiss) { Text("Cancel") }
                Spacer(Modifier.weight(1f))
                other?.let { OutlinedButton({ onDismiss(); onOther() }) { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                Button({ onDismiss(); onYes() }, colors = ButtonDefaults.buttonColors(containerColor = Zen.colors.overdue, contentColor = Zen.colors.onAccent)) { Text(yes) }
            }
        }
    }
}

/** The switch goes on again only where the password was typed. */
@Composable
fun PasswordDialog(problem: String?, onDismiss: () -> Unit, onPassword: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.width(400.dp).clip(RoundedCornerShape(Zen.Card.radius)).background(Zen.colors.card).padding(Zen.Space.l), verticalArrangement = Arrangement.spacedBy(Zen.Space.m)) {
            Text("Type the password once on this computer", color = Zen.colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardActions = KeyboardActions(onAny = { if (password.isNotBlank()) onPassword(password) }), modifier = Modifier.fillMaxWidth(),
            )
            problem?.let { Text(it, color = Zen.colors.high, fontSize = 12.sp) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                TextButton(onDismiss) { Text("Cancel") }
                Button({ onPassword(password) }, enabled = password.isNotBlank(), colors = accentButton()) { Text("Continue") }
            }
        }
    }
}

@Composable
internal fun accentButton() = ButtonDefaults.buttonColors(containerColor = Zen.colors.accent, contentColor = Zen.colors.onAccent)
