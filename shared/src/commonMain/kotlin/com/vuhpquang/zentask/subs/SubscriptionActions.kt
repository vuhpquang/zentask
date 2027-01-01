package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Entity
import com.vuhpquang.zentask.model.EntityType
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubPerson
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.store.ZenStore
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A subscription about to be added. [from] is its next date (yyyyMMdd), today or later. */
data class SubDraft(
    val name: String,
    val plan: SubPlan,
    val from: Int,
    /** Free until this day, which is then the first date. */
    val trialEnds: Int? = null,
    val cardId: String? = null,
    val iconId: String? = null,
    val tone: String? = null,
    val note: String = "",
    val cancelUrl: String? = null,
    /** The others who share it, by name, in equal parts. */
    val people: List<String> = emptyList(),
)

/** What the editor shows and gives back to [SubscriptionActions.save]. */
data class SubFields(
    val sub: Sub,
    /** From the next date on. */
    val plan: SubPlan,
    /** yyyyMMdd; null while none is known, and for a cancelled one. */
    val next: Int?,
    /** [next] is the day it stops being free. */
    val trial: Boolean,
)

/** What [SubscriptionActions.renew] changed, as it was before; only for [SubscriptionActions.restoreRenewed]. */
class SubRenewal internal constructor(
    internal val sub: Sub,
    /** The terms it took away or wrote over. */
    internal val terms: List<SubTerm>,
    /** Ids of the ones it added. */
    internal val added: List<String>,
)

/**
 * What can be done to a subscription, for both apps and MCP. Everything is checked before the first write, and what can't
 * be is refused with an [IllegalArgumentException] whose message can be shown as it is (Swift: `try`). Each action is one
 * transaction.
 */
class SubscriptionActions(
    private val store: ZenStore,
    private val wall: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private fun today(): LocalDate = Instant.fromEpochMilliseconds(wall()).toLocalDateTime(zone()).date
    private fun now(): Int = Stamp.of(today())

    /** Several actions that happen together or not at all. */
    fun <T> together(block: () -> T): T = store.inTransaction { block() }

    // ---- The subscription ----

    /** The one thing that waits for a currency: with none picked there is nothing to do the rest to. */
    @Throws(Exception::class)
    fun create(draft: SubDraft): Sub {
        require(store.subCurrency() != null) { NO_CURRENCY }
        val name = name(draft.name)
        val first = draft.trialEnds ?: draft.from
        ahead(first)
        val plan = checked(draft.plan, first, null)
        val people = draft.people.map { name(it) }
        val sub = Sub(
            id = Uuid.random().toString(), createdAt = wall(), name = name, iconId = icon(draft.iconId), tone = tone(draft.tone), note = text(draft.note),
            cancelUrl = link(draft.cancelUrl), cardId = draft.cardId, trialEnds = draft.trialEnds,
            sortOrder = (store.list(EntityTypes.sub).maxOfOrNull { it.sortOrder } ?: 0) + (1L shl 32),
        )
        store.inTransaction {
            store.put(EntityTypes.sub, sub)
            term(termId(sub.id, first), sub.id, first, plan)
            for (p in people) addPerson(sub.id, p, null)
        }
        return store.get(EntityTypes.sub, sub.id) ?: sub
    }

    /** What can be edited of [id] now. Null when it isn't there or its dates haven't arrived yet. */
    fun fields(id: String): SubFields? {
        val s = store.get(EntityTypes.sub, id)?.takeIf { !it.deleted }?.let { schedule(id) } ?: return null
        return SubFields(s.sub, s.plan ?: return null, if (s.sub.cancelledOn != null) null else s.next()?.due, s.trial)
    }

    /** The editor's Save: all of it or nothing. A new price, plan or date counts from the next date on; what was before stays. */
    @Throws(Exception::class)
    fun save(original: SubFields, edited: SubFields) {
        val id = original.sub.id
        store.inTransaction {
            update(original.sub, edited.sub)
            if (original.sub.cancelledOn != null) return@inTransaction
            if (edited.plan.amount != original.plan.amount) setPrice(id, edited.plan.amount, null)
            val plan = edited.plan.copy(amount = original.plan.amount)
            val to = edited.next?.takeIf { it != original.next }
            if (to != null && original.trial) moveTrial(id, to)
            if (to != null && !original.trial) moveNext(id, edited.plan, to)
            else if (plan != original.plan) changePlan(id, edited.plan, to ?: original.next ?: throw IllegalArgumentException("Say when it was paid first: the next date isn't known"))
        }
    }

    /** Saves an edit made from [original]: name, icon, tone, note, cancel page, card, its own reminder and question, order. */
    @Throws(Exception::class)
    fun update(original: Sub, edited: Sub) {
        val clean = original.copy(
            name = name(edited.name), iconId = icon(edited.iconId), tone = tone(edited.tone), note = text(edited.note), cancelUrl = link(edited.cancelUrl),
            cardId = edited.cardId, trialRemind = edited.trialRemind?.let { reminder(it) },
            askEvery = edited.askEvery?.also { require(it in 0..60) { "Ask every 0 to 60 months" } }, sortOrder = edited.sortOrder,
        )
        live(original.id)
        store.put(EntityTypes.sub, clean, base = original)
    }

    /** Gone for good, with its prices, payments and the people on it. */
    fun delete(id: String) {
        store.inTransaction {
            remove(EntityTypes.subTerm, id)
            remove(EntityTypes.subPayment, id)
            remove(EntityTypes.subPerson, id)
            store.delete(EntityTypes.sub, id)
        }
    }

    private fun <T : Entity> remove(type: EntityType<T>, subId: String) = store.idsWhere(type, "subId", subId).forEach { store.delete(type, it) }

    // ---- Payments ----

    /** Paid as planned. Returns what was recorded before, for [restore] (Undo). */
    @Throws(Exception::class)
    fun paid(id: String, due: Int): SubPayment? = paid(id, due, null, null, null)

    /**
     * Paid, with what is known about it. What is null stays as it was recorded; recorded for the first time it is the plan's
     * price (if it has one) and today, or the date itself for one that pays itself. Returns what was recorded before.
     */
    @Throws(Exception::class)
    fun paid(id: String, due: Int, paidOn: Int?, amount: Long?, cardId: String?): SubPayment? {
        val s = schedule(id)
        val date = date(s, due)
        val before = payment(id, due)
        val was = before?.takeIf { it.state == SubPayment.PAID }
        val auto = !date.plan.byHand
        val on = paidOn ?: was?.paidOn ?: if (auto && due <= now() && before?.state != SubPayment.FAILED) due else now()
        pay(s, date, was, on, amount ?: was?.amount ?: date.plan.amount, cardId ?: was?.cardId)
        return before
    }

    /** A payment put right: paid on [paidOn], exactly as given. [amount] null = as planned, [cardId] null = the usual one. Returns what was recorded before. */
    @Throws(Exception::class)
    fun correct(id: String, due: Int, paidOn: Int, amount: Long?, cardId: String?): SubPayment? {
        val s = schedule(id)
        val before = payment(id, due)
        pay(s, date(s, due), before?.takeIf { it.state == SubPayment.PAID }, paidOn, amount, cardId)
        return before
    }

    private fun pay(s: SubSchedule, date: SubDue, was: SubPayment?, on: Int, amount: Long?, cardId: String?) {
        require(Stamp.date(on) != null) { "That isn't a date" }
        require(on <= now()) { "The day it was paid can't be in the future" }
        price(amount)
        val id = s.sub.id
        store.inTransaction {
            record(SubPayment(id = paymentId(id, date.due), subId = id, due = date.due, state = SubPayment.PAID, paidOn = on, amount = amount, cardId = cardId))
            if (date.plan.byHand && date.plan.counts == SubTerm.PAID) startAgain(s, date, was, on)
        }
    }

    /**
     * Counts from the day it was paid: the next term starts one period after [on]. Paid early it counts from the due day, so
     * nobody loses the days they had left.
     */
    private fun startAgain(s: SubSchedule, date: SubDue, was: SubPayment?, on: Int) {
        val id = "term_${s.sub.id}_p${date.due}"
        val there = store.get(EntityTypes.subTerm, id)?.takeIf { !it.deleted }
        fun after(paidOn: Int): LocalDate? = Stamp.date(maxOf(paidOn, date.due))?.let { Steps.after(it, date.plan) }
        val next = after(on) ?: return
        val from = Stamp.of(next)
        val day = maxOf(on, date.due) % 100
        if (was == null) {
            val later = store.idsWhere(EntityTypes.subPayment, "subId", s.sub.id).mapNotNull { store.get(EntityTypes.subPayment, it) }.any { it.due > date.due && it.state != SubPayment.NONE }
            if (there == null || !later) term(id, s.sub.id, from, date.plan.copy(day = Steps.dayOfMonth(next, day)))
            return
        }
        // Put right afterwards: it moves with the payment, unless the next one was paid already or someone moved it.
        val expected = after(was.paidOn ?: date.due)?.let(Stamp::of)
        val settled = payment(s.sub.id, there?.from ?: return)?.state ?: SubPayment.NONE
        if (there.from == expected && settled == SubPayment.NONE) term(id, s.sub.id, from, there.plan.copy(day = Steps.dayOfMonth(next, day)))
    }

    /** Every late one, as planned. */
    @Throws(Exception::class)
    fun paidAll(id: String) {
        // One at a time: paying one can move the next.
        repeat(MAX_LATE) { paid(id, schedule(id).open().firstOrNull { it.state == DueState.LATE }?.due ?: return) }
    }

    /** The charge didn't go through: it needs the owner until it is paid or skipped. Returns what was recorded before. */
    @Throws(Exception::class)
    fun failed(id: String, due: Int): SubPayment? {
        require(due <= now()) { "That date is still ahead" }
        return state(id, due, SubPayment.FAILED)
    }

    /** This date costs nothing. Returns what was recorded before. */
    @Throws(Exception::class)
    fun skip(id: String, due: Int): SubPayment? = state(id, due, SubPayment.SKIPPED)

    /**
     * "Not paid", on a check: by hand, or paid ahead of its day, it is open again; for one that pays itself on its day nothing
     * was taken. Returns what was recorded before.
     */
    @Throws(Exception::class)
    fun notPaid(id: String, due: Int): SubPayment? = if (date(schedule(id), due).plan.byHand || due > now()) clear(id, due) else skip(id, due)

    /** Takes back what was recorded: by hand it is open again, one that pays itself counts as paid on its day. */
    @Throws(Exception::class)
    fun clear(id: String, due: Int): SubPayment? = payment(id, due)?.also { if (it.state != SubPayment.NONE) state(id, due, SubPayment.NONE) }

    /** Undo: back to what [paid], [correct], [failed], [skip] or [clear] returned. */
    @Throws(Exception::class)
    fun restore(id: String, due: Int, before: SubPayment?) {
        if (before == null || before.state == SubPayment.NONE) { clear(id, due); return }
        if (before.state == SubPayment.PAID) { correct(id, due, before.paidOn ?: due, before.amount, before.cardId); return }
        state(id, due, before.state)
    }

    private fun state(id: String, due: Int, state: Int): SubPayment? {
        date(schedule(id), due)
        val before = payment(id, due)
        record(SubPayment(id = paymentId(id, due), subId = id, due = due, state = state))
        return before
    }

    /** One press is one clock on everything it says, so a merge can't pair one device's state with another's amount. */
    private fun record(p: SubPayment) {
        val old = store.get(EntityTypes.subPayment, p.id)
        store.put(EntityTypes.subPayment, if (old == null) p.copy(createdAt = wall()) else old.copy(subId = p.subId, due = p.due, state = p.state, paidOn = p.paidOn, amount = p.amount, cardId = p.cardId, deleted = false), force = PAYMENT)
    }

    // ---- Price, plan, date ----

    /**
     * Only the price, null = none; the dates stay. It starts at the first date from [from] on, or at the next one. Where there
     * was none so far and no [from] is given, it is filled in for the dates that went by as well.
     */
    @Throws(Exception::class)
    fun setPrice(id: String, amount: Long?, from: Int?) {
        val s = schedule(id)
        val plan = s.plan ?: throw IllegalArgumentException(NO_DATES)
        require(s.sub.cancelledOn == null) { "It is cancelled: renew it first" }
        require(from == null || Stamp.date(from) != null) { "That isn't a date" }
        if (from != null || plan.amount != null) {
            val first = (if (from == null) s.next()?.due ?: s.open().lastOrNull()?.due else s.firstFrom(from)) ?: from ?: now()
            changePlan(id, (s.planAt(first) ?: plan).copy(amount = amount), first)
        } else if (amount != null) {
            price(amount)
            store.inTransaction { for (t in s.terms) if (t.priced && t.amount == null) term(t.id, id, t.from, t.plan.copy(amount = amount)) }
        }
    }

    /** A new price or period from [from] on. What was before stays as it was. */
    @Throws(Exception::class)
    fun changePlan(id: String, plan: SubPlan, from: Int) {
        val s = schedule(id)
        require(Stamp.date(from) != null) { "That isn't a date" }
        val first = s.terms.firstOrNull { it.priced }?.from
        require(first == null || from >= first) { "It started on ${first?.let { SubText.day(it, today()) }}: pick that date or a later one" }
        val before = s.terms.lastOrNull { it.priced && it.from <= from }
        val clean = checked(plan, from, before?.day)
        val there = s.terms.firstOrNull { it.from == from }
        term(there?.id ?: termId(id, from), id, from, clean)
    }

    /** Takes back a price or plan set for [from]. The only one there is stays. */
    @Throws(Exception::class)
    fun removePlan(id: String, from: Int) {
        val s = schedule(id)
        if (s.terms.count { it.priced } > 1) s.terms.firstOrNull { it.from == from }?.let { store.delete(EntityTypes.subTerm, it.id) }
    }

    /** The next date is [to] instead, and the ones after it count from there. */
    @Throws(Exception::class)
    fun moveNext(id: String, plan: SubPlan, to: Int) {
        ahead(to)
        val clean = checked(plan, to, schedule(id).terms.lastOrNull { it.priced }?.day)
        store.inTransaction { move(id, clean, to) }
    }

    private fun move(id: String, plan: SubPlan, to: Int) {
        val s = schedule(id)
        val next = s.next()?.due
        // What was planned to start before then goes; the one that starts on the next date moves.
        val gone = s.terms.filter { t -> (t.from > now() || t.from == next) && t.from <= maxOf(next ?: to, to) }
        val moves = gone.firstOrNull { it.from == next && it.startedBy != null }
        for (t in gone) if (t.id != moves?.id && t.from != to) store.delete(EntityTypes.subTerm, t.id)
        term(moves?.id ?: termId(id, to), id, to, plan)
        // An earlier term that still has dates before [to] is paused.
        schedule(id).next()?.due?.takeIf { it < to }?.let { pause(id, it) }
    }

    private fun pause(id: String, from: Int) = term(termId(id, from), id, from, SubPlan(unit = SubTerm.NONE))

    // ---- Trial, keep, cancel, renew ----

    /** The trial ends on [to]; the first charge is that day. */
    @Throws(Exception::class)
    fun moveTrial(id: String, to: Int) {
        val s = schedule(id)
        require(s.trial) { "It isn't free any more" }
        ahead(to)
        val plan = checked(s.plan ?: throw IllegalArgumentException(NO_DATES), to, null)
        store.inTransaction {
            move(id, plan, to)
            store.update(EntityTypes.sub, id) { it.copy(trialEnds = to) }
        }
    }

    /** The answer to "Still using it?" and to a trial about to end. Returns when that was answered before, for [restoreKept]. */
    @Throws(Exception::class)
    fun keep(id: String): Int? {
        val before = live(id).keptOn
        val now = now()
        store.update(EntityTypes.sub, id) { it.copy(keptOn = now) }
        return before
    }

    /** Undo of [keep]: the question is open again. */
    fun restoreKept(id: String, before: Int?) {
        if (store.get(EntityTypes.sub, id)?.deleted == false) store.update(EntityTypes.sub, id) { it.copy(keptOn = before) }
    }

    /** "I cancelled it": no more dates. Usable until [until], or else until what would have been the next date. */
    @Throws(Exception::class)
    fun cancel(id: String, until: Int?) {
        val s = schedule(id)
        require(until == null || Stamp.date(until) != null) { "That isn't a date" }
        val now = now()
        val end = until ?: s.sub.usableUntil?.takeIf { s.sub.cancelledOn != null } ?: s.next()?.due ?: now
        store.update(EntityTypes.sub, id, CANCEL) { it.copy(cancelledOn = it.cancelledOn ?: now, usableUntil = end) }
    }

    /** Undo of [cancel]: it runs on as if nothing had been said. */
    fun restoreCancelled(id: String) {
        if (store.get(EntityTypes.sub, id)?.deleted == false) store.update(EntityTypes.sub, id, CANCEL) { it.copy(cancelledOn = null, usableUntil = null) }
    }

    @Throws(Exception::class)
    fun usableUntil(id: String, day: Int) {
        require(schedule(id).sub.cancelledOn != null) { "It isn't cancelled" }
        cancel(id, day)
    }

    /** Runs again from [from], with [plan] or the one it had. The time in between has no dates. Returns what it was before, for [restoreRenewed] (Undo). */
    @Throws(Exception::class)
    fun renew(id: String, from: Int, plan: SubPlan?): SubRenewal {
        val s = schedule(id)
        val end = s.sub.cancelledOn
        require(end != null) { "It isn't cancelled" }
        ahead(from)
        val last = s.terms.lastOrNull { it.priced && it.from <= now() } ?: s.terms.firstOrNull { it.priced }
        val clean = checked(plan ?: last?.plan ?: throw IllegalArgumentException(NO_DATES), from, last?.day)
        val now = now()
        return store.inTransaction {
            val before = terms(id)
            for (t in s.terms) if (t.from > end && t.from != from) store.delete(EntityTypes.subTerm, t.id)
            schedule(id).dropped(from)?.let { pause(id, it) }
            term(termId(id, from), id, from, clean)
            store.update(EntityTypes.sub, id, CANCEL) { it.copy(cancelledOn = null, usableUntil = null, trialEnds = null, keptOn = now) }
            val after = terms(id).associateBy { it.id }
            SubRenewal(s.sub, before.filter { after[it.id] != it }, (after.keys - before.map { it.id }.toSet()).toList())
        }
    }

    /** Undo of [renew]: cancelled as it was, with the dates and prices it had. What was changed about it since then stays. */
    fun restoreRenewed(id: String, before: SubRenewal) {
        store.inTransaction {
            if (store.get(EntityTypes.sub, id)?.deleted != false) return@inTransaction
            for (t in before.added) store.delete(EntityTypes.subTerm, t)
            for (t in before.terms) term(t.id, id, t.from, t.plan)
            val was = before.sub
            store.update(EntityTypes.sub, id, CANCEL) { it.copy(cancelledOn = was.cancelledOn, usableUntil = was.usableUntil, trialEnds = was.trialEnds, keptOn = was.keptOn) }
        }
    }

    // ---- People ----

    /** [part] null = an equal share. They owe nothing for the time before. */
    @Throws(Exception::class)
    fun addPerson(subId: String, name: String, part: Long?): SubPerson {
        val s = schedule(subId)
        val p = SubPerson(id = Uuid.random().toString(), createdAt = wall(), subId = subId, name = name(name), part = part(part), paidUntil = s.past().lastOrNull()?.due)
        store.put(EntityTypes.subPerson, p)
        return p
    }

    @Throws(Exception::class)
    fun updatePerson(original: SubPerson, name: String, part: Long?, paidUntil: Int?) {
        require(paidUntil == null || Stamp.date(paidUntil) != null) { "That isn't a date" }
        val clean = original.copy(name = name(name), part = part(part), paidUntil = paidUntil)
        if (store.get(EntityTypes.subPerson, original.id)?.deleted == false) store.put(EntityTypes.subPerson, clean, base = original)
    }

    /** They paid everything up to today, and [monthsAhead] months more. Pressing twice changes nothing. */
    @Throws(Exception::class)
    fun personPaid(personId: String, monthsAhead: Int) {
        val p = store.get(EntityTypes.subPerson, personId)?.takeIf { !it.deleted } ?: throw IllegalArgumentException("No such person")
        require(monthsAhead in 0..24) { "Up to 24 months ahead" }
        val s = schedule(p.subId)
        val last = s.past().lastOrNull()?.due ?: s.sub.createdAt.let { Stamp.of(Instant.fromEpochMilliseconds(it).toLocalDateTime(zone()).date) }
        val from = Stamp.date(last) ?: today()
        val until = if (monthsAhead == 0) last else s.dates(from, from.plus(monthsAhead, DateTimeUnit.MONTH)).lastOrNull()?.due ?: last
        store.update(EntityTypes.subPerson, personId) { it.copy(paidUntil = maxOf(until, it.paidUntil ?: 0)) }
    }

    fun removePerson(personId: String) = store.delete(EntityTypes.subPerson, personId)

    // ---- Cards ----

    /** [expires] yyyyMM, null for a wallet or a bank. */
    @Throws(Exception::class)
    fun addCard(name: String, tone: String?, expires: Int?): PayCard {
        val c = PayCard(id = Uuid.random().toString(), createdAt = wall(), name = cardName(name), tone = tone(tone), expires = month(expires))
        store.put(EntityTypes.payCard, c)
        return c
    }

    @Throws(Exception::class)
    fun updateCard(original: PayCard, name: String, tone: String?, expires: Int?, archived: Boolean) {
        val clean = original.copy(name = cardName(name), tone = tone(tone), expires = month(expires), archived = archived)
        if (store.get(EntityTypes.payCard, original.id)?.deleted == false) store.put(EntityTypes.payCard, clean, base = original)
    }

    /** Everything running on [from] is paid with [to] from now on. Returns the ids of what moved, for [payWith] (Undo). */
    @Throws(Exception::class)
    fun moveCard(from: String, to: String): List<String> {
        require(store.get(EntityTypes.payCard, to)?.deleted == false) { "No such card" }
        return store.list(EntityTypes.sub).filter { it.cardId == from && it.cancelledOn == null }.map { it.id }.also { payWith(it, to) }
    }

    /** [ids] are paid with [cardId] from now on; null = nothing said. */
    fun payWith(ids: List<String>, cardId: String?) {
        store.inTransaction { for (id in ids) if (store.get(EntityTypes.sub, id)?.deleted == false) store.update(EntityTypes.sub, id) { it.copy(cardId = cardId) } }
    }

    fun deleteCard(id: String) {
        store.inTransaction {
            for (s in store.list(EntityTypes.sub)) if (s.cardId == id) store.update(EntityTypes.sub, s.id) { it.copy(cardId = null) }
            store.delete(EntityTypes.payCard, id)
        }
    }

    // ---- Reading ----

    private fun live(id: String): Sub = store.get(EntityTypes.sub, id)?.takeIf { !it.deleted } ?: throw IllegalArgumentException("No such subscription")

    private fun terms(id: String): List<SubTerm> = store.idsWhere(EntityTypes.subTerm, "subId", id).mapNotNull { store.get(EntityTypes.subTerm, it) }

    internal fun schedule(id: String): SubSchedule = SubSchedule(
        live(id),
        terms(id),
        store.idsWhere(EntityTypes.subPayment, "subId", id).mapNotNull { store.get(EntityTypes.subPayment, it) },
        today(),
    )

    private fun payment(id: String, due: Int): SubPayment? = store.get(EntityTypes.subPayment, paymentId(id, due))?.takeIf { !it.deleted }

    private fun date(s: SubSchedule, due: Int): SubDue =
        s.on(due) ?: s.planAt(due)?.takeIf { payment(s.sub.id, due) != null }?.let { SubDue(due, DueState.COMING, it.amount, it) }
            ?: throw IllegalArgumentException("${s.sub.name} has no payment on ${Stamp.date(due)?.let { SubText.day(due, today()) } ?: due}")

    // ---- Writing and checking ----

    private fun term(id: String, subId: String, from: Int, plan: SubPlan) {
        val old = store.get(EntityTypes.subTerm, id) ?: SubTerm(id = id, createdAt = wall())
        store.put(
            EntityTypes.subTerm,
            old.copy(subId = subId, from = from, amount = plan.amount, every = plan.every, unit = plan.unit, day = plan.day, pays = plan.pays, counts = plan.counts, deleted = false),
            force = TERM,
        )
    }

    private fun checked(plan: SubPlan, from: Int, dayBefore: Int?): SubPlan {
        price(plan.amount)
        require(plan.every in 1..999 && plan.unit in UNITS) { "How often? Every 1 to 999 days, weeks, months or years" }
        require(plan.pays == SubTerm.AUTO || plan.pays == SubTerm.HAND) { "It pays itself (auto) or is paid by hand (hand)" }
        val first = Stamp.date(from) ?: throw IllegalArgumentException("That isn't a date")
        val wanted = plan.day.takeIf { it in 1..31 } ?: dayBefore ?: 0
        return plan.copy(day = Steps.dayOfMonth(first, wanted), counts = if (plan.byHand && plan.counts == SubTerm.PAID) SubTerm.PAID else SubTerm.DUE)
    }

    private fun price(amount: Long?) {
        require(amount == null || amount > 0) { "A price is more than 0, or left empty" }
        require(amount == null || amount <= AmountText.MAX) { "That price is too large" }
    }

    private fun ahead(day: Int) {
        require(Stamp.date(day) != null) { "That isn't a date" }
        require(day >= now()) { "The next date is today or later" }
    }

    private fun name(text: String): String = text(text).replace(SPACES, " ").also { require(it.isNotEmpty()) { "It needs a name" } }
    private fun text(text: String): String = text.trim().also { require(!CardName.holdsNumber(it)) { CardName.REFUSED } }
    private fun cardName(text: String): String = name(text).also { require(!CardName.isNumber(it)) { "Use a name, not a number" } }
    private fun tone(tone: String?): String? = tone?.takeIf { it in HabitIcons.TONES }
    private fun icon(id: String?): String? = if (id == SubLook.LETTER) id else HabitIcons.byId(id)?.id
    private fun part(part: Long?): Long? = part?.also { require(it in 0..AmountText.MAX) { "That part is too large" } }
    private fun month(month: Int?): Int? = month?.also { require(Stamp.date(it * 100 + 1) != null) { "Give the month it expires as yyyyMM" } }

    private fun reminder(text: String): String = NotificationPlanner.parseCountdownReminder(text)?.let { (d, m) -> NotificationPlanner.countdownReminder(d, m) }
        ?: throw IllegalArgumentException("A reminder is \"<days before>@HH:mm\"")

    private fun link(url: String?): String? = url?.let(::text)?.takeIf { it.isNotEmpty() }?.also {
        require(SubServices.link(it) != null) { "The cancel page is a link like https://netflix.com/cancelplan" }
    }

    companion object {
        /** Why nothing can be added yet. */
        const val NO_CURRENCY = "Pick a currency first, on the Subscriptions page"
        private const val NO_DATES = "It has no dates yet"
        private const val MAX_LATE = 1000
        private val SPACES = Regex("""\s+""")
        // Written together, so a merge keeps one device's whole answer.
        private val PAYMENT = setOf("state", "paidOn", "amount", "cardId", "deleted")
        private val TERM = setOf("from", "amount", "every", "unit", "day", "pays", "counts", "deleted")
        private val CANCEL = setOf("cancelledOn", "usableUntil")

        private fun termId(subId: String, from: Int) = "term_${subId}_$from"
        internal fun paymentId(subId: String, due: Int) = "pay_${subId}_$due"
    }
}
