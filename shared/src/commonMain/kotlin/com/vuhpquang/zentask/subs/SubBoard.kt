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
import kotlinx.datetime.minus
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
    /** The whole charge, in thousandths and as text; null = no amount. */
    val amount: Long?,
    val amountText: String?,
    /** The owner's part, when someone shares it and it has an amount. */
    val partText: String?,
    val plan: SubPlan?,
    val trial: Boolean,
) {
    val iconId: String? get() = SubLook.icon(sub.iconId, sub.name)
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
    val expired: Boolean,
) {
    val tone: String get() = SubLook.tone(card.tone, card.name)
}

object SubLook {
    /** An icon id that says: the letter, and not the icon the name would give. */
    const val LETTER = "letter"

    /** The icon that was picked, else the one [SubServices] knows for the name; null = the letter. */
    fun icon(id: String?, name: String): String? = if (id == null) SubServices.of(name)?.iconId else HabitIcons.byId(id)?.id

    fun tone(tone: String?, name: String): String =
        tone?.takeIf { it in HabitIcons.TONES } ?: SubServices.of(name)?.tone ?: HabitIcons.TONES[name.trim().lowercase().fold(7) { h, c -> (h * 31 + c.code) and 0xFFFF } % HabitIcons.TONES.size]

    fun letter(name: String): String = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
}

/** The page, by what needs doing now. One pure function of the records and the day, so every app shows the same. */
class SubBoard private constructor(
    /** Null = not picked yet: the page shows that choice and nothing else, and everything below is empty. */
    val currency: String?,
    /** Late, failed, trial ending, still using it?. */
    val needs: List<SubRow>,
    /** Shown after [needs], under the same heading. */
    val cards: List<SubCardRow>,
    /** Today and the six days after it. */
    val soon: List<SubRow>,
    val later: List<SubRow>,
    /** Still usable first, then the ones that ended, newest first. */
    val cancelled: List<SubRow>,
    /** One small line ([SubTotals.line]); null until there is a currency. */
    val totals: SubTotals?,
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
            val currency = data.currency ?: return SubBoard(null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), null)
            val subs = data.subs.filter { !it.deleted }
            val rows = subs.map { row(it, data, currency, prefs, today, zone) }
            val (ended, running) = rows.partition { it.sub.cancelledOn != null }
            val (needs, rest) = running.partition { it.need != null }
            val until = Stamp.of(today.plus(SOON_DAYS, DateTimeUnit.DAY))
            val (soon, later) = rest.sortedWith(compareBy<SubRow> { it.due ?: Int.MAX_VALUE }.thenBy { it.sub.name.lowercase() }).partition { (it.due ?: Int.MAX_VALUE) <= until }
            val now = Stamp.of(today)
            val (usable, over) = ended.partition { (it.due ?: 0) > now }
            return SubBoard(
                currency = currency,
                needs = needs.sortedWith(compareBy<SubRow> { it.need }.thenBy { it.due ?: Int.MAX_VALUE }.thenBy { it.sub.name.lowercase() }),
                cards = cards(data, subs, today), soon = soon, later = later,
                cancelled = usable.sortedBy { it.due } + over.sortedByDescending { it.due ?: 0 },
                totals = SubTotals(data, currency, today),
            )
        }

        internal fun row(sub: Sub, data: SubData, currency: String, prefs: SubPrefs, today: LocalDate, zone: TimeZone): SubRow {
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
            val amount = if (about != null) about.amount else plan?.amount
            val people = data.people(sub)
            val part = if (people.isEmpty()) null else SubShare.of(amount, people, currency).own
            return SubRow(
                sub = sub, need = need, line = line, due = if (cancelled != null) usable else about?.due,
                sign = when {
                    about?.state == DueState.PAID -> SubSign.CHECK
                    about?.state == DueState.FAILED || (about?.plan ?: plan)?.byHand == true -> SubSign.RING
                    else -> SubSign.REPEAT
                },
                amount = amount, amountText = amount?.let { AmountText.show(it, currency) }, partText = part?.let { AmountText.show(it, currency) },
                plan = plan, trial = s.trial,
            )
        }

        private fun asksTrial(sub: Sub, prefs: SubPrefs, today: LocalDate): Boolean {
            if (sub.keptOn != null) return false
            val lead = (sub.trialRemind ?: prefs.trialRemind).let(NotificationPlanner::parseCountdownReminder)?.first ?: 0
            return (SubText.daysTo(sub.trialEnds ?: return false, today) ?: return false) <= maxOf(TRIAL_DAYS, lead)
        }

        private fun asks(sub: Sub, next: SubDue?, prefs: SubPrefs, today: LocalDate, zone: TimeZone): Boolean {
            val from = askDay(sub, next ?: return false, prefs, zone) ?: return false
            return next.state == DueState.COMING && today >= from && Stamp.of(today) < next.due
        }

        /**
         * From which day on "Still using it?" is asked before [next]: once the time is up since it was added or last kept, and
         * near enough to that date to still save it. Null = not before this one.
         */
        internal fun askDay(sub: Sub, next: SubDue, prefs: SubPrefs, zone: TimeZone): LocalDate? {
            val months = (sub.askEvery ?: prefs.askEvery).takeIf { it > 0 } ?: return null
            val due = Stamp.date(next.due) ?: return null
            val days = if (isYearly(next.plan)) ASK_DAYS_YEARLY else ASK_DAYS
            val kept = sub.keptOn?.let(Stamp::date)
            if (kept != null && due.toEpochDays() - kept.toEpochDays() <= days) return null // answered for this one
            val since = kept ?: Instant.fromEpochMilliseconds(sub.createdAt).toLocalDateTime(zone).date
            return maxOf(since.plus(months, DateTimeUnit.MONTH), due.minus(days, DateTimeUnit.DAY)).takeIf { it < due }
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
            SubCardRow(card, (if (away < 0) "Expired " else "Expires ") + SubText.day(Stamp.of(last), today), on, expired = away < 0)
        }.sortedBy { it.card.expires }

        /** The last day a card can be used, from its yyyyMM. */
        fun lastDay(month: Int): LocalDate? = Stamp.date(month * 100 + 1)?.let { LocalDate(it.year, it.month, Steps.monthLength(it.year, it.month.ordinal + 1)) }
    }
}

/** A price and the month it came in. */
data class SubPrice(
    /** Thousandths. */
    val amount: Long,
    /** "260,000 ₫". */
    val text: String,
    /** "Mar 2024"; "from 16 Jan" for one that is still ahead. */
    val since: String,
    /** yyyyMMdd. */
    val from: Int,
    val ahead: Boolean,
)

/** One date in the details: what became of it. */
data class SubPaymentRow(
    /** yyyyMMdd: what Paid, Failed, Skip and Undo are called with. */
    val due: Int,
    /** "Today", "14 Dec". */
    val day: String,
    val state: DueState,
    /** "Paid", "Paid 16 Jan" when that was another day, "Late", "Failed", "Skipped". */
    val line: String,
    /** What it cost, or what was really taken, in thousandths and as text; null = no amount. */
    val amount: Long?,
    val amountText: String?,
    val paidOn: Int?,
    /** The card recorded for it; null = the subscription's. */
    val cardId: String?,
)

/** Someone who shares it. */
data class SubPersonRow(
    val person: SubPerson,
    /** Their part of one date; null when there is no amount to share. */
    val partText: String?,
    /** They haven't paid for every date up to today. */
    val owes: Boolean,
    /** "Paid to 14 Jan", "Owes 130,000 ₫", without an amount "Owes 2 payments". */
    val line: String,
    /** The same in two parts: "Owes since Dec" or [line], and "130,000 ₫" or null. */
    val status: String,
    val owed: String?,
) {
    val letter: String get() = SubLook.letter(person.name)
    val tone: String get() = SubLook.tone(null, person.id)
}

/** A trial that still runs. */
data class SubTrial(
    /** yyyyMMdd. */
    val ends: Int,
    /** "Free until Sat 16 Jan". */
    val title: String,
    /** "2 days", "Tomorrow". */
    val left: String,
    /** How much of it is over, 0 to 1. */
    val part: Double,
    /** Nobody has answered it yet: Keep, Cancel…. */
    val asks: Boolean,
)

/** Everything the details show. */
class SubDetails private constructor(
    val row: SubRow,
    /** Under the name: "Every month, pays itself", "Every month, by hand", "Free trial", "Usable until Tue 2 Feb". */
    val subtitle: String,
    /** Late or failed: "2 days late, due Tue 12 Jan", "Charge failed Wed 13 Jan"; the date it is about is [SubRow.due]. */
    val open: String?,
    val trial: SubTrial?,
    /** "Renews Sun 14 Feb", "Due Tue 19 Jan", while one is late "Then Fri 12 Feb", during a trial "Then every month". */
    val nextText: String?,
    /** "in 31 days"; nothing during a trial. */
    val nextAway: String?,
    /** "260,000 ₫ · monthly", without an amount "monthly". */
    val plan: String,
    /** The next date (yyyyMMdd) and how many days away it is. */
    val next: Int?,
    val nextDays: Int?,
    /** What it costs the owner in a month, where that isn't simply the price: shared, or another period. */
    val monthText: String?,
    /** Oldest first; an entry per price, not per term. Empty without amounts. */
    val prices: List<SubPrice>,
    /** Dates up to today and what was recorded ahead, newest first. */
    val payments: List<SubPaymentRow>,
    val people: List<SubPersonRow>,
    val card: PayCard?,
    /** "1 day before, 9:00", "Every day until paid, 9:00", for a trial the day itself: "Fri 15 Jan, 9:00"; null = no reminder. */
    val remind: String?,
    /** How often "Still using it?" comes: "Every 3 months", "Never". */
    val asked: String,
    /** Where it is cancelled, and "netflix.com"; null = no page is known. */
    val cancelUrl: String?,
    val cancelHost: String?,
) {
    /** "Shared by 4", the owner counted; "Only me". */
    val shared: String get() = if (people.isEmpty()) "Only me" else "Shared by ${people.size + 1}"

    companion object {
        /** Null when there is no such subscription, and until a currency is picked. */
        fun of(data: SubData, prefs: SubPrefs, today: LocalDate, zone: TimeZone, id: String): SubDetails? {
            val currency = data.currency ?: return null
            val sub = data.subs.firstOrNull { it.id == id && !it.deleted } ?: return null
            val s = data.schedule(sub, today)
            val next = s.next()?.due
            val prices = s.terms.filter { it.priced && it.amount != null }.fold(emptyList<SubTerm>()) { list, t -> if (list.lastOrNull()?.amount == t.amount) list else list + t }
            val past = s.past()
            val people = data.people(sub)
            val parts = SubShare.of(s.plan?.amount, people, currency).parts
            val simple = people.isEmpty() && s.plan?.let { it.unit == SubTerm.MONTH && it.every == 1 } == true
            val row = SubBoard.row(sub, data, currency, prefs, today, zone)
            val late = s.open().filter { it.state == DueState.LATE }
            val trial = trial(sub, s, today, zone)
            val url = SubServices.cancelUrl(sub)
            return SubDetails(
                row = row,
                subtitle = when {
                    sub.cancelledOn != null -> row.line
                    trial != null -> "Free trial"
                    else -> s.plan?.let { "${SubText.every(it.every, it.unit)}, ${if (it.byHand) "by hand" else "pays itself"}" } ?: "No date"
                },
                open = when {
                    late.size > 1 -> "${late.size} late, since ${SubText.weekday(late.first().due, today)}"
                    late.isNotEmpty() -> "${row.line}, due ${SubText.weekday(late.first().due, today)}"
                    row.need == SubNeed.FAILED -> row.line
                    else -> null
                },
                trial = trial,
                nextText = when {
                    next == null -> null
                    trial != null -> "Then " + s.plan!!.let { SubText.every(it.every, it.unit) }.lowercase()
                    late.isNotEmpty() -> "Then ${SubText.weekday(next, today)}"
                    s.next()?.plan?.byHand == true -> "Due ${SubText.weekday(next, today)}"
                    else -> "Renews ${SubText.weekday(next, today)}"
                },
                nextAway = if (trial != null) null else next?.let { SubText.daysTo(it, today) }?.let(SubText::away),
                plan = s.plan?.let { SubText.plan(it, currency) }.orEmpty(),
                next = next, nextDays = next?.let { SubText.daysTo(it, today) },
                monthText = if (simple) null else SubTotals(data, currency, today).monthOf(sub, s)?.let { AmountText.show(it, currency) },
                prices = prices.map { p ->
                    val ahead = p.from > Stamp.of(today)
                    SubPrice(p.amount!!, AmountText.show(p.amount, currency), if (ahead) "from ${SubText.day(p.from, today)}" else SubText.month(p.from), p.from, ahead)
                },
                payments = (past + s.ahead()).sortedByDescending { it.due }.map { payment(it, currency, today) },
                people = people.sortedBy { com.vuhpquang.zentask.tasks.QuickAddParser.fold(it.name.lowercase()) }.map { person(it, people, past, parts[it.id], currency, today, zone) },
                card = sub.cardId?.let { c -> data.cards.firstOrNull { it.id == c && !it.deleted } },
                remind = remind(sub, s, prefs, late.isNotEmpty(), today), asked = SubText.asked(sub.askEvery ?: prefs.askEvery),
                cancelUrl = url, cancelHost = url?.let(SubServices::host),
            )
        }

        private fun trial(sub: Sub, s: SubSchedule, today: LocalDate, zone: TimeZone): SubTrial? {
            if (!s.trial) return null
            val ends = sub.trialEnds?.let(Stamp::date) ?: return null
            val began = minOf(Instant.fromEpochMilliseconds(sub.createdAt).toLocalDateTime(zone).date, today)
            val left = (ends.toEpochDays() - today.toEpochDays()).toInt()
            val all = ends.toEpochDays() - began.toEpochDays()
            return SubTrial(
                ends = Stamp.of(ends), title = "Free until ${SubText.weekday(Stamp.of(ends), today)}", left = if (left == 1) "Tomorrow" else "$left days",
                part = (1 - left.toDouble() / all).coerceIn(0.0, 1.0), asks = sub.keptOn == null,
            )
        }

        private fun payment(d: SubDue, currency: String, today: LocalDate) = SubPaymentRow(
            due = d.due, day = if (d.due == Stamp.of(today)) "Today" else SubText.day(d.due, today), state = d.state,
            line = when (d.state) {
                DueState.PAID -> if (d.paidOn == null || d.paidOn == d.due) "Paid" else "Paid ${SubText.day(d.paidOn, today)}"
                DueState.FAILED -> "Failed"
                DueState.SKIPPED -> "Skipped"
                DueState.LATE -> "Late"
                DueState.DUE -> "Today"
                DueState.COMING -> SubText.near(d.due, today)
            },
            amount = d.amount, amountText = d.amount?.let { AmountText.show(it, currency) }, paidOn = d.paidOn, cardId = d.cardId,
        )

        private fun person(p: SubPerson, people: List<SubPerson>, past: List<SubDue>, part: Long?, currency: String, today: LocalDate, zone: TimeZone): SubPersonRow {
            val until = p.paidUntil ?: Stamp.of(Instant.fromEpochMilliseconds(p.createdAt).toLocalDateTime(zone).date)
            // A part of nothing is nothing to owe.
            val dates = past.filter { it.due > until && it.state != DueState.FAILED && it.state != DueState.SKIPPED }
                .map { it.due to SubShare.of(it.amount, people, currency).parts[p.id] }.filter { it.second != 0L }
            val open = dates.map { it.second }
            val owed = if (open.isEmpty() || null in open) null else AmountText.show(open.sumOf { it ?: 0 }, currency)
            val line = when {
                open.isEmpty() -> if (p.paidUntil == null) "Owes nothing" else "Paid to " + SubText.day(until, today)
                null in open -> if (open.size == 1) "Owes 1 payment" else "Owes ${open.size} payments"
                else -> "Owes $owed"
            }
            return SubPersonRow(
                p, part?.let { AmountText.show(it, currency) }, open.isNotEmpty(), line,
                status = if (open.isEmpty()) line else "Owes since ${SubText.since(dates.first().first, today)}", owed = owed,
            )
        }

        private fun remind(sub: Sub, s: SubSchedule, prefs: SubPrefs, late: Boolean, today: LocalDate): String? {
            if (sub.cancelledOn != null) return null
            val ends = sub.trialEnds?.let(Stamp::date)
            if (s.trial && ends != null) {
                val (days, minutes) = (sub.trialRemind ?: prefs.trialRemind).let(NotificationPlanner::parseCountdownReminder)?.takeIf { prefs.trials } ?: return null
                return "${SubText.weekday(Stamp.of(ends.minus(days, DateTimeUnit.DAY)), today)}, ${SubText.clock(minutes)}"
            }
            if (late && prefs.dailyUntilPaid) return "Every day until paid, ${SubText.clock(prefs.renewalMinutes)}"
            val plan = s.plan ?: return null
            val days = if (SubBoard.isYearly(plan)) prefs.renewalDaysYearly else prefs.renewalDays
            return when {
                days >= 0 -> "${SubText.lead(days)}, ${SubText.clock(prefs.renewalMinutes)}"
                plan.byHand -> "${SubText.lead(0)}, ${SubText.clock(prefs.renewalMinutes)}"
                else -> null
            }
        }
    }
}
