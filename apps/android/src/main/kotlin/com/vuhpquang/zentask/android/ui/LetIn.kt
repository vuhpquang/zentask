package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.account.DeviceText
import com.vuhpquang.zentask.account.QrAnswered
import com.vuhpquang.zentask.account.QrOpened
import com.vuhpquang.zentask.android.OwnerCheck
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.sync.QrAsk
import com.vuhpquang.zentask.sync.SyncException
import kotlinx.coroutines.launch

/** Where a device that wants in stands on this phone. */
internal sealed interface LetIn {
    data object Opening : LetIn
    /** This phone came in with another one: the password first, once. */
    data object Password : LetIn
    /** [problem]: the answer didn't reach the server. */
    data class Ask(val ask: QrAsk, val problem: String? = null) : LetIn
    data class Done(val ask: QrAsk, val problem: String? = null) : LetIn
    /** [again]: worth another try with the same code. */
    data class Ended(val title: String, val text: String? = null, val good: Boolean = false, val again: Boolean = false) : LetIn

    companion object {
        private const val NEW_CODE = "Get a new code on the other device and scan it."
        private val GONE = Ended("Code expired", NEW_CODE)

        fun of(opened: QrOpened): LetIn = when (opened) {
            is QrOpened.Ask -> Ask(opened.ask)
            QrOpened.Gone -> GONE
            QrOpened.Used -> Ended("Code already used", NEW_CODE)
            QrOpened.PasswordNeeded -> Password
            is QrOpened.Failed -> Ended("Not signed in", opened.message, again = true)
        }

        fun after(answered: QrAnswered, ask: QrAsk): LetIn = when (answered) {
            QrAnswered.DONE -> Done(ask)
            QrAnswered.WRONG_NUMBER -> Ended("Not signed in", "The number didn't match. Nobody got in.")
            QrAnswered.GONE -> GONE
            QrAnswered.FAILED -> Ask(ask, "The server didn't answer. Try again")
        }
    }
}

/** "Sign in this device?" for the scanned [code]: who asks, which number it shows, then the phone's own check. */
@Composable
internal fun LetInScreen(app: ZenApp, code: String, close: () -> Unit) {
    val context = LocalContext.current
    val account = app.core.account
    val scope = rememberCoroutineScope()
    val signedIn by app.signedIn.collectAsState()
    var state by remember { mutableStateOf<LetIn>(LetIn.Opening) }
    var busy by remember { mutableStateOf(false) }
    // Also right after the password, when nobody was signed in here.
    LaunchedEffect(signedIn, state == LetIn.Opening) { if (signedIn && state == LetIn.Opening) state = LetIn.of(account.open(code)) }
    fun act(what: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { what() } finally { busy = false } }
    }

    val s = state
    when {
        !signedIn -> LetInForm("Sign in", close) { PasswordForm(app) }
        s == LetIn.Opening -> LetInWaiting()
        s == LetIn.Password -> LetInForm("Type the password once", close) {
            PasswordForm("Continue", "Checking…", null) { password -> account.confirmPassword(password).also { if (it == null) state = LetIn.Opening } }
        }
        s is LetIn.Ask -> LetInAsk(s, busy, close, onRefuse = { app.refuse(s.ask.id); close() }) { number ->
            act {
                val mine = !app.askOwner.value || !OwnerCheck.possible(context) || OwnerCheck.ask(context, "Sign in ${s.ask.name}")
                if (mine) state = LetIn.after(account.answer(s.ask.id, allow = true, number = number), s.ask)
            }
        }
        s is LetIn.Done -> LetInResult("${s.ask.name} is signed in", s.problem, good = true, busy, onDone = close, other = "Sign it out") {
            act {
                state = try {
                    account.signOut(s.ask.id, withLetIn = true)
                    LetIn.Ended("${s.ask.name} is signed out", good = true)
                } catch (_: SyncException) {
                    s.copy(problem = "Still signed in. Check your connection and try again")
                }
            }
        }
        s is LetIn.Ended -> LetInResult(s.title, s.text, s.good, busy, onDone = close, other = if (s.again) "Try again" else null) { state = LetIn.Opening }
    }
}

/** One column, not wider than a phone's, on the page's colour. */
@Composable
private fun LetInPage(title: String?, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (title != null) LetInBar(title, close) else Spacer(Modifier.statusBarsPadding())
            Column(Modifier.widthIn(max = 480.dp).fillMaxSize().navigationBarsPadding().imePadding().padding(horizontal = 16.dp).padding(bottom = 16.dp), content = content)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LetInBar(title: String, close: () -> Unit) = TopAppBar(
    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    title = { Text(title, fontWeight = FontWeight.Bold) }, navigationIcon = { CloseButton(close) },
)

@Composable
private fun LetInForm(title: String, close: () -> Unit, form: @Composable () -> Unit) = LetInPage(title, close) { form() }

@Composable
private fun LetInWaiting() = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
internal fun LetInAsk(state: LetIn.Ask, busy: Boolean, close: () -> Unit, picked: Int? = null, now: Long = System.currentTimeMillis(), onRefuse: () -> Unit, onAllow: (Int) -> Unit) {
    val ask = state.ask
    var number by remember(ask.id) { mutableStateOf(picked) }
    LetInPage("Sign in this device?", close) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            CardBox {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        Box(Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                            Icon(DeviceText.kind(ask.platform, ask.name).icon(), null, Modifier.size(30.dp), MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Column {
                            Text(ask.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(ask.app, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Fact(Icons.Outlined.Place, DeviceText.where(ask.place, ask.sameNetwork), if (ask.sameNetwork) Zen.secondary else Zen.slipInk)
                    Fact(Icons.Outlined.Schedule, if (now - ask.at < 60_000) "Just now" else "${(now - ask.at) / 60_000} min ago", Zen.secondary)
                }
            }
        }
        Text(DeviceText.question(ask.platform, ask.name), Modifier.padding(top = 16.dp, bottom = 14.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(12.dp)) {
            for (n in ask.numbers) NumberTile(n, n == number, Modifier.weight(1f)) { if (!busy) number = n }
        }
        Text(state.problem.orEmpty(), Modifier.heightIn(min = 40.dp).padding(vertical = 10.dp), color = MaterialTheme.colorScheme.error)
        WideButton("Sign in", enabled = number != null && !busy) { number?.let(onAllow) }
        TextButton(onRefuse, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) { Text("Don't sign in", color = Zen.overdue) }
    }
}

@Composable
private fun Fact(icon: ImageVector, text: String, color: Color) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(18.dp), color)
    Text(text, color = color)
}

@Composable
private fun NumberTile(number: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.height(72.dp).clip(shape).background(if (selected) colors.primaryContainer else colors.surfaceContainer)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outline, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        Alignment.Center,
    ) { Text("$number", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = if (selected) colors.onPrimaryContainer else colors.onSurface) }
}

/** How it ended, with [other] as the second button. */
@Composable
internal fun LetInResult(title: String, text: String?, good: Boolean, busy: Boolean = false, onDone: () -> Unit, other: String? = null, onOther: () -> Unit = {}) = LetInPage(null, onDone) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Box(Modifier.size(112.dp).clip(CircleShape).background(if (good) Zen.goodSoft else Zen.missedDay), Alignment.Center) {
            Icon(if (good) Icons.Filled.Check else Icons.Filled.Close, null, Modifier.size(52.dp), if (good) Zen.good else Zen.missedDayInk)
        }
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        text?.let { Text(it, color = Zen.secondary, textAlign = TextAlign.Center) }
    }
    WideButton("Done", enabled = !busy, onClick = onDone)
    if (other != null) TextButton(onOther, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) { Text(other, color = if (good) Zen.overdue else MaterialTheme.colorScheme.primary) }
}
