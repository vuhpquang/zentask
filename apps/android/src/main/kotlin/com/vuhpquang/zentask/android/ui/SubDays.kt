package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.SUB_PAGE
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubLook
import com.vuhpquang.zentask.subs.SubRow

/** What a subscription's row does outside its own page. Its questions open here, its pages in the Subs tab. */
@Composable
internal fun rememberSubTaps(app: ZenApp, snackbar: SnackbarHostState): SubTaps {
    val say = rememberSay(snackbar)
    val ops = remember(app, say) { SubOps(app, say) }
    var ask by rememberSaveable { mutableStateOf<String?>(null) }
    val page: (String) -> Unit = { app.openArea.value = SUB_PAGE + it }
    ask?.let { SubAskHost(app, ops, it, openCards = { page(SubPage.CARDS) }, next = { n -> ask = n }) }
    return remember(ops) { SubTaps(ops, { page(SubPage.one(it)) }, { ask = it }, { app.subCancel.value = it }) }
}

/** Today's card "Renewals" (board C2TodayPhone): due or renewing today, late, and what was paid today. In no count. */
@Composable
internal fun Renewals(app: ZenApp, rows: List<SubRow>, snackbar: SnackbarHostState) {
    val taps = rememberSubTaps(app, snackbar)
    Column(Modifier.padding(top = 8.dp)) {
        Caption("Renewals")
        CardBox {
            for (row in rows) Row(Modifier.fillMaxWidth().clickable { taps.open(row.sub.id) }.heightIn(min = 56.dp).padding(start = 4.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                SignButton(row, taps, late = row.warns)
                SubIcon(row, 40.dp)
                Spacer(Modifier.width(12.dp))
                SubWords(row.sub.name, row.line, row.amountText, Modifier.weight(1f), warn = row.warns)
            }
        }
    }
}

/** A date of a subscription in the calendar's list (board C2CalPhone). */
@Composable
internal fun RenewalEntry(app: ZenApp, e: CalendarEntry, taps: SubTaps) {
    val day = e.sub ?: return
    val sub = remember(e) { app.core.subscriptions.sub(day.subId) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Zen.card).clickable { taps.open(day.subId) }.heightIn(min = 52.dp).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A failed charge is paid like a late one.
        SignButton(day.subId, e.title, day.due, if (day.state == DueState.FAILED) SubMarkLook.Late else SubMarkLook.of(day.state, day.byHand), taps)
        SubIcon(SubLook.icon(sub?.iconId, e.title), SubLook.letter(e.title), SubLook.tone(sub?.tone, e.title), 36.dp)
        Spacer(Modifier.width(12.dp))
        SubWords(e.title, day.line, day.amountText, Modifier.weight(1f), warn = day.needs)
    }
}
