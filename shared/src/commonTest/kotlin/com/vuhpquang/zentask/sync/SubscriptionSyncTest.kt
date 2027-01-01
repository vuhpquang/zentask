package com.vuhpquang.zentask.sync

import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.notify.NotificationPrefs
import com.vuhpquang.zentask.subs.Desk
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubPrefs
import com.vuhpquang.zentask.subs.day
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Two devices that changed the same subscription while apart, and apps that don't know subscriptions yet. */
class SubscriptionSyncTest {
    private val a = Desk(20270101)
    private val b = Desk(20270101)

    /** Both send what they have; the server would merge the same way, field by field. */
    private fun meet() {
        val fromA = a.store.pending(1000); val fromB = b.store.pending(1000)
        b.store.applyRemote(fromA.map { it.record }); a.store.applyRemote(fromB.map { it.record })
        a.store.markSynced(fromA); b.store.markSynced(fromB)
    }

    private fun both(stamp: Int) { a.goTo(stamp); b.goTo(stamp); b.now += 60_000 } // B is a minute later

    private fun same(id: String, from: Int = 20270101, to: Int = 20271231) {
        fun seen(d: Desk) = d.schedule(id).dates(day(from), day(to)).map { listOf(it.due, it.state, it.amount, it.paidOn) }
        assertEquals(seen(a), seen(b))
    }

    private fun shared(pays: String = SubTerm.HAND, counts: String = SubTerm.DUE, from: Int = 20270112): Sub {
        val s = a.add("Internet", 275_000, from, pays = pays, counts = counts)
        meet()
        return s
    }

    @Test
    fun paidOnBothIsOnePayment() {
        val s = shared()
        both(20270114)
        a.actions.paid(s.id, 20270112)
        b.actions.paid(s.id, 20270112)
        meet()
        assertEquals(1, a.store.list(EntityTypes.subPayment).size)
        same(s.id)
        assertEquals(20270212, b.row(s.id).due)
    }

    @Test
    fun paidOnBothRunsOnceFromTheLaterDay() {
        val s = shared(counts = SubTerm.PAID, from = 20270104)
        a.goTo(20270106); a.actions.paid(s.id, 20270104)
        b.goTo(20270108); b.actions.paid(s.id, 20270104)
        meet()
        both(20270109)
        same(s.id)
        assertEquals(20270208, a.row(s.id).due)
        assertEquals(2, a.store.list(EntityTypes.subTerm).size)
    }

    @Test
    fun paidAgainstFailedTheLaterPressWinsWhole() {
        val s = shared(pays = SubTerm.AUTO, from = 20270113)
        both(20270114)
        a.actions.paid(s.id, 20270113, 20270114, 392_500_000, null)
        b.actions.failed(s.id, 20270113)
        meet()
        same(s.id)
        val p = a.store.list(EntityTypes.subPayment).single()
        assertEquals(listOf<Any?>(SubPayment.FAILED, null, null), listOf(p.state, p.paidOn, p.amount), "no amount of the press that lost")
        // And it can still be put right.
        a.now = b.now + 1000
        a.actions.paid(s.id, 20270113)
        meet()
        assertEquals(DueState.PAID, b.schedule(s.id).dates(day(20270113), day(20270113)).single().state)
    }

    @Test
    fun takenBackAgainstPaid() {
        val s = shared()
        both(20270114)
        a.actions.paid(s.id, 20270112)
        meet()
        a.now += 1000
        a.actions.clear(s.id, 20270112) // earlier than B's press
        b.actions.paid(s.id, 20270112, 20270113, null, null)
        meet()
        same(s.id)
        assertEquals(DueState.PAID, a.schedule(s.id).dates(day(20270112), day(20270112)).single().state)
    }

    @Test
    fun twoPricesOnOneDayAndOnTwoDays() {
        val s = shared(pays = SubTerm.AUTO)
        both(20270201)
        val plan = a.schedule(s.id).plan!!
        a.actions.changePlan(s.id, plan.copy(amount = 300_000_000, every = 2), 20270212)
        b.actions.changePlan(s.id, plan.copy(amount = 310_000_000), 20270212)
        meet()
        same(s.id)
        val won = a.store.get(EntityTypes.subTerm, "term_${s.id}_20270212")!!
        assertEquals(310_000_000L to 1, won.amount to won.every, "one plan whole, not half of each")
        both(20270301)
        a.actions.changePlan(s.id, plan.copy(amount = 320_000_000), 20270312)
        b.actions.changePlan(s.id, plan.copy(amount = 330_000_000), 20270412)
        meet()
        same(s.id)
        assertEquals(listOf("275,000 ₫", "310,000 ₫", "320,000 ₫", "330,000 ₫"), b.center.details(s.id)!!.prices.map { it.text }, "both are true")
    }

    @Test
    fun offlineForThreeMonthsChangesNothingWhenItComesBack() {
        val s = shared(pays = SubTerm.AUTO)
        b.goTo(20270213)
        b.actions.failed(s.id, 20270212)
        b.goTo(20270216)
        b.actions.paid(s.id, 20270212)
        a.goTo(20270420); b.goTo(20270420)
        a.center.board()
        assertTrue(a.store.pending(10).isEmpty(), "looking writes nothing")
        meet()
        same(s.id)
        assertEquals(4, a.schedule(s.id).stamps4())
        assertEquals(1, a.store.list(EntityTypes.subPayment).size)
    }

    private fun com.vuhpquang.zentask.subs.SubSchedule.stamps4() = dates(day(20270101), day(20270420)).count { it.state == DueState.PAID }

    @Test
    fun aCurrencyPickedWhileApartGivesWayToTheOneThere() {
        val first = Desk(20270101, currency = null); val second = Desk(20270101, currency = null)
        first.center.pickCurrency("VND")
        assertEquals("VND", first.store.firsts().single().record.fields["value"]?.let { (it as JsonPrimitive).content })
        assertTrue(first.store.pending(10).isEmpty(), "held back until the server was heard")
        second.now += 60_000
        second.center.pickCurrency("USD")
        val s = second.add("Internet", 275_000, 20270112)
        // Another setting saved where nobody knows of the other pick yet must not take it away.
        second.center.setPrefs(SubPrefs(askEvery = 6))
        second.store.applyRemote(first.store.firsts().map { it.record })
        assertEquals("VND", second.center.currency())
        assertEquals("275,000 ₫", second.row(s.id).amountText, "the number stays")
        assertEquals(6, second.center.prefs().askEvery)
        assertTrue(second.store.firsts().isEmpty() && second.store.pending(10).none { it.record.id == SubPrefs.CURRENCY }, "nothing of it is ever sent")
        // From here on it is known, and a change is a change.
        second.center.setCurrency("USD")
        first.store.applyRemote(second.store.pending(10).map { it.record })
        assertEquals("USD", first.center.currency())
    }

    @Test
    fun cancelledHereAndMovedThereStayTogether() {
        val s = shared(pays = SubTerm.AUTO)
        both(20270114)
        a.actions.cancel(s.id, 20270301)
        b.actions.cancel(s.id, null)
        meet()
        for (d in listOf(a, b)) assertEquals(20270114 to 20270212, d.store.get(EntityTypes.sub, s.id)!!.let { it.cancelledOn to it.usableUntil })
    }

    @Test
    fun aRenewalTakenBackIsTakenBackEverywhere() {
        val s = shared(pays = SubTerm.AUTO)
        both(20270113)
        a.actions.changePlan(s.id, a.schedule(s.id).plan!!.copy(amount = 300_000_000), 20270512)
        a.actions.cancel(s.id, 20270212)
        meet()
        both(20270601)
        fun seen(d: Desk) = Triple(d.row(s.id).line, d.center.details(s.id)!!.prices.map { it.text to it.since }, d.schedule(s.id).dates(day(20270101), day(20271231)).map { it.due to it.amount })
        val before = seen(a)
        assertEquals(before, seen(b))
        // The renewal reached the other device before it was taken back.
        val undo = a.actions.renew(s.id, 20270610, null)
        meet()
        assertEquals(20270610, b.row(s.id).due)
        a.now += 5_000
        a.actions.restoreRenewed(s.id, undo)
        meet()
        for (d in listOf(a, b)) assertEquals(before, seen(d))
        // And when both travel together.
        a.now += 60_000
        a.actions.restoreRenewed(s.id, a.actions.renew(s.id, 20270620, null))
        meet()
        for (d in listOf(a, b)) assertEquals(before, seen(d))
        assertEquals(a.store.list(EntityTypes.subTerm).map { it.id }.toSet(), b.store.list(EntityTypes.subTerm).map { it.id }.toSet())
    }

    @Test
    fun anAppThatDoesNotKnowThemKeepsThemThroughEverythingItDoes() {
        // To an older app every subscription record is one of an unknown kind.
        val old = Desk(20270101).store
        val clock = Hlc(5, 0, "new").encode()
        val record = SyncRecord("somethingNewer", "x1", mapOf("id" to JsonPrimitive("x1"), "amount" to JsonPrimitive(260_000)), mapOf("id" to clock, "amount" to clock))
        old.applyRemote(listOf(record))
        old.put(EntityTypes.task, Task(id = "t", title = "its own work"))
        old.put(EntityTypes.preference, com.vuhpquang.zentask.model.Preference(id = NotificationPrefs.KEY, key = NotificationPrefs.KEY, value = NotificationPrefs(sound = false).encode()))
        old.markAllPending()
        old.resetForNewServer("another")
        assertEquals(record, old.rawRecord("somethingNewer", "x1"))
        assertTrue(old.pending(100).none { it.record.entity == "somethingNewer" }, "it never sends what it doesn't know")
    }

    @Test
    fun afterTheUpdateTheyAreAlreadyThere() {
        val s = a.add()
        a.center.setPrefs(SubPrefs(askEvery = 6))
        // The records came while the app was old: raw rows, the way sync stores them.
        b.store.applyRemote(a.store.pending(100).map { it.record })
        assertEquals("Netflix", b.row(s.id).sub.name)
        assertEquals(6, b.center.prefs().askEvery)
        assertNotNull(b.schedule(s.id).next())
    }
}
