package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.tasks.PlannedReminder
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * The notifications of subscriptions, planned like every other one and by each device for itself. An id says the thing, its
 * date and what is said about it (`zt.b.<subId>.<due>.<what>`), so planning again replaces instead of adding, and every device
 * knows which one to take away ([outdated]). Several renewals of one day are one notification.
 */
object SubReminders {
    /** Every id starts with it. */
    const val PREFIX = "zt.b."

    /** Buttons, in [PlannedReminder.buttons]. */
    const val PAID = "paid"
    const val TOMORROW = "tomorrow"
    const val KEEP = "keep"
    const val CANCEL = "cancel"

    const val DAYS = 14
    /** One that stays late is planned this far; the app plans again long before. */
    const val LATE_DAYS = 7
    private const val MINUTE = 60_000L
    /** In place of a subscription: several at once. */
    private const val SEVERAL = "all"
    private const val MONTH = "month"
    private const val TRIAL = "trial"
    private const val ASK = "ask"
    private const val CARD = "card"

    fun plan(data: SubData, prefs: SubPrefs, now: Instant, zone: TimeZone): List<PlannedReminder> {
        val currency = data.currency ?: return emptyList()
        return Plan(data, currency, prefs, now.toLocalDateTime(zone).date, zone).all().filter { it.fireAt > now.toEpochMilliseconds() }
    }

    private class Plan(val data: SubData, val currency: String, val prefs: SubPrefs, val today: LocalDate, val zone: TimeZone) {
        private val subs = data.subs.filter { !it.deleted && it.cancelledOn == null }
        private val last = today.plus(DAYS, DateTimeUnit.DAY)

        fun all(): List<PlannedReminder> {
            val each = subs.map { it to data.schedule(it, today) }
            return renewals(each) + each.flatMap { (sub, s) -> byHand(sub, s) + listOfNotNull(trial(sub, s)) } + questions(each) + cards() + summaries()
        }

        private fun at(day: LocalDate, minutes: Int): Long = day.atStartOfDayIn(zone).toEpochMilliseconds() + minutes * MINUTE
        private fun name(sub: Sub): String = sub.name.ifBlank { "Subscription" }
        private fun money(amount: Long?): String? = amount?.let { AmountText.show(it, currency) }
        private fun data(vararg parts: String?): String = parts.filterNotNull().joinToString(" · ")

        /** A trial nobody has answered says it itself; the first charge needs no second notification. */
        private fun toldByTrial(sub: Sub, due: Int): Boolean = prefs.trials && sub.keptOn == null && sub.trialEnds == due

        /** Renews soon, one notification for each day something renews. */
        private fun renewals(each: List<Pair<Sub, SubSchedule>>): List<PlannedReminder> = each.flatMap { (sub, s) ->
            val lead = { d: SubDue -> if (SubBoard.isYearly(d.plan)) prefs.renewalDaysYearly else prefs.renewalDays }
            s.dates(today, last.plus(maxOf(prefs.renewalDays, prefs.renewalDaysYearly, 0), DateTimeUnit.DAY))
                .filter { it.state == DueState.COMING || it.state == DueState.DUE || (it.state == DueState.PAID && !it.plan.byHand && it.due == Stamp.of(today) && !s.recorded(it.due)) }
                .filter { lead(it) >= 0 && !(it.plan.byHand && lead(it) == 0) && !toldByTrial(sub, it.due) }
                .map { Triple(sub, it, lead(it)) }
        }.groupBy { it.second.due to it.third }.mapNotNull { (key, list) ->
            val (due, lead) = key
            val day = Stamp.date(due) ?: return@mapNotNull null
            val first = day.minus(lead, DateTimeUnit.DAY).takeIf { it in today..last } ?: return@mapNotNull null
            val fire = at(first, prefs.renewalMinutes)
            val away = SubText.away(lead)
            val date = SubText.weekday(due, first)
            val (sub, d) = list.first()
            if (list.size == 1) return@mapNotNull PlannedReminder(
                id = id(sub.id, due, "$lead"), taskId = "", title = "${name(sub)} ${if (d.plan.byHand) "is due" else "renews"} $away", fireAt = fire, kind = PlannedReminder.KIND_SUB,
                body = data(date, money(d.amount)), stamp = due, subId = sub.id, buttons = if (d.plan.byHand) listOf(PAID) else emptyList(),
            )
            val sum = list.map { it.second.amount }.takeIf { null !in it }?.sumOf { it!! }
            PlannedReminder(
                id = id(SEVERAL, due, "$lead"), taskId = "", title = "${list.size} renew $away", fireAt = fire, kind = PlannedReminder.KIND_SUB,
                body = data(SubSummary.names(list.map { name(it.first) }.sortedBy { it.lowercase() }), money(sum)), stamp = due,
            )
        }

        /** By hand: on the day, then once a day until it is paid. The oldest late one speaks for the others. */
        private fun byHand(sub: Sub, s: SubSchedule): List<PlannedReminder> {
            val late = s.open().firstOrNull { it.state == DueState.LATE }
            val dates = listOfNotNull(late) + s.dates(today, last).filter { it.plan.byHand && (it.state == DueState.COMING || it.state == DueState.DUE) && !toldByTrial(sub, it.due) }
            val said = HashSet<LocalDate>()
            return dates.flatMap { d ->
                val due = Stamp.date(d.due) ?: return@flatMap emptyList()
                val first = maxOf(due, today)
                (0..LATE_DAYS).map { first.plus(it, DateTimeUnit.DAY) }.filter { it <= last && (it == due || prefs.dailyUntilPaid) && said.add(it) }.map { day ->
                    val days = (day.toEpochDays() - due.toEpochDays()).toInt()
                    PlannedReminder(
                        id = id(sub.id, d.due, "${-days}"), taskId = "", fireAt = at(day, prefs.renewalMinutes), kind = PlannedReminder.KIND_SUB,
                        title = if (days == 0) "${name(sub)} is due today" else "${name(sub)}, ${SubText.late(days)}",
                        body = data((if (days == 0) "" else "Due ") + SubText.weekday(d.due, day), money(d.amount)),
                        stamp = d.due, subId = sub.id, buttons = listOf(PAID, TOMORROW),
                    )
                }
            }
        }

        private fun trial(sub: Sub, s: SubSchedule): PlannedReminder? {
            if (!prefs.trials || !s.trial || sub.keptOn != null) return null
            val ends = sub.trialEnds?.let(Stamp::date) ?: return null
            val (lead, minutes) = NotificationPlanner.parseCountdownReminder(sub.trialRemind ?: prefs.trialRemind) ?: return null
            val day = ends.minus(lead, DateTimeUnit.DAY).takeIf { it in today..last } ?: return null
            val due = Stamp.of(ends)
            val plan = s.next()?.plan
            return PlannedReminder(
                id = id(sub.id, due, TRIAL), taskId = "", title = "${name(sub)} is free until ${if (lead <= 1) SubText.away(lead) else SubText.weekday(due, day)}", fireAt = at(day, minutes),
                kind = PlannedReminder.KIND_SUB_ASK, body = plan?.let { data("Then ${SubText.every(it.every, it.unit).lowercase()}", money(it.amount)) }.orEmpty(),
                stamp = due, subId = sub.id, buttons = listOf(KEEP, CANCEL),
            )
        }

        /** "Still using it?", at most one a day: those of one day ask together. */
        private fun questions(each: List<Pair<Sub, SubSchedule>>): List<PlannedReminder> = each.mapNotNull { (sub, s) ->
            val next = s.next()?.takeIf { it.state == DueState.COMING && !s.trial && s.open().isEmpty() } ?: return@mapNotNull null
            SubBoard.askDay(sub, next, prefs, zone)?.takeIf { it in today..last }?.let { Triple(it, sub, next) }
        }.groupBy { it.first }.map { (day, list) ->
            val (_, sub, next) = list.first()
            val fire = at(day, prefs.renewalMinutes)
            if (list.size == 1) PlannedReminder(
                id = id(sub.id, next.due, ASK), taskId = "", title = "Still using ${name(sub)}?", fireAt = fire, kind = PlannedReminder.KIND_SUB_ASK,
                body = data("${if (next.plan.byHand) "Due" else "Renews"} ${SubText.weekday(next.due, day)}", money(next.amount)), stamp = next.due, subId = sub.id, buttons = listOf(KEEP, CANCEL),
            ) else PlannedReminder(
                id = id(SEVERAL, Stamp.of(day), ASK), taskId = "", title = "Still using these ${list.size}?", fireAt = fire, kind = PlannedReminder.KIND_SUB_ASK,
                body = SubSummary.names(list.map { name(it.second) }.sortedBy { it.lowercase() }).orEmpty(), stamp = Stamp.of(day),
            )
        }

        private fun cards(): List<PlannedReminder> = if (!prefs.cards) emptyList() else data.cards.filter { !it.deleted && !it.archived }.mapNotNull { card ->
            val end = card.expires?.let(SubBoard::lastDay) ?: return@mapNotNull null
            val day = end.minus(SubBoard.CARD_DAYS, DateTimeUnit.DAY).takeIf { it in today..last } ?: return@mapNotNull null
            val on = subs.count { it.cardId == card.id }.takeIf { it > 0 } ?: return@mapNotNull null
            PlannedReminder(
                id = id(card.id, Stamp.of(end), CARD), taskId = "", title = "${card.name} expires ${SubText.day(Stamp.of(end), day)}", fireAt = at(day, prefs.renewalMinutes),
                kind = PlannedReminder.KIND_SUB, body = "$on to move", stamp = Stamp.of(end),
            )
        }

        private fun summaries(): List<PlannedReminder> = if (!prefs.summary) emptyList() else listOf(0, 1).mapNotNull { months ->
            val day = LocalDate(today.year, today.month, prefs.summaryDay).plus(months, DateTimeUnit.MONTH).takeIf { it in today..last } ?: return@mapNotNull null
            val said = SubSummary.of(data, prefs, day, zone) ?: return@mapNotNull null
            PlannedReminder(
                id = id(MONTH, Stamp.of(day), "0"), taskId = "", title = said.title, fireAt = at(day, prefs.summaryMinutes), kind = PlannedReminder.KIND_SUB_SUMMARY,
                body = said.lines.joinToString("\n"), stamp = Stamp.of(day),
            )
        }
    }

    private fun id(subId: String, due: Int, what: String) = "$PREFIX$subId.$due.$what"

    /**
     * Which of the notifications on screen, by id, no longer hold, so that a device takes away what was paid, moved, kept or
     * cancelled on another one. For a late one only the newest stays. Ids that aren't of subscriptions are left alone.
     */
    fun outdated(shown: List<String>, data: SubData, prefs: SubPrefs, today: LocalDate): List<String> {
        val now = Stamp.of(today)
        val parts = shown.filter { it.startsWith(PREFIX) }.associateWith { it.removePrefix(PREFIX) }.mapValues { (_, rest) ->
            val what = rest.substringAfterLast('.')
            val before = rest.substringBeforeLast('.', "")
            Triple(before.substringBeforeLast('.', ""), before.substringAfterLast('.').toIntOrNull() ?: 0, what)
        }
        return parts.filter { (_, p) ->
            val (about, due, what) = p
            when {
                data.currency == null -> true
                about == MONTH -> due / 100 != now / 100
                about == SEVERAL -> due < now
                what == CARD -> data.cards.none { it.id == about && !it.deleted && !it.archived && it.expires == due / 100 } || data.subs.none { !it.deleted && it.cancelledOn == null && it.cardId == about }
                else -> {
                    val sub = data.subs.firstOrNull { it.id == about && !it.deleted && it.cancelledOn == null } ?: return@filter true
                    val s = data.schedule(sub, today)
                    when (what) {
                        TRIAL -> !s.trial || sub.trialEnds != due || sub.keptOn != null
                        ASK -> s.next()?.due != due || (sub.keptOn ?: 0) >= Stamp.of(Stamp.date(due)?.minus(SubBoard.ASK_DAYS_YEARLY, DateTimeUnit.DAY) ?: today)
                        else -> {
                            val date = s.on(due) ?: return@filter true
                            val open = if (date.plan.byHand) !date.state.settled else due >= now && !s.recorded(due)
                            val days = what.toIntOrNull() ?: return@filter false
                            !open || parts.values.any { it.first == about && it.second == due && (it.third.toIntOrNull() ?: days) < days }
                        }
                    }
                }
            }
        }.keys.toList()
    }
}
