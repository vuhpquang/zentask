package com.vuhpquang.zentask.wear

import android.Manifest
import android.app.Activity
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inbox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CheckboxButton
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.input.RemoteInputIntentHelper
import com.vuhpquang.zentask.model.Project
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class WearActivity : ComponentActivity() {
    /** Set by the tiles and the complication: open straight on the list picker, or on voice input for one list. */
    private val openAdd = MutableStateFlow<AddRequest?>(null)
    /** Set when a tile or card opens the app: back to Today if it was left on another screen. */
    private val openHome = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val zen = (application as WearApplication).zen
        openAdd.value = intent?.let(::addRequest)
        setContent {
            // ZenTask's dark accent; watch faces are always dark.
            MaterialTheme(colorScheme = ColorScheme(primary = Accent, onPrimary = OnAccent)) {
                AppScaffold { WearApp(zen, openAdd, openHome) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        addRequest(intent)?.let { openAdd.value = it }
        if (intent.getBooleanExtra(EXTRA_HOME, false)) openHome.value = true
    }

    override fun onResume() {
        super.onResume()
        val zen = (application as WearApplication).zen
        zen.checkUpdatesIfDue()
        zen.resumeUpdateAfterPermission()
    }

    override fun onStop() {
        super.onStop()
        // Ticked tasks waiting for their Undo are completed now, before the app may be killed.
        (application as WearApplication).zen.flushPending()
    }

    private fun addRequest(intent: Intent): AddRequest? =
        if (intent.getBooleanExtra(EXTRA_ADD, false)) AddRequest(intent.getStringExtra(EXTRA_LIST)) else null

    companion object {
        const val EXTRA_ADD = "add"
        /** Show Today (the title of a tile or card). */
        const val EXTRA_HOME = "home"
        /** With [EXTRA_ADD]: the list whose voice input opens at once (Quick add tile). */
        const val EXTRA_LIST = "listId"
    }
}

/** Open Add task; [listId] skips the list picker and starts voice input for that list. */
data class AddRequest(val listId: String?, val at: Long = System.nanoTime())

private val Accent = Color(0xFF8B8CFF)
private val OnAccent = Color(0xFF14143A)
private val Muted = Color(0xFFB9B7C6)
private val OverdueRed = Color(0xFFFFB4A8)
private val UpdateGreen = Color(0xFF1E3A2C)
private val OnUpdateGreen = Color(0xFFCDEFD9)
private val AddedTile = Color(0xFF191838)

/** Big targets: the owner's watch is a 40 mm Galaxy Watch (≈192 dp round), so actions are full width and tall. */
private val BigButtonHeight = 64.dp

/**
 * Today → Add task (pick a list → say the title → pick the day, unless the sentence had one) → Added → Today.
 * The tile and the complication open the list picker directly.
 */
@Composable
private fun WearApp(zen: WearZen, openAdd: MutableStateFlow<AddRequest?>, openHome: MutableStateFlow<Boolean>) {
    val nav = rememberSwipeDismissableNavController()
    val haptics = LocalHapticFeedback.current
    var draftList by remember { mutableStateOf<WearList?>(null) }
    var draftTitle by remember { mutableStateOf("") }
    var added by remember { mutableStateOf<WearAdded?>(null) }
    val wantsAdd by openAdd.collectAsState()
    var autoList by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(wantsAdd) {
        val request = wantsAdd ?: return@LaunchedEffect
        nav.popBackStack("today", inclusive = false)
        autoList = request.listId
        nav.navigate("list")
        openAdd.value = null
    }

    val wantsHome by openHome.collectAsState()
    LaunchedEffect(wantsHome) {
        if (!wantsHome) return@LaunchedEffect
        nav.popBackStack("today", inclusive = false)
        openHome.value = false
    }

    fun showAdded(a: WearAdded) {
        added = a
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        nav.navigate("added") { popUpTo("today") }
    }

    SwipeDismissableNavHost(navController = nav, startDestination = "today") {
        composable("today") { TodayScreen(zen, onAdd = { nav.navigate("list") }) }
        composable("list") {
            ListScreen(zen, autoListId = autoList, onAutoStarted = { autoList = null }, onTitle = { list, text ->
                draftList = list
                val spoken = zen.addSpoken(text, list.id)
                if (spoken != null) {
                    showAdded(spoken)
                } else {
                    draftTitle = text
                    nav.navigate("day")
                }
            })
        }
        composable("day") {
            DayScreen(draftTitle, draftList) { day ->
                draftList?.let { showAdded(zen.addOnDay(draftTitle, it.id, day)) }
            }
        }
        composable("added") {
            AddedScreen(added, onUndo = {
                added?.let(zen::undoAdd)
                backToToday(nav)
            }, onTimeout = { backToToday(nav) })
        }
    }
}

private fun backToToday(nav: NavHostController) {
    if (nav.currentDestination?.route == "added") nav.popBackStack("today", inclusive = false)
}

@Composable
private fun TodayScreen(zen: WearZen, onAdd: () -> Unit) {
    val today by zen.today.collectAsState()
    val signedIn by zen.signedIn.collectAsState()
    val justDone by zen.justDone.collectAsState()
    val update by zen.updater.state.collectAsState()
    val keepOn by zen.updater.keepOn.collectAsState()
    var askSignOut by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val state = rememberScalingLazyListState(initialCenterItemIndex = 1)
    if (UpdateLook.keepsScreenOn(update, keepOn)) KeepScreenOn()
    AskForNotifications(zen)
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(scrollState = state) { padding ->
            ScalingLazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxWidth()) {
                val overdue = today?.overdue.orEmpty()
                val tasks = today?.tasks.orEmpty()
                val left = overdue.size + tasks.size
                item { ListHeader { Text(if (left == 0) "Today" else "Today · $left") } }
                UpdateLook.of(update, keepOn)?.let { look ->
                    item {
                        UpdateButton(look, onClick = {
                            when (look.tap) {
                                UpdateLook.Tap.INSTALL -> zen.installUpdate()
                                UpdateLook.Tap.KEEP_ON -> { haptics.performHapticFeedback(HapticFeedbackType.Confirm); zen.updater.toggleKeepOn() }
                            }
                        })
                    }
                }
                item {
                    Button(
                        onClick = onAdd,
                        modifier = Modifier.fillMaxWidth().height(BigButtonHeight),
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(28.dp)) },
                        label = { Text("Add task", style = MaterialTheme.typography.titleMedium) },
                    )
                }
                if (overdue.isNotEmpty()) {
                    item { ListHeader { Text("Overdue · ${overdue.size}", color = OverdueRed) } }
                    for (r in overdue) item(key = "o_" + r.task.id) {
                        TaskRow(r, OverdueRed) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); zen.complete(r.task) }
                    }
                    item {
                        Button(
                            onClick = { zen.moveOverdueToToday() },
                            colors = ButtonDefaults.outlinedButtonColors(),
                            border = ButtonDefaults.outlinedButtonBorder(enabled = true),
                            modifier = Modifier.fillMaxWidth(),
                            icon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) },
                            label = { Text("Move to today") },
                        )
                    }
                    item { ListHeader { Text("Today", color = Muted) } }
                }
                if (today != null && tasks.isEmpty()) {
                    item {
                        Text(
                            if (overdue.isEmpty()) "Nothing left for today" else "Nothing else today",
                            textAlign = TextAlign.Center, color = Muted, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                for (r in tasks) item(key = r.task.id) {
                    TaskRow(r, Muted) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); zen.complete(r.task) }
                }
                item { Footer(zen, update, signedIn, onSignOut = { askSignOut = true }) }
                if (!signedIn) item { SignIn(zen) }
            }
        }
        if (justDone != null) UndoPill(onUndo = { zen.undoDone() }, modifier = Modifier.align(Alignment.BottomCenter))
    }
    AlertDialog(
        visible = askSignOut,
        onDismissRequest = { askSignOut = false },
        title = { Text("Sign out?") },
        text = { Text("Syncing stops until you enter the server password again.", textAlign = TextAlign.Center) },
        dismissButton = { AlertDialogDefaults.DismissButton(onClick = { askSignOut = false }) },
        confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = { askSignOut = false; zen.signOut() }) },
    )
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun TaskRow(row: WearRow, labelColor: Color, onTick: () -> Unit) {
    CheckboxButton(
        checked = false,
        onCheckedChange = { onTick() },
        label = { Text(row.task.title.ifBlank { "Untitled" }, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = row.label?.let { l -> { Text(l, color = labelColor) } },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** "Done · Undo" for [WearZen.UNDO_MS] after a tick, above the bottom edge of the round screen. */
@Composable
private fun UndoPill(onUndo: () -> Unit, modifier: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .padding(bottom = 18.dp)
            .width(130.dp)
            .height(44.dp)
            .background(Color(0xFFE6E5EC), RoundedCornerShape(22.dp))
            .padding(start = 16.dp, end = 4.dp),
    ) {
        Text("Done", color = Color(0xFF1E1D2A), style = MaterialTheme.typography.labelMedium)
        Button(
            onClick = onUndo,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5357D6), contentColor = Color.White),
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier.height(36.dp),
            label = { Text("Undo", style = MaterialTheme.typography.labelMedium) },
        )
    }
}

@Composable
private fun UpdateButton(look: UpdateLook, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = UpdateGreen, contentColor = OnUpdateGreen, secondaryContentColor = OnUpdateGreen, iconColor = OnUpdateGreen,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        // While it runs the text gets the icon's room, so it fits at the watch's largest font size too.
        icon = if (look.tap == UpdateLook.Tap.INSTALL) { { Icon(Icons.Rounded.Download, contentDescription = null) } } else null,
        label = { Text(look.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = { Column { for (l in look.lines) Text(l, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    )
}

/** Version, Check for updates, a failed check's reason, Sign out. */
@Composable
private fun Footer(zen: WearZen, update: WearUpdater.State, signedIn: Boolean, onSignOut: () -> Unit) {
    val line = when (update) {
        WearUpdater.State.Checking -> "Checking…"
        WearUpdater.State.UpToDate -> "ZenTask ${zen.updater.currentVersion} · up to date"
        else -> "ZenTask ${zen.updater.currentVersion}"
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(line, color = Muted, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        (update as? WearUpdater.State.Failed)?.let { Text(it.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center) }
        Button(
            onClick = { zen.checkUpdates() },
            colors = ButtonDefaults.outlinedButtonColors(),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true),
            label = { Text("Check for updates", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (signedIn) {
            Button(
                onClick = onSignOut,
                colors = ButtonDefaults.outlinedButtonColors(),
                label = { Text("Sign out", color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text("Sign in to sync", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Reminders need the notification permission (asked once, the first time Today shows). */
@Composable
private fun AskForNotifications(zen: WearZen) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { zen.askedNotifications = true }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted && !zen.askedNotifications) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/**
 * Step 1: which list. Personal and Works on top (tall), then every other list, Inbox last. Tapping one opens
 * voice input straight away.
 */
@Composable
private fun ListScreen(zen: WearZen, autoListId: String?, onAutoStarted: () -> Unit, onTitle: (WearList, String) -> Unit) {
    val today by zen.today.collectAsState()
    var pending by remember { mutableStateOf<WearList?>(null) }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val list = pending ?: return@rememberLauncherForActivityResult
        spokenTitle(result)?.let(zen::cleanTitle)?.let { onTitle(list, it) }
    }
    val keyboard = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val list = pending ?: return@rememberLauncherForActivityResult
        typedTitle(result)?.let(zen::cleanTitle)?.let { onTitle(list, it) }
    }
    val lists = today?.lists.orEmpty()
    fun speakFor(list: WearList) {
        pending = list
        try {
            speech.launch(speechIntent())
        } catch (_: ActivityNotFoundException) {
            keyboard.launch(keyboardIntent())
        }
    }
    // From the Quick add tile: go straight to voice input for that list (back = this list picker).
    LaunchedEffect(autoListId, lists) {
        val id = autoListId ?: return@LaunchedEffect
        val list = lists.firstOrNull { it.id == id } ?: return@LaunchedEffect
        onAutoStarted()
        speakFor(list)
    }
    val state = rememberScalingLazyListState(initialCenterItemIndex = 1)
    ScreenScaffold(scrollState = state) { padding ->
        ScalingLazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxWidth()) {
            // An empty first row: centring on Personal keeps it and Works clear of the clock at the top.
            item { Spacer(Modifier.height(1.dp)) }
            for ((i, list) in lists.withIndex()) {
                if (!list.pinned && i > 0 && lists[i - 1].pinned) {
                    item { ListHeader { Text("Other lists", color = Muted) } }
                }
                item(key = list.id) {
                    Button(
                        onClick = { speakFor(list) },
                        colors = if (i == 0) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = if (list.pinned) 60.dp else 52.dp),
                        icon = when {
                            list.emoji.isNotEmpty() -> ({ Text(list.emoji, fontSize = if (list.pinned) 22.sp else 18.sp) })
                            list.id == Project.INBOX_ID -> ({ Icon(Icons.Rounded.Inbox, contentDescription = null) })
                            else -> null
                        },
                        label = {
                            Text(
                                list.name,
                                style = if (list.pinned) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
                                maxLines = if (list.pinned) 1 else 2, overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }
    }
}

/** Step 3 (only when the sentence had no date): Today and Tomorrow side by side, No date below. */
@Composable
private fun DayScreen(title: String, list: WearList?, onPick: (WearDay) -> Unit) {
    ScreenScaffold {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        ) {
            Text(
                listOfNotNull(list?.emoji?.takeIf { it.isNotEmpty() }, title).joinToString(" "),
                style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                DayButton("Today", primary = true, Modifier.weight(1f)) { onPick(WearDay.TODAY) }
                DayButton("Tomorrow", primary = false, Modifier.weight(1f)) { onPick(WearDay.TOMORROW) }
            }
            Button(
                onClick = { onPick(WearDay.NONE) },
                colors = ButtonDefaults.outlinedButtonColors(),
                border = ButtonDefaults.outlinedButtonBorder(enabled = true),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(52.dp),
                label = { Text("No date", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
            )
        }
    }
}

@Composable
private fun DayButton(label: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
        contentPadding = PaddingValues(horizontal = 2.dp),
        modifier = modifier.height(BigButtonHeight),
        label = { Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.fillMaxWidth()) },
    )
}

/** Step 4: where the task went, with Undo; back to Today by itself. */
@Composable
private fun AddedScreen(added: WearAdded?, onUndo: () -> Unit, onTimeout: () -> Unit) {
    LaunchedEffect(added) {
        delay(ADDED_MS)
        onTimeout()
    }
    ScreenScaffold {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(top = 14.dp),
        ) {
            Box(Modifier.size(64.dp).background(AddedTile, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = Accent, modifier = Modifier.size(36.dp))
            }
            Text("Added", style = MaterialTheme.typography.titleMedium)
            Text(added?.whenLabel.orEmpty(), color = Muted, style = MaterialTheme.typography.labelMedium)
            Button(
                onClick = onUndo,
                colors = ButtonDefaults.filledTonalButtonColors(),
                contentPadding = PaddingValues(horizontal = 18.dp),
                modifier = Modifier.height(40.dp),
                label = { Text("Undo") },
            )
        }
    }
}

private const val ADDED_MS = 2_500L
private const val TITLE_KEY = "title"

/** System voice input, in Vietnamese (the owner's task titles are mostly Vietnamese). */
private fun speechIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
    putExtra(RecognizerIntent.EXTRA_PROMPT, "Task title")
}

/** No speech recognizer on the watch: Wear's own input screen (voice, keyboard or handwriting). */
private fun keyboardIntent(): Intent = RemoteInputIntentHelper.createActionRemoteInputIntent().also {
    RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(RemoteInput.Builder(TITLE_KEY).setLabel("Task title").build()))
}

private fun spokenTitle(result: ActivityResult): String? =
    if (result.resultCode != Activity.RESULT_OK) null
    else result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()

private fun typedTitle(result: ActivityResult): String? =
    if (result.resultCode != Activity.RESULT_OK) null
    else result.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(TITLE_KEY)?.toString() }

@Composable
private fun SignIn(zen: WearZen) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp)).padding(12.dp),
        ) {
            if (password.isEmpty()) Text("Server password", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
        Button(
            onClick = {
                busy = true
                scope.launch { error = zen.signIn(password); busy = false; if (error == null) password = "" }
            },
            enabled = password.isNotBlank() && !busy,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            label = { Text(if (busy) "Signing in…" else "Sign in") },
        )
    }
}
