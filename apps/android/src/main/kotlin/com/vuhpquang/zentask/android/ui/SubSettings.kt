package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.subs.CurrencyChange
import com.vuhpquang.zentask.subs.SubPrefs
import com.vuhpquang.zentask.subs.SubText

private val RENEWAL_DAYS = listOf(SubPrefs.OFF, 0, 1, 2, 3, 7)
private val YEARLY_DAYS = listOf(SubPrefs.OFF, 0, 1, 3, 7, 14, 30)
private val SUMMARY_DAYS = listOf(1, 5, 10, 15, 20, 25, 28)

private fun leadText(days: Int) = if (days < 0) "Off" else SubText.lead(days)

/** "1st", "22nd", "15th". */
internal fun ordinal(n: Int): String = "$n" + if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }

/**
 * Settings → Subscriptions (board C2SetPhone). What and when is the owner's choice for all devices; whether this one rings is its own.
 */
@Composable
internal fun SubSettingsPage(app: ZenApp, openCurrency: () -> Unit) {
    val revision by app.revision.collectAsState()
    val subs = app.core.subscriptions
    val notify by app.subNotify.collectAsState()
    var p by remember(revision) { mutableStateOf(subs.prefs()) }
    fun set(new: SubPrefs) { p = new; subs.setPrefs(new) }
    /** The row whose choices are open. */
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    val close = { asking = null }
    when (asking) {
        "renewals" -> ChoiceDialog("Renewals", RENEWAL_DAYS.map { it to leadText(it) }, p.renewalDays, close) { set(p.copy(renewalDays = it)) }
        "yearly" -> ChoiceDialog("Yearly renewals", YEARLY_DAYS.map { it to leadText(it) }, p.renewalDaysYearly, close) { set(p.copy(renewalDaysYearly = it)) }
        "time" -> TimeDialog("Time", p.renewalMinutes, close) { set(p.copy(renewalMinutes = it)) }
        "hand" -> ChoiceDialog("By hand", listOf(true to "Every day until paid", false to "On the day"), p.dailyUntilPaid, close) { set(p.copy(dailyUntilPaid = it)) }
        "trials" -> {
            val (days, minutes) = NotificationPlanner.parseCountdownReminder(p.trialRemind) ?: (1 to 9 * 60)
            LeadDialog("Free trials", if (p.trials) days else -1, minutes, off = true, close) { d, at -> set(if (d == null) p.copy(trials = false) else p.copy(trials = true, trialRemind = NotificationPlanner.countdownReminder(d, at))) }
        }
        "ask" -> ChoiceDialog("Still using it?", ASK_MONTHS.map { it to SubText.asked(it) }, p.askEvery, close) { set(p.copy(askEvery = it)) }
        "cards" -> ChoiceDialog("Cards", listOf(true to "30 days before they expire", false to "Off"), p.cards, close) { set(p.copy(cards = it)) }
        "summary" -> SummaryDialog(p, close, ::set)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HabitCard { SwitchLine("Notify on this device", notify) { app.setSubNotify(it) } }
        HabitCard {
            ValueLine("Renewals", leadText(p.renewalDays)) { asking = "renewals" }
            ValueLine("Yearly renewals", leadText(p.renewalDaysYearly)) { asking = "yearly" }
            ValueLine("Time", SubText.clock(p.renewalMinutes)) { asking = "time" }
            ValueLine("By hand", if (p.dailyUntilPaid) "Every day until paid" else "On the day") { asking = "hand" }
            ValueLine("Free trials", if (p.trials) SubText.reminder(p.trialRemind) else "Off") { asking = "trials" }
            ValueLine("Still using it?", SubText.asked(p.askEvery)) { asking = "ask" }
            ValueLine("Cards", if (p.cards) "30 days before they expire" else "Off") { asking = "cards" }
            ValueLine("Month summary", if (p.summary) "On the ${ordinal(p.summaryDay)}, ${SubText.clock(p.summaryMinutes)}" else "Off") { asking = "summary" }
        }
        HabitCard {
            SwitchLine("Show on Today", p.today) { set(p.copy(today = it)) }
            SwitchLine("Show in Calendar", p.calendar) { set(p.copy(calendar = it)) }
        }
        HabitCard { ValueLine("Currency", subs.currency()?.let { subs.currencyOf(it).title } ?: "Pick a currency", openCurrency) }
    }
}

@Composable
private fun SwitchLine(text: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(on, role = Role.Switch, onValueChange = set).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = HabitText.body, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(on, null)
    }
}

@Composable
private fun ValueLine(text: String, value: String, open: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = open).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
        Text(text, style = HabitText.body)
        Text(value, style = HabitText.line, color = Zen.secondary)
    }
}

/** Which day of the month the summary comes, and when. */
@Composable
private fun SummaryDialog(p: SubPrefs, close: () -> Unit, set: (SubPrefs) -> Unit) {
    var day by rememberSaveable { mutableStateOf(if (p.summary) p.summaryDay else 0) }
    var at by rememberSaveable { mutableStateOf(p.summaryMinutes) }
    var clock by rememberSaveable { mutableStateOf(false) }
    if (clock) TimeDialog("Month summary", at, { clock = false }) { at = it }
    SubDialog(close) {
        Text("Month summary", style = HabitText.section)
        Column {
            PickRow("Off", day == 0) { day = 0 }
            for (d in (SUMMARY_DAYS + p.summaryDay).distinct().sorted()) PickRow("On the ${ordinal(d)}", day == d) { day = d }
        }
        if (day > 0) SubTile(Icons.Outlined.Schedule, "Time", SubText.clock(at), Modifier.fillMaxWidth()) { clock = true }
        SubAnswers("Cancel", "Save", close = close) { set(if (day == 0) p.copy(summary = false) else p.copy(summary = true, summaryDay = day, summaryMinutes = at)); close() }
    }
}

/** Settings → Currency (board C2CurChange). Changing it keeps the numbers, so that is asked first. */
@Composable
internal fun CurrencySettings(app: ZenApp, back: () -> Unit) {
    val subs = app.core.subscriptions
    val now = remember { subs.currency() }
    var searching by rememberSaveable { mutableStateOf(false) }
    var wanted by rememberSaveable { mutableStateOf<String?>(null) }
    fun change(code: String) { SubOps.refused { subs.setCurrency(code) }; back() }
    wanted?.let { code ->
        val ask: CurrencyChange? = remember(code) { subs.confirmCurrency(code) }
        if (ask != null) CurrencyChangeDialog(ask.title, ask.text, { wanted = null }) { wanted = null; change(code) }
    }
    CurrencyPick(app, now, searching, { searching = it }) { code ->
        searching = false
        if (code == now) back() else if (subs.confirmCurrency(code) != null) wanted = code else change(code)
    }
}
