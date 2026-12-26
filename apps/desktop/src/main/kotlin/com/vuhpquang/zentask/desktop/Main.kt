package com.vuhpquang.zentask.desktop

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.sync.SyncStatus
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import com.vuhpquang.zentask.desktop.ui.Area
import com.vuhpquang.zentask.desktop.ui.CardBox
import com.vuhpquang.zentask.desktop.ui.CardCaption
import com.vuhpquang.zentask.desktop.ui.Rail
import com.vuhpquang.zentask.desktop.ui.TodayArea
import com.vuhpquang.zentask.desktop.ui.TodayData
import com.vuhpquang.zentask.desktop.ui.TodayArea
import com.vuhpquang.zentask.desktop.ui.Zen
import com.vuhpquang.zentask.desktop.ui.ZenTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import java.io.File
import java.net.InetAddress
import java.util.prefs.Preferences

fun main() {
    if (Snapshot.dir != null && Preview.enabled) {
        val state = DesktopState.open()
        val data = todayData(state)
        Snapshot.render("today", dark = false) { ShellPreview(state.core, data) }
        Snapshot.render("today", dark = true) { ShellPreview(state.core, data) }
        state.core.stopSync()
        return
    }
    desktopApp()
}

@Composable
private fun ShellPreview(core: com.vuhpquang.zentask.ZenTaskCore, data: TodayData) {
    Row(Modifier.fillMaxSize().background(Zen.colors.window)) {
        Rail(selected = Area.Today, onSelect = {}, signedIn = true, syncWarning = false, syncing = false, onSync = {}, onSettings = {})
        Box(Modifier.weight(1f).fillMaxSize()) {
            TodayArea(core, data, onAdd = {}, modifier = Modifier.fillMaxSize())
        }
    }
}

private fun todayData(state: DesktopState): TodayData {
    val index = kotlinx.coroutines.runBlocking { state.core.loadIndex() }
    return TodayData(index, state.core.todayBoard(index), state.core.progress(index))
}

private fun desktopApp() = application {
    val state = remember { DesktopState.open() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { state.updater.start(scope) }
    Window(
        onCloseRequest = {
            state.core.stopSync()
            exitApplication()
        },
        title = "ZenTask",
        state = rememberWindowState(width = 1280.dp, height = 800.dp),
    ) {
        ZenTheme {
            App(state, onQuit = {
                state.core.stopSync()
                exitApplication()
            })
        }
    }
}

/** The app's one core, its device token and its updater. The token lives in the user's preferences, never the database. */
class DesktopState(
    val core: ZenTaskCore,
    private val prefs: Preferences,
    val updater: DesktopUpdater,
    previewSignedIn: Boolean = false,
) {
    var signedIn by mutableStateOf(previewSignedIn)
        private set

    init {
        if (!previewSignedIn) prefs.get(TOKEN_KEY, null)?.let { token ->
            core.token = token
            signedIn = true
            core.startSync()
        }
    }

    /** Returns null when signed in, else the message to show. */
    suspend fun signIn(password: String): String? = try {
        val token = core.login(password, deviceName())
        prefs.put(TOKEN_KEY, token)
        signedIn = true
        core.startSync()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.message?.contains("401") == true) "Wrong password" else "Couldn't reach the ZenTask server (${e.message ?: e::class.simpleName})"
    }

    fun signOut() {
        core.stopSync()
        core.token = null
        prefs.remove(TOKEN_KEY)
        signedIn = false
    }

    companion object {
        private const val TOKEN_KEY = "server.token"

        fun open(): DesktopState {
            val dir = System.getenv("ZENTASK_DESKTOP_DATA_DIR")?.takeIf { it.isNotBlank() }?.let(::File)
                ?: dataDir(System.getProperty("os.name"), System.getProperty("user.home"), System.getenv())
            dir.mkdirs()
            if (Preview.enabled) {
                val tmp = File(System.getProperty("java.io.tmpdir"), "zentask-preview").apply { mkdirs() }
                File(tmp, "preview.db").delete()
                val core = ZenTaskCore(dbPath = File(tmp, "preview.db").absolutePath)
                Preview.seed(core)
                return DesktopState(core, Preferences.userRoot().node("zentask-preview"), DesktopUpdater(null, DesktopBuild.VERSION, tmp, Preferences.userRoot().node("zentask-preview")), previewSignedIn = true)
            }
            val core = ZenTaskCore(dbPath = File(dir, "zentask.db").absolutePath)
            val prefs = Preferences.userRoot().node("com/vuhpquang/zentask")
            val updater = DesktopUpdater(desktopPlatform(System.getProperty("os.name")), DesktopBuild.VERSION, dir, prefs)
            return DesktopState(core, prefs, updater)
        }

        private fun deviceName(): String = try {
            "Desktop · " + InetAddress.getLocalHost().hostName
        } catch (_: Exception) {
            "Desktop"
        }
    }
}

@Composable
private fun App(state: DesktopState, onQuit: () -> Unit) {
    if (!state.signedIn) {
        LoginScreen(state)
        return
    }
    val core = state.core
    val scope = rememberCoroutineScope()
    var area by remember { mutableStateOf(Area.Today) }
    var data by remember { mutableStateOf<TodayData?>(null) }
    var adding by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val sync by core.syncStatus.collectAsState()

    // Reload after every local or synced change (the core emits on each write).
    LaunchedEffect(Unit) {
        core.recordChanges.onStart { emit(Unit) }.collect {
            val index = core.loadIndex()
            data = TodayData(index, core.todayBoard(index), core.progress(index))
        }
    }

    Row(Modifier.fillMaxSize().background(Zen.colors.window)) {
        Rail(
            selected = area,
            onSelect = { area = it },
            signedIn = state.signedIn,
            syncWarning = sync is SyncStatus.Failed,
            syncing = sync is SyncStatus.Syncing,
            onSync = { core.requestSync() },
            onSettings = { settings = true },
        )
        Box(Modifier.weight(1f).fillMaxSize()) {
            val d = data
            when {
                area != Area.Today -> ComingSoon(area.title)
                d == null -> Box(Modifier.fillMaxSize())
                else -> TodayArea(core, d, onAdd = { adding = true }, modifier = Modifier.fillMaxSize())
            }
        }
    }

    if (adding) {
        QuickAddDialog(
            onDismiss = { adding = false },
            onAdd = { text ->
                val index = data?.index
                if (index != null) core.quickAdd(text, TaskFilter.Smart(SmartList.TODAY), index.projects, emptySet())
                adding = false
            },
        )
    }
    if (settings) {
        SettingsDialog(state, sync, onDismiss = { settings = false }, onQuit = onQuit)
    }
}

@Composable
private fun LoginScreen(state: DesktopState) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().background(Zen.colors.window).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.width(360.dp).clipCard().background(Zen.colors.card).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("ZenTask", color = Zen.colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Sign in with your server password", color = Zen.colors.secondary, fontSize = 12.sp)
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; error = null },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, color = Zen.colors.high, fontSize = 12.sp) }
            Button(
                enabled = password.isNotBlank() && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        error = state.signIn(password)
                        busy = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Zen.colors.accent, contentColor = Zen.colors.onAccent),
            ) { Text(if (busy) "Signing in…" else "Sign in") }
        }
    }
}

@Composable
private fun ComingSoon(title: String) {
    Column(Modifier.fillMaxSize().background(Zen.colors.window).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Zen.colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Not in the Windows and Linux app yet. Use the Mac app for it.", color = Zen.colors.secondary, fontSize = 12.sp)
    }
}

@Composable
private fun QuickAddDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(520.dp).clipCard().background(Zen.colors.card).padding(Zen.Space.l),
            verticalArrangement = Arrangement.spacedBy(Zen.Space.m),
        ) {
            Text("New task", color = Zen.colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Task for today. Try “tomorrow 9am #tag !high”") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(Zen.Space.s))
                Button(
                    enabled = text.isNotBlank(),
                    onClick = { onAdd(text) },
                    colors = ButtonDefaults.buttonColors(containerColor = Zen.colors.accent, contentColor = Zen.colors.onAccent),
                ) { Text("Add") }
            }
        }
    }
}

@Composable
private fun SettingsDialog(state: DesktopState, sync: SyncStatus, onDismiss: () -> Unit, onQuit: () -> Unit) {
    val updater = state.updater
    val update by updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    var autoCheck by remember { mutableStateOf(updater.autoCheck) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(480.dp).clipCard().background(Zen.colors.window).padding(Zen.Space.l),
            verticalArrangement = Arrangement.spacedBy(Zen.Space.m),
        ) {
            Text("Settings", color = Zen.colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            CardCaption("Sync")
            CardBox {
                Row(Modifier.fillMaxWidth().padding(horizontal = Zen.Card.rowPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(syncText(sync), color = Zen.colors.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { state.core.requestSync() }) { Text("Sync now") }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = Zen.Card.rowPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Sign out of this device", color = Zen.colors.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { state.signOut(); onDismiss() }) { Text("Sign out") }
                }
            }
            CardCaption("Updates")
            CardBox {
                Column(Modifier.fillMaxWidth().padding(horizontal = Zen.Card.rowPadding, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(updateText(update), color = Zen.colors.text, fontSize = 13.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when (val s = update) {
                            is UpdateState.Available -> Button(
                                onClick = { scope.launch { updater.install() } },
                                colors = ButtonDefaults.buttonColors(containerColor = Zen.colors.accent, contentColor = Zen.colors.onAccent),
                            ) { Text("Install update") }
                            is UpdateState.Failed -> OutlinedButton(onClick = { scope.launch { updater.checkForUpdate() } }) { Text("Try again") }
                            UpdateState.Checking, is UpdateState.Downloading, is UpdateState.HandedToInstaller -> Unit
                            else -> OutlinedButton(onClick = { scope.launch { updater.checkForUpdate() } }) { Text("Check for updates") }
                        }
                        Spacer(Modifier.weight(1f))
                        Checkbox(
                            checked = autoCheck,
                            onCheckedChange = { autoCheck = it; updater.autoCheck = it },
                            colors = CheckboxDefaults.colors(checkedColor = Zen.colors.accent),
                        )
                        Text("Check automatically", color = Zen.colors.secondary, fontSize = 12.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("ZenTask ${DesktopBuild.VERSION}", color = Zen.colors.secondary, fontSize = 11.sp)
                TextButton(onClick = onDismiss) { Text("Done") }
            }
        }
    }
    // The installer is running: ZenTask closes so it can replace the files.
    LaunchedEffect(update) {
        if (update is UpdateState.HandedToInstaller) {
            kotlinx.coroutines.delay(1500)
            onQuit()
        }
    }
}

private fun syncText(s: SyncStatus): String = when (s) {
    SyncStatus.Idle -> "Not synced yet"
    SyncStatus.Syncing -> "Syncing…"
    is SyncStatus.Synced -> "Synced"
    is SyncStatus.Failed -> "Sync failed: ${s.message}"
}

private fun updateText(s: UpdateState): String = when (s) {
    UpdateState.Idle, UpdateState.UpToDate -> "ZenTask is up to date."
    UpdateState.Checking -> "Checking for updates…"
    is UpdateState.Available -> "Version ${s.update.version} is ready to install."
    is UpdateState.Downloading -> "Downloading ${s.version}…"
    is UpdateState.HandedToInstaller -> "The installer is open. ZenTask will close."
    is UpdateState.Installed -> "${s.version} installed. Restart ZenTask to use it."
    is UpdateState.Failed -> s.message
}

private fun Modifier.clipCard(): Modifier = this.clip(RoundedCornerShape(Zen.Card.radius))
