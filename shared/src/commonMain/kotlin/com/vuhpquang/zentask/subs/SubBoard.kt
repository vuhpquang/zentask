package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPerson
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.notify.NotificationPlanner
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Why a subscription needs the owner, in the order the page shows them. */
enum class SubNeed {
    /** By hand and not paid on its day: Paid. */
    LATE,
    /** The charge failed: Paid, Skip. */
    FAILED,
    /** A trial about to end: Keep, Cancel…. */
    TRIAL,
    /** "Still using it?": Keep, Cancel…. */
    ASK,
}

/** The sign at the left of a row. */
enum class SubSign {
    /** By hand, not paid yet: a press pays it. */
    RING,
    /** Pays itself on its day. */
    REPEAT,
    /** Paid today. */
    CHECK,
}

/** One subscription as the lists show it. */
data class SubRow(
    val sub: Sub,
    val need: SubNeed?,
    /** The second line: "Mon 18 Jan", "2 days late", "Free until Sat 16 Jan". Data only. */
    val line: String,
    /** The date the row is about (yyyyMMdd): what Paid, Skip and Undo are called with. Null when there is none. */
    val due: Int?,
    val sign: SubSign,
    /** The whole charge. */
    val price: Money,
    /** "≈ 520,000 ₫" for a price in another currency, when there is a rate. */
    val homeText: String?,
    /** The owner's part, when someone shares it. */
    val partText: String?,
    val plan: SubPlan?,
    val trial: Boolean,
) {
    val iconId: String? get() = HabitIcons.byId(sub.iconId)?.id
    val tone: String get() = SubLook.tone(sub.tone, sub.name)
    /** For the tile when there is no icon. */
    val letter: String get() = SubLook.letter(sub.name)
    val byHand: Boolean get() = plan?.byHand == true
}

/** A card about to expire (or expired) that something is still paid with. */
data class SubCardRow(
    val card: PayCard,
    /** "Expires 31 Jan". */
    val line: String,
    /** Ids of the running subscriptions on it: "Move 5". */
    val toMove: List<String>,
)

object SubLook {
    fun tone(tone: String?, name: String): String =
        tone?.takeIf { it in HabitIcons.TONES } ?: HabitIcons.TONES[name.trim().lowercase().fold(7) { h, c -> (h * 31 + c.code) and 0xFFFF } % HabitIcons.TONES.size]

    fun letter(name: String): String = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
}

/** The page, by what needs doing now. One pure function of the records and the day, so every app shows the same. */
class SubBoard private constructor(
    /** Late, failed, trial ending, still using it?. */
    val needs: List<SubRow>,
    /** Shown after [needs], under the same heading. */
    val cards: List<SubCardRow>,
    /** Today and the six days after it. */
    val soon: List<SubRow>,
    val later: List<SubRow>,
    /** Still usable first, then the ones that ended, newest first. */
    val cancelled: List<SubRow>,
    val totals: SubTotals,
) {
    val needsCount: Int get() = needs.size + cards.size
    val all: List<SubRow> get() = needs + soon + later + cancelled
    val isEmpty: Boolean get() = all.isEmpty()

    companion object {
        /** A trial shows under "Needs you" this many days before it ends, or as early as its own reminder. */
        const val TRIAL_DAYS = 3
        /** "Still using it?" comes this many days before a renewal, so that "no" still saves it. */
        const val ASK_DAYS = 3
        /** The same for plans of a year and longer. */
        const val ASK_DAYS_YEARLY = 30
        const val CARD_DAYS = 30
        private const val SOON_DAYS = 6

        fun build(data: SubData, prefs: SubPrefs, today: LocalDate, zone: TimeZone): SubBoard {
            val totals = SubTotals(data, prefs, today)
            val subs = data.subs.filter { !it.deleted }
            val rows = subs.map { row(it, data, totals, prefs, today, zone) }
            val (ended, running) = rows.partition { it.sub.cancelledOn != null }
            val (needs, rest) = running.partition { it.need != null }
            val until = Stamp.of(today.plus(SOON_DAYS, DateTimeUnit.DAY))
            val (soon, later) = rest.sortedWith(compareBy<SubRow> { it.due ?: Int.MAX_VALUE }.thenBy { it.sub.name.lowercase() }).partition { (it.due ?: Int.MAX_VALUE) <= until }
            val now = Stamp.of(today)
            val (usable, over) = ended.partition { (it.due ?: 0) > now }
            return SubBoard(
                needs = needs.sortedWith(compareBy<SubRow> { it.need }.thenBy { it.due ?: Int.MAX_VALUE }.thenBy { it.sub.name.lowercase() }),
                cards = cards(data, subs, today), soon = soon, later = later,
                cancelled = usable.sortedBy { it.due } + over.sortedByDescending { it.due ?: 0 },
                totals = totals,
            )
        }

        internal fun row(sub: Sub, data: SubData, totals: SubTotals, prefs: SubPrefs, today: LocalDate, zone: TimeZone): SubRow {
            val s = data.schedule(sub, today)
            val now = Stamp.of(today)
            val next = s.next()
            val open = s.open()
            val paidNow = s.on(now)?.takeIf { it.state == DueState.PAID }
            val failed = open.filter { it.state == DueState.FAILED }
            val late = open.filter { it.state == DueState.LATE }
            val need = when {
                sub.cancelledOn != null -> null
                late.isNotEmpty() -> SubNeed.LATE
                failed.isNotEmpty() -> SubNeed.FAILED
                s.trial -> SubNeed.TRIAL.takeIf { asksTrial(sub, prefs, today) }
                asks(sub, next, prefs, today, zone) -> SubNeed.ASK
                else -> null
            }
            // What the row is about: what is open, what was paid today, else the next date.
            val about = late.firstOrNull() ?: failed.firstOrNull() ?: paidNow?.takeIf { need == null } ?: next
            val cancelled = sub.cancelledOn
            val usable = sub.usableUntil ?: cancelled
            val line = when {
                cancelled != null -> if (usable!! > now) "Usable until ${SubText.weekday(usable, today)}" else "Ended ${SubText.day(usable, today)}"
                late.size > 1 -> "${late.size} late"
                late.isNotEmpty() -> SubText.late(-(SubText.daysTo(late.first().due, today) ?: 0))
                failed.isNotEmpty() -> "Charge failed ${SubText.weekday(failed.first().due, today)}"
                s.trial -> "Free until ${SubText.weekday(sub.trialEnds ?: now, today)}"
                need == SubNeed.ASK -> "Still using it?"
                about == null -> "No date"
                about.state == DueState.PAID -> "Paid today"
                else -> SubText.near(about.due, today)
            }
            val plan = s.plan
            val price = about?.price ?: plan?.price ?: Money(0, Currencies.HOME)
            val people = data.people(sub)
            val part = if (people.isEmpty()) null else (about?.plan ?: plan)?.let { p -> Money(SubShare.of(p.amount, people).ownOf(price.amount, p.amount), price.currency).text }
            return SubRow(
                sub = sub, need = need, line = line, due = if (cancelled != null) usable else about?.due,
                sign = when {
                    about?.state == DueState.PAID -> SubSign.CHECK
                    about?.state == DueState.FAILED || (about?.plan ?: plan)?.byHand == true -> SubSign.RING
                    else -> SubSign.REPEAT
                },
                price = price, homeText = totals.home(price), partText = part, plan = plan, trial = s.trial,
            )
        }

        private fun asksTrial(sub: Sub, prefs: SubPrefs, today: LocalDate): Boolean {
            if (sub.keptOn != null) return false
            val lead = (sub.trialRemind ?: prefs.trialRemind).let(NotificationPlanner::parseCountdownReminder)?.first ?: 0
            return (SubText.daysTo(sub.trialEnds ?: return false, today) ?: return false) <= maxOf(TRIAL_DAYS, lead)
        }

        /** Time is up since it was added or last kept, and the next date is near enough to still save it. */
        private fun asks(sub: Sub, next: SubDue?, prefs: SubPrefs, today: LocalDate, zone: TimeZone): Boolean {
            val months = (sub.askEvery ?: prefs.askEvery).takeIf { it > 0 } ?: return false
            val due = next?.takeIf { it.state == DueState.COMING }?.let { Stamp.date(it.due) } ?: return false
            val days = if (isYearly(next.plan)) ASK_DAYS_YEARLY else ASK_DAYS
            val away = due.toEpochDays() - today.toEpochDays()
            if (away !in 1..days) return false
            val kept = sub.keptOn?.let(Stamp::date)
            if (kept != null && due.toEpochDays() - kept.toEpochDays() <= days) return false // answered for this one
            val since = kept ?: Instant.fromEpochMilliseconds(sub.createdAt).toLocalDateTime(zone).date
            return since.plus(months, DateTimeUnit.MONTH) <= today
        }

        fun isYearly(p: SubPlan): Boolean = when (p.unit) {
            SubTerm.YEAR -> true
            SubTerm.MONTH -> p.every >= 12
            SubTerm.WEEK -> p.every >= 52
            else -> p.every >= 360
        }

        private fun cards(data: SubData, subs: List<Sub>, today: LocalDate): List<SubCardRow> = data.cards.filter { !it.deleted && !it.archived }.mapNotNull { card ->
            val last = lastDay(card.expires ?: return@mapNotNull null) ?: return@mapNotNull null
            val away = last.toEpochDays() - today.toEpochDays()
            val on = subs.filter { it.cardId == card.id && it.cancelledOn == null }.map { it.id }
            if (away > CARD_DAYS || on.isEmpty()) return@mapNotNull null
            SubCardRow(card, (if (away < 0) "Expired " else "Expires ") + SubText.day(Stamp.of(last), today), on)
        }.sortedBy { it.card.expires }

        /** The last day a card can be used, from its yyyyMM. */
        fun lastDay(month: Int): LocalDate? = Stamp.date(month * 100 + 1)?.let { LocalDate(it.year, it.month, Steps.monthLength(it.year, it.month.ordinal + 1)) }
    }
}

/** A price and the month it came in. */
data class SubPrice(val price: Money, /** "Mar 2024". */ val since: String, /** yyyyMMdd. */ val from: Int)

/** Someone who shares it. */
data class SubPersonRow(
    val person: SubPerson,
    /** Their part of one date. */
    val part: Money,
    /** What they haven't paid yet, one amount per currency; empty when they are up to date. */
    val owes: List<Money>,
    /** "Paid to 14 Jan", "Owes 130,000 ₫". */
    val line: String,
)

/** Everything the details show. */
class SubDetails private constructor(
    val row: SubRow,
    /** "260,000 ₫ · monthly". */
    val plan: String,
    /** The next date (yyyyMMdd) and how many days away it is. */
    val next: Int?,
    val nextDays: Int?,
    /** What it costs the owner in a month, spread. */
    val month: SubSum,
    /** Oldest first; an entry per price, not per term. */
    val prices: List<SubPrice>,
    /** Dates up to today and what was recorded ahead, newest first. */
    val payments: List<SubDue>,
    val people: List<SubPersonRow>,
    val card: PayCard?,
    /** "1 day before, 09:00"; null = no reminder. */
    val remind: String?,
) {
    companion object {
        fun of(data: SubData, prefs: SubPrefs, today: LocalDate, zone: TimeZone, id: String): SubDetails? {
            val sub = data.subs.firstOrNull { it.id == id && !it.deleted } ?: return null
            val s = data.schedule(sub, today)
            val totals = SubTotals(data, prefs, today)
            val row = SubBoard.row(sub, data, totals, prefs, today, zone)
            val next = s.next()?.due
            val prices = s.terms.filter { it.priced }.fold(emptyList<SubPrice>()) { list, t ->
                if (list.lastOrNull()?.price == t.plan.price) list else list + SubPrice(t.plan.price, SubText.month(t.from), t.from)
            }
            val past = s.past()
            val people = data.people(sub)
            val share = SubShare.of(s.plan?.amount ?: 0, people)
            return SubDetails(
                row = row, plan = s.plan?.let(SubText::plan) ?: "No price", next = next, nextDays = next?.let { SubText.daysTo(it, today) },
                month = totals.monthOf(sub, s), prices = prices, payments = (past + s.ahead()).sortedByDescending { it.due },
                people = people.sortedBy { com.vuhpquang.zentask.tasks.QuickAddParser.fold(it.name.lowercase()) }
                    .map { person(it, people, past, Money(share.parts[it.id] ?: 0, s.plan?.currency ?: Currencies.HOME), today, zone) },
                card = sub.cardId?.let { c -> data.cards.firstOrNull { it.id == c && !it.deleted } },
                remind = remind(sub, s, prefs),
            )
        }

        private fun person(p: SubPerson, people: List<SubPerson>, past: List<SubDue>, part: Money, today: LocalDate, zone: TimeZone): SubPersonRow {
            val until = p.paidUntil ?: Stamp.of(Instant.fromEpochMilliseconds(p.createdAt).toLocalDateTime(zone).date)
            val owes = past.filter { it.due > until && it.state != DueState.FAILED && it.state != DueState.SKIPPED }
                .map { Money(SubShare.of(it.plan.amount, people).personOf(p.id, it.price.amount, it.plan.amount), it.price.currency) }
                .groupBy { it.currency }.map { (c, list) -> Money(list.sumOf { it.amount }, c) }.filter { it.amount > 0 }
            val line = when {
                owes.isNotEmpty() -> "Owes " + owes.joinToString(" + ") { it.text }
                p.paidUntil == null -> "Owes nothing"
                else -> "Paid to " + SubText.day(until, today)
            }
            return SubPersonRow(p, part, owes, line)
        }

        private fun remind(sub: Sub, s: SubSchedule, prefs: SubPrefs): String? {
            if (sub.cancelledOn != null) return null
            if (s.trial) return if (prefs.trials) NotificationPlanner.countdownReminderTitle(sub.trialRemind ?: prefs.trialRemind) else null
            val plan = s.plan ?: return null
            val days = if (SubBoard.isYearly(plan)) prefs.renewalDaysYearly else prefs.renewalDays
            return if (days < 0) null else NotificationPlanner.countdownReminderTitle(NotificationPlanner.countdownReminder(days, prefs.renewalMinutes))
        }
    }
}
