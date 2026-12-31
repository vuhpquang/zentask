package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vuhpquang.zentask.account.DeviceKind
import com.vuhpquang.zentask.account.DeviceText
import com.vuhpquang.zentask.account.QrLink
import com.vuhpquang.zentask.account.SwitchSet
import com.vuhpquang.zentask.android.CodeScanner
import com.vuhpquang.zentask.android.OwnerCheck
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.sync.AccountInfo
import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.SyncErrorKind
import com.vuhpquang.zentask.sync.SyncException
import com.vuhpquang.zentask.sync.SyncStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Settings → Account & sync (hub spec 2026-12-31 QR sign-in): the password, or this device's sync and every device that is signed in. */
@Composable
internal fun AccountPage(app: ZenApp) {
    val signedIn by app.signedIn.collectAsState()
    if (signedIn) Devices(app) else SignIn(app)
}

@Composable
private fun Devices(app: ZenApp) {
    val account = app.core.account
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<AccountInfo?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var needsPassword by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var scanProblem by remember { mutableStateOf<String?>(null) }

    fun attempt(what: suspend () -> Unit) = scope.launch {
        try {
            what()
            problem = null
        } catch (e: SyncException) {
            problem = if (e.kind == SyncErrorKind.NETWORK) "No connection to the server" else "The server didn't answer"
        }
    }
    fun change(what: suspend () -> Unit = {}) = attempt {
        what()
        // On screen now: these need no notification any more.
        info = account.load().also { now -> account.acknowledge(now.devices.map { it.id }) }
    }
    fun switch(on: Boolean) = change {
        when (account.setPhoneSignIn(on)) {
            SwitchSet.DONE -> needsPassword = false
            SwitchSet.PASSWORD_NEEDED -> needsPassword = true
            SwitchSet.FAILED -> {} // Loading the devices again says why: offline or not.
        }
    }
    fun scan() {
        scanProblem = null
        if (!CodeScanner.possible(context)) { typing = true; return }
        scope.launch {
            when (val r = CodeScanner.scan(context)) {
                is CodeScanner.Result.Text -> account.code(r.text)?.let { app.letIn.value = it } ?: run { scanProblem = "That isn't a ZenTask sign-in code" }
                CodeScanner.Result.Failed -> { scanProblem = "The scanner didn't open. Enter the code instead"; typing = true }
                CodeScanner.Result.Cancelled -> {}
            }
        }
    }

    // Again when this page is seen again: after letting a device in, and when the app comes back.
    val seen = LocalPageActive.current
    LifecycleResumeEffect(seen) {
        if (seen) change()
        onPauseOrDispose {}
    }

    SyncCard(app)
    Gap(6.dp)
    WideButton("Sign in a device", icon = Icons.Outlined.QrCodeScanner, onClick = ::scan)
    TextButton({ scanProblem = null; typing = true }, Modifier.fillMaxWidth()) { Text("Enter code") }
    scanProblem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    DeviceCards(
        info, problem, onRetry = { change() },
        onSignOut = { device, withLetIn ->
            when {
                !device.current -> change { account.signOut(device.id, withLetIn) }
                withLetIn -> attempt { app.signOutWithLetIn() }
                else -> app.signOut()
            }
        },
        onSignOutOthers = { change { account.signOutOthers() } },
        onSwitch = { switch(it) },
        owner = { OwnerRow(app) },
    )
    if (typing) CodeDialog(onDismiss = { typing = false }) { typing = false; app.letIn.value = it }
    if (needsPassword) PasswordDialog(onDismiss = { needsPassword = false }) { password -> account.confirmPassword(password).also { if (it == null) switch(true) } }
}

@Composable
private fun SyncCard(app: ZenApp) {
    val status by app.syncStatus.collectAsState()
    var now by remember(status) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(status) { while (true) { delay(JUST_NOW_MS / 2); now = System.currentTimeMillis() } }
    CardBox {
        CardRow {
            val s = status
            when (s) {
                is SyncStatus.Failed -> Icon(Icons.Outlined.CloudOff, null, tint = Zen.overdue)
                is SyncStatus.Synced -> Icon(Icons.Outlined.CloudDone, null, tint = Zen.good)
                else -> Icon(Icons.Outlined.CloudSync, null, tint = Zen.secondary)
            }
            Spacer(Modifier.width(14.dp))
            Text(if (s is SyncStatus.Synced && now - s.at < JUST_NOW_MS) "Synced just now" else syncText(s), Modifier.weight(1f).padding(vertical = 8.dp), fontWeight = FontWeight.Medium)
            TextButton({ app.syncNow() }, enabled = s !is SyncStatus.Syncing) { Text("Sync now") }
        }
    }
}

private const val JUST_NOW_MS = 60_000L

/** The devices and what may be switched; [owner] is this phone's own switch. */
@Composable
internal fun DeviceCards(
    info: AccountInfo?, problem: String?, onRetry: () -> Unit, onSignOut: (DeviceInfo, withLetIn: Boolean) -> Unit, onSignOutOthers: () -> Unit,
    onSwitch: (Boolean) -> Unit, now: Long = System.currentTimeMillis(), owner: @Composable () -> Unit,
) {
    var leaving by remember { mutableStateOf<DeviceInfo?>(null) }
    var leavingOthers by remember { mutableStateOf(false) }
    Caption("Devices")
    CardBox {
        info?.devices?.forEach { d -> DeviceRow(d, now) { leaving = d } }
        if (problem != null) CardRow {
            Text(problem, Modifier.weight(1f).padding(vertical = 8.dp), color = MaterialTheme.colorScheme.error)
            TextButton(onRetry) { Text("Try again") }
        } else if (info == null) CardRow { Text("Loading…", color = Zen.secondary) }
    }
    Gap(6.dp)
    CardBox {
        if (info != null) CardRow {
            Text("Sign in with a phone", Modifier.weight(1f))
            Switch(info.phoneSignIn, onSwitch)
        }
        owner()
    }
    if (info != null && info.devices.size > 1) TextButton({ leavingOthers = true }, Modifier.fillMaxWidth()) { Text("Sign out all other devices", color = Zen.overdue) }

    leaving?.let { device ->
        val letIn = info?.devices.orEmpty().filter { it.id in device.letIn }
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text("Sign out ${device.name}?") },
            text = if (letIn.isEmpty()) null else ({ Text("It let in ${DeviceText.names(letIn)}") }),
            dismissButton = { TextButton({ leaving = null }) { Text("Cancel") } },
            confirmButton = {
                if (letIn.isNotEmpty()) TextButton({ leaving = null; onSignOut(device, false) }) { Text("Only ${device.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                TextButton({ leaving = null; onSignOut(device, letIn.isNotEmpty()) }) { Text(if (letIn.isEmpty()) "Sign out" else "Sign out all ${letIn.size + 1}", color = Zen.overdue) }
            },
        )
    }
    if (leavingOthers && info != null) AlertDialog(
        onDismissRequest = { leavingOthers = false },
        title = { Text("Sign out all other devices?") },
        text = { Text("${DeviceText.names(info.devices.filter { !it.current })} will have to sign in again") },
        dismissButton = { TextButton({ leavingOthers = false }) { Text("Cancel") } },
        confirmButton = { TextButton({ leavingOthers = false; onSignOutOthers() }) { Text("Sign out ${info.devices.size - 1}", color = Zen.overdue) } },
    )
}

@Composable
private fun DeviceRow(device: DeviceInfo, now: Long, onSignOut: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(DeviceText.kind(device).icon(), null, Modifier.size(22.dp), Zen.secondary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(device.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (device.current) Text(
                    if (DeviceText.kind(device) == DeviceKind.TABLET) "This tablet" else "This phone",
                    Modifier.clip(RoundedCornerShape(8.dp)).background(Zen.goodSoft).padding(horizontal = 8.dp, vertical = 2.dp),
                    color = Zen.good, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
            }
            Text(
                "${DeviceText.day(device.lastSeenAt, now)} ${clock(device.lastSeenAt)}" + (device.approvedByName?.let { ", let in by $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = Zen.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onSignOut) { Icon(Icons.AutoMirrored.Outlined.Logout, "Sign out ${device.name}", Modifier.size(20.dp), Zen.secondary) }
    }
}

private fun clock(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))

internal fun DeviceKind.icon(): ImageVector = when (this) {
    DeviceKind.MAC -> Icons.Outlined.LaptopMac
    DeviceKind.COMPUTER -> Icons.Outlined.DesktopWindows
    DeviceKind.PHONE -> Icons.Outlined.PhoneAndroid
    DeviceKind.TABLET -> Icons.Outlined.TabletAndroid
    DeviceKind.WATCH -> Icons.Outlined.Watch
    DeviceKind.AI -> Icons.Outlined.AutoAwesome
    DeviceKind.OTHER -> Icons.Outlined.Devices
}

/** The phone's own check before a device gets in. Turning it off takes the check itself, or anybody holding the phone could. */
@Composable
private fun OwnerRow(app: ZenApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val on by app.askOwner.collectAsState()
    var possible by remember { mutableStateOf(OwnerCheck.possible(context)) }
    LifecycleResumeEffect(Unit) {
        possible = OwnerCheck.possible(context)
        onPauseOrDispose {}
    }
    OwnerSwitch(on, possible) { want -> scope.launch { if (want || OwnerCheck.ask(context, "Stop asking for your fingerprint")) app.setAskOwner(want) } }
}

@Composable
internal fun OwnerSwitch(on: Boolean, possible: Boolean, onChange: (Boolean) -> Unit) = CardRow {
    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
        Text("Ask for my fingerprint", color = if (possible) MaterialTheme.colorScheme.onSurface else Zen.secondary)
        if (!possible) Text("No screen lock", style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
    }
    Switch(on && possible, onChange, enabled = possible)
}

/** The eight letters under the code, where the camera can't be used. */
@Composable
private fun CodeDialog(onDismiss: () -> Unit, onCode: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    val ready = code.length == QrLink.LENGTH
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter the code") },
        text = {
            OutlinedTextField(
                code, { code = QrLink.tidy(it) }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = Spaced, textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (ready) onCode(code) }),
            )
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        confirmButton = { TextButton({ onCode(code) }, enabled = ready) { Text("Continue") } },
    )
}

/** "H4TN 9WKC" while it is typed. */
private object Spaced : VisualTransformation {
    private const val HALF = QrLink.LENGTH / 2
    override fun filter(text: AnnotatedString) = TransformedText(AnnotatedString(QrLink.spaced(text.text)), object : OffsetMapping {
        private val gap = if (text.length > HALF) 1 else 0
        override fun originalToTransformed(offset: Int) = if (offset > HALF) offset + gap else offset
        override fun transformedToOriginal(offset: Int) = if (offset > HALF) offset - gap else offset
    })
}

/** The switch goes on again only where the password was typed once. [submit] answers null when it was right. */
@Composable
private fun PasswordDialog(onDismiss: () -> Unit, submit: suspend (String) -> String?) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (LocalRoom.current.rail) "Type the password once on this tablet" else "Type the password once on this phone") },
    text = { PasswordForm("Continue", "Checking…", null, submit) },
    confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
)
