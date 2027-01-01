package com.vuhpquang.zentask.android.ui

import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubPerson
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubPlan

/** What can be done to a subscription, each said with Undo. What the core refuses says why in words made for the screen. */
internal class SubOps(private val app: ZenApp, private val say: Say) {
    private val subs get() = app.core.subscriptions
    private val actions get() = subs.actions
    private fun name(id: String) = subs.sub(id)?.name.orEmpty()

    /** False when it was refused; that is said already. */
    fun run(work: () -> Unit): Boolean = try { work(); true } catch (e: IllegalArgumentException) { say.say(e.message.orEmpty(), null); false }

    private fun record(id: String, due: Int, says: String, work: () -> SubPayment?) {
        var before: SubPayment? = null
        if (run { before = work() }) say.say("${name(id)} $says") { run { actions.restore(id, due, before) } }
    }

    fun paid(id: String, due: Int) = record(id, due, "paid") { actions.paid(id, due) }
    fun skip(id: String, due: Int) = record(id, due, "skipped") { actions.skip(id, due) }
    fun failed(id: String, due: Int) = record(id, due, "charge failed") { actions.failed(id, due) }
    fun notPaid(id: String, due: Int) = record(id, due, "not paid") { actions.notPaid(id, due) }

    /** Put right in the dialog. Returns why not. */
    fun correct(id: String, due: Int, paidOn: Int, amount: Long?, cardId: String?): String? = refused {
        val before = actions.correct(id, due, paidOn, amount, cardId)
        say.say("${name(id)} paid") { run { actions.restore(id, due, before) } }
    }

    /** Every late one; Undo opens them all again. */
    fun paidAll(id: String) {
        val late = late(id)
        if (run { actions.paidAll(id) }) say.say("${name(id)} paid") { run { for (due in late.reversed()) actions.clear(id, due) } }
    }

    fun late(id: String): List<Int> = subs.schedule(id)?.open().orEmpty().filter { it.state == DueState.LATE }.map { it.due }

    fun keep(id: String) {
        var before: Int? = null
        if (run { before = actions.keep(id) }) say.say("${name(id)} kept") { actions.restoreKept(id, before) }
    }

    fun cancel(id: String, until: Int) {
        if (run { actions.cancel(id, until) }) say.say("${name(id)} cancelled") { actions.restoreCancelled(id) }
    }

    /** From its dialog. Returns why not. */
    fun renew(id: String, from: Int, plan: SubPlan): String? = refused {
        val before = actions.renew(id, from, plan)
        say.say("${name(id)} renewed") { actions.restoreRenewed(id, before) }
    }

    fun edit(id: String, change: (Sub) -> Sub) { subs.sub(id)?.let { old -> run { actions.update(old, change(old)) } } }

    fun setPrice(id: String, amount: Long?): String? = refused { actions.setPrice(id, amount, null) }

    fun personPaid(p: SubPerson, ahead: Int = 0) {
        if (run { actions.personPaid(p.id, ahead) }) say.say("${p.name} paid") {
            subs.details(p.subId)?.people?.firstOrNull { it.person.id == p.id }?.person?.let { now -> run { actions.updatePerson(now, now.name, now.part, p.paidUntil) } }
        }
    }

    fun moveCard(from: PayCard, to: PayCard) {
        var moved = emptyList<String>()
        if (run { moved = actions.moveCard(from.id, to.id) }) say.say("${moved.size} moved to ${to.name}") { actions.payWith(moved, from.id) }
    }

    companion object {
        /** Null when it worked, else why not. */
        fun refused(work: () -> Unit): String? = try { work(); null } catch (e: IllegalArgumentException) { e.message.orEmpty() }
    }
}
