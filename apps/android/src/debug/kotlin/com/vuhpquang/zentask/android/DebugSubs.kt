package com.vuhpquang.zentask.android

import android.content.Context
import android.util.Log
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubDraft
import com.vuhpquang.zentask.subs.SubPlan
import com.vuhpquang.zentask.tasks.PlannedReminder
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Made-up subscriptions in every state: late, failed, free until, still using it?, a card that expires, shared, cancelled, no amount. */
object DebugSubs {
    private const val DONG = 1000L

    /** Creates [draft] and moves its first date to [from], which may have gone by (the app itself only takes one still ahead). */
    private fun create(core: ZenTaskCore, draft: SubDraft, from: Int): String {
        val id = core.subscriptions.actions.create(draft).id
        val term = core.store.list(EntityTypes.subTerm).first { it.subId == id }
        if (from != term.from) { core.store.delete(EntityTypes.subTerm, term.id); core.store.put(EntityTypes.subTerm, term.copy(id = "term_${id}_$from", from = from)) }
        return id
    }

    fun seed(core: ZenTaskCore) {
        val subs = core.subscriptions
        if (subs.currency() == null) subs.setCurrency("VND")
        val today = Stamp.date(core.todayStamp())!!
        fun day(ahead: Int): Int = Stamp.of(today.plus(ahead, DateTimeUnit.DAY))
        fun months(back: Int, ahead: Int = 0): Int = Stamp.of(today.plus(ahead, DateTimeUnit.DAY).minus(back, DateTimeUnit.MONTH))
        val month = today.year * 100 + today.month.ordinal + 1
        val visa = subs.actions.addCard("Visa gold", "amber", month)
        val debit = subs.actions.addCard("Debit blue", "blue", month + 200)
        fun add(name: String, price: Int?, from: Int, every: Int = 1, unit: String = SubTerm.MONTH, hand: Boolean = false, trial: Int? = null, card: String? = null, people: List<String> = emptyList(), icon: String? = null, old: Boolean = true, late: Int = 0): String {
            val id = create(core, SubDraft(name, SubPlan(price?.let { it * DONG }, every, unit, pays = if (hand) SubTerm.HAND else SubTerm.AUTO), maxOf(from, day(0)), trial, card, icon, people = people), from)
            // Long enough ago to have a history; a young one isn't asked about.
            val since = if (old) 400 else 20
            core.store.put(EntityTypes.sub, core.store.get(EntityTypes.sub, id)!!.copy(createdAt = System.currentTimeMillis() - since * 86_400_000L, keptOn = if (old) day(-5) else null))
            subs.schedule(id)!!.open().filter { it.state == DueState.LATE }.dropLast(late).forEach { subs.actions.paid(id, it.due, it.due, null, card) }
            return id
        }
        add("Internet", 275_000, months(8, -2), hand = true, icon = "house", late = 1)
        val netflix = add("Netflix", 220_000, months(14), card = visa.id, people = listOf("Linh", "Minh"))
        subs.actions.setPrice(netflix, 260_000 * DONG, day(0))
        core.store.list(EntityTypes.subPerson).first { it.subId == netflix && it.name == "Linh" }.let { core.store.put(EntityTypes.subPerson, it.copy(paidUntil = months(3))) }
        val spotify = add("Spotify", 65_000, months(5, -1), card = visa.id)
        subs.actions.failed(spotify, months(0, -1))
        add("Notion", 240_000, day(2), trial = day(2), old = false)
        val duo = add("Duolingo", 89_000, months(6, 2), card = debit.id)
        core.store.put(EntityTypes.sub, core.store.get(EntityTypes.sub, duo)!!.copy(keptOn = null))
        add("iCloud+ 2 TB", 249_000, months(20, 4), card = visa.id)
        add("Mobile plan", null, months(11, 5), hand = true, card = debit.id)
        add("Gym", 600_000, months(2, 6), hand = true, every = 3)
        add("YouTube Premium", 79_000, months(9, 11), card = visa.id)
        add("Domain vuha.example", 320_000, months(24, 40), every = 1, unit = SubTerm.YEAR, card = debit.id)
        add("A rather long name for a magazine that comes every second week", 45_000, day(13), every = 2, unit = SubTerm.WEEK)
        val adobe = add("Adobe Photography", 290_000, months(7, 9), card = debit.id)
        subs.actions.cancel(adobe, day(9))
        val old = add("Old magazine", 50_000, months(13))
        subs.actions.cancel(old, day(0))
        core.store.put(EntityTypes.sub, core.store.get(EntityTypes.sub, old)!!.copy(cancelledOn = months(2), usableUntil = months(2)))
    }

    /** [count] more, for scrolling. */
    fun many(core: ZenTaskCore, count: Int) {
        val subs = core.subscriptions
        if (subs.currency() == null) subs.setCurrency("VND")
        val today: LocalDate = Stamp.date(core.todayStamp())!!
        subs.actions.together {
            for (i in 1..count) {
                val first = Stamp.of(today.plus(i % 31, DateTimeUnit.DAY).minus(if (i % 4 == 0) 0 else i % 20, DateTimeUnit.MONTH))
                create(core, SubDraft("Service $i", SubPlan(if (i % 9 == 0) null else (20 + i) * 1000 * DONG, pays = if (i % 4 == 0) SubTerm.HAND else SubTerm.AUTO), maxOf(first, Stamp.of(today))), first)
            }
        }
    }

    /** One notification of each kind, from what is there: with Paid, a trial, still using it?, several at once, a card, the month. */
    fun notify(context: Context, zen: ZenApp, onlyMonth: Boolean = false) {
        val planned = zen.core.subscriptions.reminders()
        Log.i("ZenTaskSeed", "${planned.size} notifications planned for subscriptions")
        if (!onlyMonth) for (r in planned.sortedBy { it.fireAt }.distinctBy { "${it.kind}|${it.buttons}|${it.subId.isEmpty()}" }) ReminderReceiver.fire(context, zen, Reminders.fireIntent(context, r))
        // This month's, whatever day it is; the next month's would be out of date at once.
        val stamp = zen.core.todayStamp()
        val s = zen.core.subscriptions.summary() ?: return
        ReminderReceiver.fire(context, zen, Reminders.fireIntent(context, PlannedReminder("zt.b.month.$stamp.0", "", s.title, 0, kind = PlannedReminder.KIND_SUB_SUMMARY, body = s.lines.joinToString("\n"), stamp = stamp)))
    }
}
