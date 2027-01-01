package com.vuhpquang.zentask.desktop

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.account.DeviceText
import com.vuhpquang.zentask.account.QrLink
import com.vuhpquang.zentask.account.QrSignIn
import com.vuhpquang.zentask.account.QrStep
import com.vuhpquang.zentask.account.SignedOut
import com.vuhpquang.zentask.account.SwitchSet
import com.vuhpquang.zentask.desktop.ui.AboutCard
import com.vuhpquang.zentask.desktop.ui.AboutDialog
import com.vuhpquang.zentask.desktop.ui.ArrivalBar
import com.vuhpquang.zentask.desktop.ui.DevicesCards
import com.vuhpquang.zentask.desktop.ui.PasswordDialog
import com.vuhpquang.zentask.desktop.ui.SignInCard
import com.vuhpquang.zentask.sync.AccountInfo
import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.DevicePlatform
import com.vuhpquang.zentask.sync.SyncErrorKind
import com.vuhpquang.zentask.sync.SyncException
import com.vuhpquang.zentask.sync.SyncStatus
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import com.vuhpquang.zentask.update.AvailableUpdate
import com.vuhpquang.zentask.update.AppUpdates.Platform
import com.vuhpquang.zentask.desktop.ui.Area
import com.vuhpquang.zentask.desktop.ui.CardBox
import com.vuhpquang.zentask.desktop.ui.CardCaption
import com.vuhpquang.zentask.desktop.ui.Rail
import com.vuhpquang.zentask.desktop.ui.TodayArea
import com.vuhpquang.zentask.desktop.ui.TodayData
import com.vuhpquang.zentask.desktop.ui.UpdateAction
import com.vuhpquang.zentask.desktop.ui.UpdateStatus
import com.vuhpquang.zentask.desktop.ui.WhatsNewCard
import com.vuhpquang.zentask.desktop.ui.WhatsNewDialog
import com.vuhpquang.zentask.desktop.ui.Zen
import com.vuhpquang.zentask.desktop.ui.ZenTheme
import com.vuhpquang.zentask.desktop.ui.appPicture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.io.File
import java.net.InetAddress
import java.util.prefs.Preferences
import kotlin.system.exitProcess

fun main() {
    if (Snapshot.dir != null && Preview.enabled) {
        val state = DesktopState.open()
        val data = todayData(state)
        Snapshot.render("today", dark = false) { ShellPreview(state.core, data) }
        Snapshot.render("today", dark = true) { ShellPreview(state.core, data) }
        accountShots()
        aboutShots()
        state.core.stopSync()
        return
    }
    desktopApp()
    endProcess()
}

/** Signing in with a phone and the devices, with made-up content. */
private fun accountShots() {
    val link = QrLink.of(ZenTaskCore.DEFAULT_SERVER, "H4TN9WKC")
    val steps = mapOf(
        "scan" to QrStep.Scan("H4TN9WKC", link, 108_000), "pick" to QrStep.Pick(47, 81_000), "expired" to QrStep.Expired(link), "refused" to QrStep.Refused,
        "done" to QrStep.Done, "off" to QrStep.Off, "problem" to QrStep.Problem("No connection to the server"),
    )
    val now = System.currentTimeMillis()
    fun device(id: String, name: String, platform: String?, minutes: Int, by: String? = null, scope: String = "full") =
        DeviceInfo(id, name, now, now - minutes * 60_000L, scope, platform, approvedBy = by, approvedByName = by, place = "Da Lat", current = id == "me")
    val info = AccountInfo(
        listOf(device("me", "Desktop · penguin", "linux", 0, "Pixel 9"), device("p", "Pixel 9", "phone", 1), device("m", "MacBook", "mac", 900, "Pixel 9"), device("a", "Claude", null, 4000, scope = "mcp")),
        phoneSignIn = true,
    )
    for (dark in listOf(false, true)) {
        for ((name, step) in steps) Snapshot.render("signin-$name", dark) { SignInPage { SignInCard(step, if (name == "off") "Wrong password" else null, false, now = 0, onNewCode = {}, onPassword = {}) } }
        Snapshot.render("devices", dark) {
            Column(Modifier.fillMaxSize().background(Zen.colors.window)) {
                ArrivalBar(info.devices[2], {}, {})
                Column(Modifier.width(480.dp).padding(Zen.Space.l), verticalArrangement = Arrangement.spacedBy(Zen.Space.m)) { DevicesCards(info, null, {}, { _, _ -> }, {}, {}) }
            }
        }
    }
}

/** About in the states it is mostly seen in, and the notes. */
private fun aboutShots() {
    val states = mapOf(
        "about" to UpdateState.UpToDate,
        "about-update" to UpdateState.Available(AvailableUpdate("1.9.0", "", "")),
        "about-failed" to UpdateState.Failed("Couldn't check for updates. Check the connection and try again."),
    )
    val notes = "## What's new\n- ZenTask has an About page, with a button that looks for a new version.\n\n## Fixes\n- ZenTask starts on Windows and Linux."
    for (dark in listOf(false, true)) {
        for ((name, update) in states) Snapshot.render(name, dark) { Centered { AboutCard(update, {}, {}, {}, Modifier.width(Zen.About.width)) } }
        Snapshot.render("whatsnew", dark) { Centered { WhatsNewCard(Result.success(notes), {}) } }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(Zen.colors.card), contentAlignment = Alignment.Center) {
    Box(Modifier.clipCard().background(Zen.colors.window)) { content() }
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

private fun desktopApp() = application(exitProcessOnExit = false) {
    val state = remember { DesktopState.open() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { state.updater.start(scope) }
    // The Mac's size, or what the screen has beside the taskbar: on a small laptop the window's lower edge was out of reach.
    val screen = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val window = rememberWindowState(
        width = minOf(1280, screen.width).dp, height = minOf(800, screen.height).dp, position = WindowPosition(Alignment.Center),
    )
    Window(
        onCloseRequest = {
            state.core.stopSync()
            exitApplication()
        },
        title = "ZenTask",
        icon = remember { appPicture("zentask.png") },
        state = window,
    ) {
        ZenTheme {
            Root(state, minimized = window.isMinimized, onQuit = {
                state.core.stopSync()
                exitApplication()
            })
        }
    }
}

/**
 * Ends ZenTask, on Linux only when AWT is done with its windows (its event thread ends about a second after the last one).
 * The window manager still changes a closed window's properties; AWT then gets an X error and tells Java about it while it holds the
 * display's lock. Ending at that moment froze it there, and libGLX's own clean-up waited for the lock for good: on Ubuntu 24.04
 * one ZenTask in six stayed behind without a window.
 */
private fun endProcess(): Nothing {
    if (desktopPlatform(System.getProperty("os.name")) == Platform.LINUX) {
        var events: Thread? = null
        EventQueue.invokeAndWait { events = Thread.currentThread() }
        events?.join(3_000)
    }
    exitProcess(0)
}

/** The app or the sign-in card, and over either of them what belongs to ZenTask itself: About, What's New, an update. */
@Composable
private fun Root(state: DesktopState, minimized: Boolean, onQuit: () -> Unit) {
    val scope = rememberCoroutineScope()
    val updater = state.updater
    val update by updater.state.collectAsState()
    var about by remember { mutableStateOf(Preview.opensAbout) }
    var notes by remember { mutableStateOf(state.showsWhatsNew) }

    App(state, minimized, onAbout = { about = true })
    if (about) AboutDialog(
        update,
        onCheck = { scope.launch { updater.checkForUpdate() } },
        onInstall = { scope.launch { updater.install() } },
        onWhatsNew = { notes = true },
        onDismiss = { about = false },
    )
    if (notes) WhatsNewDialog(load = updater::releaseNotes, onDismiss = { notes = false })
    // The installer is running: ZenTask closes so it can replace the files.
    LaunchedEffect(update) {
        if (update is UpdateState.HandedToInstaller) {
            delay(1500)
            onQuit()
        }
    }
}

/** The app's one core, its device token and its updater. The token lives in the user's preferences, never the database. */
class DesktopState(
    val core: ZenTaskCore,
    private val prefs: Preferences,
    val updater: DesktopUpdater,
    previewSignedIn: Boolean = false,
    /** The first start after an update. */
    val showsWhatsNew: Boolean = false,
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

    /** Why the sign-in card is back, when it wasn't the owner's doing. */
    var ended by mutableStateOf<String?>(null)
        private set

    /** Returns null when signed in, else the message to show. */
    suspend fun signIn(password: String): String? = try {
        keep(core.login(password, deviceName(), platform()))
        enter()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: SyncException) {
        when {
            e.kind == SyncErrorKind.UNAUTHORIZED -> "Wrong password"
            e.status == 429 -> "Too many wrong passwords. Try again in 15 minutes"
            e.kind == SyncErrorKind.NETWORK -> "Can't reach the ZenTask server. Check your connection and try again"
            else -> "The ZenTask server didn't answer (${e.message})"
        }
    }

    /** One per sign-in screen; the session is kept at once, [enter] opens the app after the tick. */
    fun phoneSignIn(): QrSignIn = core.qrSignIn(deviceName(), if (platform() == DevicePlatform.WINDOWS) "ZenTask for Windows" else "ZenTask for Linux", platform(), ::keep)

    private fun keep(token: String) {
        prefs.put(TOKEN_KEY, token)
        core.startSync()
    }

    fun enter() {
        ended = null
        signedIn = true
    }

    /** This computer alone: at once. The session also ends on the server, when it can be reached. */
    fun signOut() {
        core.signOut()
        prefs.remove(TOKEN_KEY)
        signedIn = false
    }

    /** Together with the devices it let in. When it throws, the server didn't do it and everything is still signed in. */
    suspend fun signOutWithLetIn() {
        ended = if (core.signOutWithLetIn() == SignedOut.ALREADY_OUT) DeviceText.ALREADY_OUT else null
        prefs.remove(TOKEN_KEY)
        signedIn = false
    }

    /** Signed out from another device: back to the sign-in card, with the tasks kept. */
    fun endedByServer() {
        core.stopSync()
        core.token = null
        prefs.remove(TOKEN_KEY)
        ended = "Signed out by the server. Sign in again"
        signedIn = false
    }

    companion object {
        private const val TOKEN_KEY = "server.token"

        fun open(): DesktopState {
            val dir = System.getenv("ZENTASK_DESKTOP_DATA_DIR")?.takeIf { it.isNotBlank() }?.let(::File)
                ?: dataDir(System.getProperty("os.name"), System.getProperty("user.home"), System.getenv())
            dir.mkdirs()
            if (Preview.enabled) return preview()
            val core = ZenTaskCore(dbPath = File(dir, "zentask.db").absolutePath)
            val prefs = Preferences.userRoot().node("com/vuhpquang/zentask")
            val updater = DesktopUpdater(desktopPlatform(System.getProperty("os.name")), ZenTaskApp.VERSION, dir, prefs)
            return DesktopState(core, prefs, updater, showsWhatsNew = WhatsNewTracker(prefs, ZenTaskApp.VERSION).firstStartOfNewVersion())
        }

        /** Made-up data and no sign-in ([Preview]). */
        private fun preview(): DesktopState {
            val db = Preview.database()
            val fresh = !db.exists()
            val core = ZenTaskCore(dbPath = db.absolutePath)
            if (fresh) Preview.seed(core)
            val prefs = Preferences.userRoot().node("zentask-preview")
            return DesktopState(core, prefs, DesktopUpdater(null, ZenTaskApp.VERSION, db.parentFile, prefs), previewSignedIn = true)
        }

        private fun platform(): String = if (System.getProperty("os.name").startsWith("Windows")) DevicePlatform.WINDOWS else DevicePlatform.LINUX

        private fun deviceName(): String = try {
            "Desktop · " + InetAddress.getLocalHost().hostName
        } catch (_: Exception) {
            "Desktop"
        }
    }
}

@Composable
private fun App(state: DesktopState, minimized: Boolean, onAbout: () -> Unit) {
    if (!state.signedIn) {
        LoginScreen(state, minimized, onAbout)
        return
    }
    val core = state.core
    val scope = rememberCoroutineScope()
    var area by remember { mutableStateOf(Area.Today) }
    var data by remember { mutableStateOf<TodayData?>(null) }
    var adding by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val sync by core.syncStatus.collectAsState()
    val arrivals by core.account.arrivals.collectAsState()
    LaunchedEffect(sync) { if ((sync as? SyncStatus.Failed)?.kind == SyncErrorKind.UNAUTHORIZED) state.endedByServer() }

    // Reload after every local or synced change (the core emits on each write).
    LaunchedEffect(Unit) {
        core.recordChanges.onStart { emit(Unit) }.collect {
            val index = core.loadIndex()
            data = TodayData(index, core.todayBoard(index), core.progress(index))
        }
    }

    Column(Modifier.fillMaxSize().background(Zen.colors.window)) {
        arrivals.firstOrNull()?.let { device ->
            val seen = { core.account.acknowledge(listOf(device.id)) }
            ArrivalBar(device, onKnown = seen, onSignOut = {
                scope.launch {
                    try {
                        core.account.signOut(device.id, withLetIn = true)
                        seen()
                    } catch (_: SyncException) {
                        settings = true // The devices there say what is wrong.
                    }
                }
            })
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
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
        SettingsDialog(state, sync, onDismiss = { settings = false }, onAbout = { settings = false; onAbout() })
    }
}

@Composable
private fun LoginScreen(state: DesktopState, minimized: Boolean, onAbout: () -> Unit) {
    var error by remember { mutableStateOf(state.ended) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val qr = remember { state.phoneSignIn() }
    val step by qr.step.collectAsState()
    DisposableEffect(qr) { onDispose { qr.close() } }
    LaunchedEffect(minimized) {
        // Coming back to a code that ended meanwhile is like opening the page: a new one.
        val ended = (qr.step.value as? QrStep.Scan)?.let { it.until < System.currentTimeMillis() } == true
        if (minimized) qr.hide() else if (ended) qr.renew() else qr.show()
    }
    LaunchedEffect(step) {
        if (step == QrStep.Done) {
            delay(Zen.SignIn.TICK_STAYS_MS)
            state.enter()
        }
    }
    SignInPage(onAbout) {
        SignInCard(step, error, busy, onNewCode = qr::renew, onPassword = { password ->
            busy = true
            error = null
            scope.launch {
                error = state.signIn(password)
                busy = false
            }
        })
    }
}

/** About is here too: signed out, it is the only way to a new version. */
@Composable
private fun SignInPage(onAbout: () -> Unit = {}, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Zen.colors.window)) {
        Column(Modifier.fillMaxSize().padding(Zen.Space.xxl), Arrangement.spacedBy(Zen.Space.xl, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text("ZenTask", color = Zen.colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            content()
        }
        TextButton(onAbout, Modifier.align(Alignment.BottomCenter).padding(Zen.Space.s)) { Text("About ZenTask") }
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
private fun SettingsDialog(state: DesktopState, sync: SyncStatus, onDismiss: () -> Unit, onAbout: () -> Unit) {
    val updater = state.updater
    val update by updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    var autoCheck by remember { mutableStateOf(updater.autoCheck) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(480.dp).clipCard().background(Zen.colors.window).verticalScroll(rememberScrollState()).padding(Zen.Space.l),
            verticalArrangement = Arrangement.spacedBy(Zen.Space.m),
        ) {
            Text("Settings", color = Zen.colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            CardCaption("Sync")
            CardBox {
                Row(Modifier.fillMaxWidth().padding(horizontal = Zen.Card.rowPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(syncText(sync), color = Zen.colors.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { state.core.requestSync() }) { Text("Sync now") }
                }
            }
            Devices(state, onDismiss)
            CardCaption("Updates")
            CardBox {
                Column(Modifier.fillMaxWidth().padding(horizontal = Zen.Card.rowPadding, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UpdateStatus(update)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UpdateAction(update, onCheck = { scope.launch { updater.checkForUpdate() } }, onInstall = { scope.launch { updater.install() } })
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
                TextButton(onClick = onAbout) { Text("About ZenTask") }
                TextButton(onClick = onDismiss) { Text("Done") }
            }
        }
    }
}

/** The devices in Settings, from the server each time the dialog opens and after each change. */
@Composable
private fun Devices(state: DesktopState, onSignedOut: () -> Unit) {
    val account = state.core.account
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<AccountInfo?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<String?>(null) }

    fun attempt(what: suspend () -> Unit) = scope.launch {
        try {
            what()
            problem = null
        } catch (e: SyncException) {
            problem = if (e.kind == SyncErrorKind.NETWORK) "No connection to the server" else "The server didn't answer"
        }
    }
    fun change(what: suspend () -> Unit) = attempt {
        what()
        info = account.load().also { now -> account.acknowledge(now.devices.map { it.id }) }
    }
    fun switch(on: Boolean) = change {
        when (account.setPhoneSignIn(on)) {
            SwitchSet.DONE -> asking = false
            SwitchSet.PASSWORD_NEEDED -> asking = true
            SwitchSet.FAILED -> account.load() // Says why: offline or not.
        }
    }
    LaunchedEffect(Unit) { change {} }

    DevicesCards(
        info, problem, onRetry = { change {} },
        onSignOut = { device, withLetIn ->
            when {
                !device.current -> change { account.signOut(device.id, withLetIn) }
                withLetIn -> attempt { state.signOutWithLetIn(); onSignedOut() }
                else -> { state.signOut(); onSignedOut() }
            }
        },
        onSignOutOthers = { change { account.signOutOthers() } },
        onSwitch = { switch(it) },
    )
    if (asking) PasswordDialog(wrong, onDismiss = { asking = false; wrong = null }) { password ->
        scope.launch {
            wrong = account.confirmPassword(password)
            if (wrong == null) switch(true)
        }
    }
}

private fun syncText(s: SyncStatus): String = when (s) {
    SyncStatus.Idle -> "Not synced yet"
    SyncStatus.Syncing -> "Syncing…"
    is SyncStatus.Synced -> "Synced"
    is SyncStatus.Failed -> "Sync failed: ${s.message}"
}

private fun Modifier.clipCard(): Modifier = this.clip(RoundedCornerShape(Zen.Card.radius))
