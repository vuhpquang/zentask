package com.vuhpquang.zentask.wear

import android.app.Activity
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CheckboxButton
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SuccessConfirmationDialog
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.confirmationDialogCurvedText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.input.RemoteInputIntentHelper
import kotlinx.coroutines.launch

class WearActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val zen = (application as WearApplication).zen
        setContent {
            // ZenTask's dark accent; watch faces are always dark.
            MaterialTheme(colorScheme = ColorScheme(primary = Color(0xFF8B8CFF), onPrimary = Color(0xFF14143A))) {
                AppScaffold { WearApp(zen) }
            }
        }
    }
}

/** Big targets: the owner's watch is a 40 mm Galaxy Watch, so every action is a full-width, tall button. */
private val BigButtonHeight = 64.dp

/** Today → Add task (pick a list → say the title → pick the day) → "Added" → back to Today. */
@Composable
private fun WearApp(zen: WearZen) {
    val nav = rememberSwipeDismissableNavController()
    var draftList by remember { mutableStateOf<WearList?>(null) }
    var draftTitle by remember { mutableStateOf("") }
    var added by remember { mutableStateOf(false) }

    SwipeDismissableNavHost(navController = nav, startDestination = "today") {
        composable("today") { TodayScreen(zen, onAdd = { nav.navigate("list") }) }
        composable("list") {
            ListScreen(zen, onTitle = { list, title ->
                draftList = list
                draftTitle = title
                nav.navigate("day")
            })
        }
        composable("day") {
            DayScreen(draftTitle, draftList) { day ->
                draftList?.let { zen.addTask(draftTitle, it.id, day) }
                added = true
                nav.popBackStack("today", inclusive = false)
            }
        }
    }

    val style = ConfirmationDialogDefaults.curvedTextStyle
    SuccessConfirmationDialog(
        visible = added,
        onDismissRequest = { added = false },
        curvedText = { confirmationDialogCurvedText("Added", style) },
    )
}

@Composable
private fun TodayScreen(zen: WearZen, onAdd: () -> Unit) {
    val today by zen.today.collectAsState()
    val signedIn by zen.signedIn.collectAsState()
    val state = rememberScalingLazyListState(initialCenterItemIndex = 1)
    ScreenScaffold(scrollState = state) { padding ->
        ScalingLazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxWidth()) {
            val tasks = today?.tasks.orEmpty()
            item { ListHeader { Text(if (tasks.isEmpty()) "Today" else "Today · ${tasks.size}") } }
            item {
                Button(
                    onClick = onAdd,
                    modifier = Modifier.fillMaxWidth().height(BigButtonHeight),
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(28.dp)) },
                    label = { Text("Add task", style = MaterialTheme.typography.titleMedium) },
                )
            }
            if (today != null && tasks.isEmpty()) {
                item {
                    Text(
                        "Nothing left for today",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            for (t in tasks) {
                item(key = t.id) {
                    CheckboxButton(
                        checked = false,
                        onCheckedChange = { zen.complete(t.id) },
                        label = { Text(t.title.ifBlank { "Untitled" }, maxLines = 3, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (signedIn) {
                item { CompactButton(onClick = { zen.signOut() }, label = { Text("Sign out") }, colors = ButtonDefaults.outlinedButtonColors(), border = ButtonDefaults.outlinedButtonBorder(enabled = true), modifier = Modifier.padding(top = 12.dp)) }
            } else {
                item { ListHeader { Text("Sign in to sync") } }
                item { SignIn(zen) }
            }
        }
    }
}

/**
 * Step 1: which list. Tapping one opens voice input straight away. A fixed layout (no scrolling, no header: the
 * clock sits on top) so both lists fit on a 40 mm watch at full size.
 */
@Composable
private fun ListScreen(zen: WearZen, onTitle: (WearList, String) -> Unit) {
    val today by zen.today.collectAsState()
    var pending by remember { mutableStateOf<WearList?>(null) }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val list = pending ?: return@rememberLauncherForActivityResult
        spokenTitle(result)?.let { onTitle(list, it) }
    }
    val keyboard = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val list = pending ?: return@rememberLauncherForActivityResult
        typedTitle(result)?.let { onTitle(list, it) }
    }
    ScreenScaffold {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        ) {
            for ((i, list) in today?.lists.orEmpty().withIndex()) {
                Button(
                    onClick = {
                        pending = list
                        try {
                            speech.launch(speechIntent())
                        } catch (_: ActivityNotFoundException) {
                            keyboard.launch(keyboardIntent())
                        }
                    },
                    colors = if (i == 0) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.fillMaxWidth().height(60.dp),
                    icon = if (list.emoji.isNotEmpty()) ({ Text(list.emoji, fontSize = 22.sp) }) else null,
                    label = { Text(list.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(14.dp))
                            Text(" Speak")
                        }
                    },
                )
            }
        }
    }
}

/** Step 3: when. Today and Tomorrow side by side, Skip (no date) below; the title on one line above. */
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
                label = { Text("Skip", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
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
    else result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.cleanTitle()

private fun typedTitle(result: ActivityResult): String? =
    if (result.resultCode != Activity.RESULT_OK) null
    else result.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(TITLE_KEY)?.toString() }?.cleanTitle()

/** Speech comes back lower-case; a task title starts with a capital. */
private fun String.cleanTitle(): String? = trim().takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() }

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
