package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Sub
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus

/** What a date of a subscription is in the calendar; the entry's id is `<subId>@<yyyyMMdd>`. */
data class SubDay(
    val subId: String,
    /** yyyyMMdd. */
    val due: Int,
    val state: DueState,
    val byHand: Boolean,
    /** "Renews", "Due", "Paid", "2 days late", "Charge failed", "Free trial ends". */
    val line: String,
    val amountText: String?,
) {
    /** Late or failed: in the overdue colour, with a ring. */
    val needs: Boolean get() = state == DueState.LATE || state == DueState.FAILED
}

/** One line of a widget. No amounts here: a widget is in everybody's view. */
data class SubWidgetRow(
    val subId: String,
    val name: String,
    val iconId: String?,
    val letter: String,
    val tone: String,
    /** yyyyMMdd. */
    val due: Int,
    val sign: SubSign,
    /** "2 days late", "Mon", "22 Jan". */
    val line: String,
    val late: Boolean,
    /** "Mon 18 Jan" and "in 4 days", for the widget that shows one. */
    val day: String,
    val away: String,
)

/** What a widget shows on [day]: nothing but "Pick a currency" until there is one ([ready]). */
data class SubWidget(
    /** yyyyMMdd. */
    val day: Int,
    val ready: Boolean,
    /** "5 need you"; null when none do. */
    val needs: String?,
    /** The next date of all, whatever is late. */
    val next: SubWidgetRow?,
    /** Late ones first, then by date. */
    val rows: List<SubWidgetRow>,
    /** The number in [needs]. */
    val needsCount: Int = 0,
)

/** Subscriptions on Today, in the calendar and on a widget. */
internal object SubDays {
    /** The card "Renewals" on Today: what is due or renews today, what is late or failed, and what was paid today. */
    fun today(data: SubData, prefs: SubPrefs, today: LocalDate, zone: TimeZone): List<SubRow> {
        val currency = data.currency?.takeIf { prefs.today } ?: return emptyList()
        val now = Stamp.of(today)
        return data.subs.filter { !it.deleted && it.cancelledOn == null }.mapNotNull { sub ->
            val row = SubBoard.row(sub, data, currency, prefs, today, zone)
            if (row.need == SubNeed.LATE || row.need == SubNeed.FAILED || row.due == now) return@mapNotNull row
            val paid = data.schedule(sub, today).recordedPaid().lastOrNull { it.paidOn == now } ?: return@mapNotNull null
            row.copy(need = null, line = "Paid today", due = paid.due, sign = SubSign.CHECK, amount = paid.amount, amountText = paid.amount?.let { AmountText.show(it, currency) })
        }.sortedWith(compareBy({ it.sign == SubSign.CHECK }, { it.due }, { it.sub.name.lowercase() }))
    }

    /** All-day entries, one for each date in view. */
    fun calendar(data: SubData, prefs: SubPrefs, first: LocalDate, count: Int, today: LocalDate, zone: TimeZone): List<CalendarEntry> {
        val currency = data.currency?.takeIf { prefs.calendar } ?: return emptyList()
        val last = first.plus(count - 1, DateTimeUnit.DAY)
        return data.subs.filter { !it.deleted }.flatMap { sub ->
            data.schedule(sub, today).dates(first, last).filter { it.state != DueState.SKIPPED }.mapNotNull { d ->
                val day = Stamp.date(d.due) ?: return@mapNotNull null
                CalendarEntry(
                    id = "${sub.id}@${d.due}", kind = CalendarEntry.SUBSCRIPTION, title = sub.name, start = day.atStartOfDayIn(zone).toEpochMilliseconds(),
                    end = day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds(), allDay = true, color = null, done = d.state == DueState.PAID,
                    sub = SubDay(sub.id, d.due, d.state, d.plan.byHand, line(sub, d, today), d.amount?.let { AmountText.show(it, currency) }),
                )
            }
        }
    }

    private fun line(sub: Sub, d: SubDue, today: LocalDate): String = when (d.state) {
        DueState.PAID -> "Paid"
        DueState.LATE -> SubText.late(-(SubText.daysTo(d.due, today) ?: 0))
        DueState.FAILED -> "Charge failed"
        else -> if (sub.trialEnds == d.due) "Free trial ends" else if (d.plan.byHand) "Due" else "Renews"
    }

    /** What a widget says on [day], which can be a later one than today: it has to stay right while the app is closed. */
    fun widget(data: SubData, prefs: SubPrefs, day: LocalDate, zone: TimeZone, rows: Int): SubWidget {
        val board = SubBoard.build(data, prefs, day, zone)
        if (board.currency == null) return SubWidget(Stamp.of(day), ready = false, needs = null, next = null, rows = emptyList())
        val lines = (board.needs + board.soon + board.later).flatMap { row ->
            val s = data.schedule(row.sub, day)
            val late = row.need == SubNeed.LATE || row.need == SubNeed.FAILED
            listOfNotNull(
                row.due?.takeIf { late }?.let { line(row, it, SubSign.RING, if (row.need == SubNeed.FAILED) "Charge failed" else row.line, true, day) },
                s.next()?.let { line(row, it.due, if (it.plan.byHand) SubSign.RING else SubSign.REPEAT, SubText.short(it.due, day), false, day) },
            )
        }.sortedWith(compareBy({ !it.late }, { it.due }, { it.name.lowercase() }))
        val count = board.needsCount
        return SubWidget(
            day = Stamp.of(day), ready = true, needs = when (count) { 0 -> null; 1 -> "1 needs you"; else -> "$count need you" },
            next = lines.firstOrNull { !it.late }, rows = lines.distinctBy { it.subId }.take(rows), needsCount = count,
        )
    }

    private fun line(row: SubRow, due: Int, sign: SubSign, text: String, late: Boolean, day: LocalDate) = SubWidgetRow(
        subId = row.sub.id, name = row.sub.name, iconId = row.iconId, letter = row.letter, tone = row.tone, due = due, sign = sign, line = text, late = late,
        day = SubText.weekday(due, day), away = SubText.daysTo(due, day)?.let(SubText::away).orEmpty(),
    )
}

/** Feature ids for Pulse, the same in both apps. Never renamed, never with a name or an amount. */
object SubUsage {
    const val PAGE = "subscriptions"
    const val DETAIL = "subscription_detail"
    const val EDITOR = "subscription_editor"
    /** Adding, by one line or by fields. */
    const val ADD = "subscription_add"
    const val CANCEL = "subscription_cancel"
}
