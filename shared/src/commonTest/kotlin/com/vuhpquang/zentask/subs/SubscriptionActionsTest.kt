package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubTerm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubscriptionActionsTest {
    private val d = Desk(20270101)

    @Test
    fun creatingStartsAtTheNextDateAndInventsNothing() {
        val s = d.add()
        assertEquals("term_${s.id}_20270114", d.store.list(EntityTypes.subTerm).single().id)
        assertEquals(emptyList(), d.schedule(s.id).stamps(20200101, 20270113))
        assertEquals("Thu 14 Jan", d.row(s.id).line)
        d.goTo(20270401)
        assertEquals(3, d.schedule(s.id).stamps(20270101, 20270401).size)
        assertTrue(d.store.list(EntityTypes.subPayment).isEmpty(), "what pays itself is never stored")
    }

    @Test
    fun whatIsRefused() {
        fun refused(part: String, block: () -> Unit) = assertTrue(part in assertFailsWith<IllegalArgumentException> { block() }.message!!, part)
        refused("name") { d.add(name = "  ") }
        refused("price") { d.add(amount = 0) }
        refused("price") { d.add(amount = 10_000_000_000) }
        refused("currency") { d.center.setCurrency("dollar") }
        refused("often") { d.add(every = 0) }
        refused("often") { d.add(unit = "moon") }
        refused("date") { d.add(from = 20270231) }
        refused("card number") { d.add(name = "Netflix 4111 1111 1111 1111") }
        refused("name, not a number") { d.actions.addCard("Visa 4111", null, null) }
        refused("name, not a number") { d.actions.addCard("Visa 41-11", null, null) }
        refused("month") { d.actions.addCard("Visa gold", null, 202713) }
        val s = d.add()
        refused("https") { d.actions.update(s, s.copy(cancelUrl = "http://netflix.com/cancel")) }
        refused("https") { d.actions.update(s, s.copy(cancelUrl = "javascript:alert(1)")) }
        refused("card number") { d.actions.update(s, s.copy(note = "pays with 5500-0000-0000-0004")) }
        assertEquals(1, d.store.list(EntityTypes.sub).size)
        assertTrue(d.store.list(EntityTypes.payCard).isEmpty())
        d.actions.addCard("Visa gold 365", "gold", 202808)
        d.actions.update(s, s.copy(name = "Office 365 ", note = "customer 0901 234 567", cancelUrl = " https://example.com/cancel "))
        assertEquals(listOf<String?>("Office 365", "https://example.com/cancel"), d.store.get(EntityTypes.sub, s.id)!!.let { listOf(it.name, it.cancelUrl) })
    }

    /** The editor: what it shows, and one Save for name, price, plan and date. */
    @Test
    fun theEditorSavesAllOfItOrNothing() {
        val s = d.add("Gym", null, 20270120, pays = SubTerm.HAND)
        val f = d.actions.fields(s.id)!!
        assertEquals(listOf<Any?>(null, 20270120, false), listOf(f.plan.amount, f.next, f.trial))
        d.actions.save(f, f)
        assertEquals(1, d.store.list(EntityTypes.subTerm).size, "nothing changed, nothing written")
        d.actions.save(f, f.copy(sub = f.sub.copy(name = "Gym, District 3"), plan = f.plan.copy(amount = 450_000_000, every = 4, unit = SubTerm.WEEK), next = 20270122))
        assertEquals(listOf("Gym, District 3", "Fri 22 Jan", "450,000 ₫"), d.row(s.id).let { listOf(it.sub.name, it.line, it.amountText) })
        assertEquals(listOf(20270122, 20270219), d.schedule(s.id).stamps(20270101, 20270228))
        // Only the period, from the next date on.
        val g = d.actions.fields(s.id)!!
        d.actions.save(g, g.copy(plan = g.plan.copy(every = 1, unit = SubTerm.MONTH)))
        assertEquals(listOf(20270122, 20270222), d.schedule(s.id).stamps(20270101, 20270228))
        // A date that can't be takes the new name back too.
        val h = d.actions.fields(s.id)!!
        assertFailsWith<IllegalArgumentException> { d.actions.save(h, h.copy(sub = h.sub.copy(name = "Pool"), next = 20261231)) }
        assertEquals("Gym, District 3", d.row(s.id).sub.name)
        // A trial: its end moves, and the plan after it changes with it.
        val t = d.actions.create(SubDraft("Notion", SubPlan(260_000_000), 20270116, trialEnds = 20270116))
        val n = d.actions.fields(t.id)!!
        assertTrue(n.trial)
        d.actions.save(n, n.copy(plan = n.plan.copy(every = 1, unit = SubTerm.YEAR), next = 20270118))
        assertEquals(listOf<Any?>("Free until Mon 18 Jan", 20270118, SubTerm.YEAR), listOf(d.row(t.id).line, d.row(t.id).sub.trialEnds, d.row(t.id).plan?.unit))
        assertEquals(listOf(20270118, 20280118), d.schedule(t.id).stamps(20270101, 20281231))
        // A cancelled one keeps its dates out of it.
        d.actions.cancel(s.id, null)
        val c = d.actions.fields(s.id)!!
        assertNull(c.next)
        d.actions.save(c, c.copy(sub = c.sub.copy(note = "locker 12")))
        assertEquals("locker 12", d.row(s.id).sub.note)
    }

    @Test
    fun sharedFromTheStart() {
        val s = d.actions.create(SubDraft("Netflix", SubPlan(260_000_000), 20270114, people = listOf("Minh", " Lan ", "Hùng")))
        assertEquals(listOf("Hùng", "Lan", "Minh"), d.center.details(s.id)!!.people.map { it.person.name })
        assertEquals("65,000 ₫", d.row(s.id).partText)
        assertFailsWith<IllegalArgumentException> { d.actions.create(SubDraft("Spotify", SubPlan(), 20270114, people = listOf(" "))) }
        assertEquals(1, d.store.list(EntityTypes.sub).size)
    }

    @Test
    fun notPaidOnACheck() {
        val hand = d.add("Internet", 275_000, 20270112, pays = SubTerm.HAND)
        val auto = d.add("Netflix", 260_000, 20270112)
        d.goTo(20270112)
        d.actions.paid(hand.id, 20270112)
        d.actions.notPaid(hand.id, 20270112)
        assertEquals(DueState.DUE, d.schedule(hand.id).on(20270112)!!.state, "open again")
        val before = d.actions.notPaid(auto.id, 20270112)
        assertEquals(DueState.SKIPPED, d.schedule(auto.id).on(20270112)!!.state, "nothing was taken")
        d.actions.restore(auto.id, 20270112, before)
        assertEquals("Paid today", d.row(auto.id).line)
        // Paid ahead of its day and taken back: it comes on its day as ever.
        d.actions.paid(auto.id, 20270212)
        d.actions.notPaid(auto.id, 20270212)
        assertEquals(DueState.COMING, d.schedule(auto.id).on(20270212)!!.state)
    }

    @Test
    fun undoOfKeepCancelAndMovingACard() {
        val visa = d.actions.addCard("Visa gold", null, 202701)
        val bank = d.actions.addCard("Bank account", null, null)
        val a = d.add("Duolingo", 89_000, 20270117)
        val b = d.add("Figma", 390_000, 20270113)
        d.actions.payWith(listOf(a.id, b.id), visa.id)
        assertEquals(setOf(a.id, b.id), d.actions.moveCard(visa.id, bank.id).toSet())
        assertEquals("Bank account", d.center.details(a.id)!!.card?.name)
        d.actions.payWith(listOf(a.id), visa.id)
        assertEquals(listOf("Visa gold", "Bank account"), listOf(a, b).map { d.center.details(it.id)!!.card?.name })
        val kept = d.actions.keep(a.id)
        assertNull(kept)
        d.actions.restoreKept(a.id, kept)
        assertNull(d.row(a.id).sub.keptOn)
        d.actions.cancel(a.id, 20270125)
        d.actions.restoreCancelled(a.id)
        assertEquals("Sun 17 Jan", d.row(a.id).line)
        // A trial stays one.
        val t = d.actions.create(SubDraft("Notion", SubPlan(260_000_000), 20270116, trialEnds = 20270116))
        d.actions.cancel(t.id, null)
        d.actions.restoreCancelled(t.id)
        assertEquals("Free until Sat 16 Jan", d.row(t.id).line)
        assertEquals(listOf("260,000 ₫", "from 16 Jan"), d.center.details(t.id)!!.prices.single().let { listOf(it.text, it.since) })
    }

    @Test
    fun paidByHandMovesOnAndCanBeTakenBack() {
        val s = d.add("Internet", 275_000, 20270112, pays = SubTerm.HAND)
        d.goTo(20270114)
        assertEquals(SubNeed.LATE, d.row(s.id).need)
        val before = d.actions.paid(s.id, 20270112)
        assertNull(before)
        val p = d.store.get(EntityTypes.subPayment, "pay_${s.id}_20270112")!!
        assertEquals(listOf<Any?>(SubPayment.PAID, 20270114, 275_000_000L), listOf(p.state, p.paidOn, p.amount))
        assertEquals(20270212, d.row(s.id).due)
        d.actions.restore(s.id, 20270112, before)
        assertEquals(SubNeed.LATE, d.row(s.id).need)
        // Again, and then put right: what it was before the correction comes back.
        d.actions.paid(s.id, 20270112)
        val first = d.actions.paid(s.id, 20270112, 20270113, 300_000_000, null)
        assertEquals(300_000, d.schedule(s.id).dates(day(20270112), day(20270112)).single().cost)
        d.actions.restore(s.id, 20270112, first)
        assertEquals(275_000, d.schedule(s.id).dates(day(20270112), day(20270112)).single().cost)
        d.actions.clear(s.id, 20270112)
        assertEquals(SubNeed.LATE, d.row(s.id).need)
    }

    @Test
    fun anAutomaticOneIsPutRight() {
        val s = d.add("Figma", 390_000, 20270113)
        d.goTo(20270114)
        d.actions.failed(s.id, 20270113)
        assertEquals("Charge failed Wed 13 Jan", d.row(s.id).line)
        d.actions.paid(s.id, 20270113, null, 392_500_000, null)
        val got = d.schedule(s.id).dates(day(20270113), day(20270113)).single()
        assertEquals(392_500, got.cost)
        assertEquals(20270114, got.paidOn, "after a failed charge: today")
        d.goTo(20270220)
        d.actions.paid(s.id, 20270213, null, 380_000_000, null)
        assertEquals(20270213, d.schedule(s.id).dates(day(20270213), day(20270213)).single().paidOn, "it paid itself: on its own day")
        d.actions.skip(s.id, 20270313)
        assertEquals(listOf(20270413), listOf(d.schedule(s.id).next()!!.due))
    }

    @Test
    fun paidAllTakesEveryLateOne() {
        val s = d.add("Internet", 275_000, 20270112, pays = SubTerm.HAND)
        d.goTo(20270401)
        assertEquals("3 late", d.row(s.id).line)
        d.actions.paidAll(s.id)
        assertNull(d.row(s.id).need)
        assertEquals(20270412, d.row(s.id).due)
    }

    @Test
    fun aGymThatRunsFromTheDayItIsPaid() {
        val s = d.add("Gym", 450_000, 20270104, pays = SubTerm.HAND, counts = SubTerm.PAID)
        d.goTo(20270110)
        d.actions.paid(s.id, 20270104)
        assertEquals(20270210, d.row(s.id).due)
        assertNotNull(d.store.get(EntityTypes.subTerm, "term_${s.id}_p20270104"))
        d.goTo(20270213)
        d.actions.paid(s.id, 20270210)
        assertEquals(20270313, d.row(s.id).due)
        // The first payment is put right afterwards: what came later stays where it was.
        d.actions.paid(s.id, 20270104, 20270106, null, null)
        assertEquals(listOf(20270104, 20270210, 20270313), d.schedule(s.id).stamps(20270101, 20270331))
        // The last one may still move.
        d.actions.paid(s.id, 20270210, 20270212, null, null)
        assertEquals(20270312, d.row(s.id).due)
        d.actions.clear(s.id, 20270210)
        assertEquals(20270210, d.row(s.id).due)
        assertEquals("3 days late", d.row(s.id).line)
        // A new price from the next date, then paid: the price stays.
        d.actions.paid(s.id, 20270210, 20270213, null, null)
        d.actions.changePlan(s.id, d.schedule(s.id).plan!!.copy(amount = 500_000_000), 20270313)
        d.goTo(20270315)
        d.actions.paid(s.id, 20270313)
        assertEquals(20270415 to "500,000 ₫", d.row(s.id).let { it.due to it.amountText })
    }

    @Test
    fun aGymWhoseNextDateIsMoved() {
        val s = d.add("Gym", 450_000, 20270104, pays = SubTerm.HAND, counts = SubTerm.PAID)
        d.goTo(20270104)
        d.actions.paid(s.id, 20270104)
        d.actions.moveNext(s.id, d.schedule(s.id).plan!!, 20270220)
        assertEquals(20270220, d.schedule(s.id).next()!!.due)
        // Putting the first payment right leaves what was moved alone, taking it back takes the move with it.
        d.goTo(20270106)
        d.actions.paid(s.id, 20270104, 20270105, null, null)
        assertEquals(20270220, d.schedule(s.id).next()!!.due)
        d.actions.clear(s.id, 20270104)
        assertEquals(listOf(20270104), d.schedule(s.id).stamps(20270101, 20270401))
        d.actions.paid(s.id, 20270104)
        assertEquals(listOf(20270104, 20270206, 20270306), d.schedule(s.id).stamps(20270101, 20270401))
        // Paid early, the week counts from the due day: nobody loses the days they had left.
        val w = d.add("Pool", 50_000, 20270120, every = 1, unit = SubTerm.WEEK, pays = SubTerm.HAND, counts = SubTerm.PAID)
        d.actions.paid(w.id, 20270120)
        assertEquals(listOf(20270120, 20270127, 20270203), d.schedule(w.id).stamps(20270101, 20270203))
    }

    @Test
    fun cancelledOnItsDay() {
        // By hand: that day was not paid, so it costs nothing and isn't late later, even when it runs again.
        val hand = d.add("Internet", 275_000, 20270114, pays = SubTerm.HAND)
        val auto = d.add("Netflix", 260_000, 20270114)
        d.goTo(20270114)
        for (s in listOf(hand, auto)) d.actions.cancel(s.id, null)
        assertEquals(emptyList(), d.schedule(hand.id).stamps(20270101, 20271231))
        assertEquals(listOf(20270114), d.schedule(auto.id).stamps(20270101, 20271231))
        assertEquals("Usable until Sun 14 Feb", d.row(auto.id).line)
        assertEquals("Ended 14 Jan", d.row(hand.id).line)
        d.goTo(20270301)
        for (s in listOf(hand, auto)) d.actions.renew(s.id, 20270305, d.schedule(s.id).plan!!.copy(amount = 1_000_000))
        assertEquals(listOf(20270305, 20270405), d.schedule(hand.id).stamps(20270101, 20270430))
        assertEquals(listOf(20270114, 20270305, 20270405), d.schedule(auto.id).stamps(20270101, 20270430))
        assertEquals(listOf("260,000 ₫", "1,000 ₫"), d.center.details(auto.id)!!.prices.map { it.text })
        assertFailsWith<IllegalArgumentException> { d.actions.renew(auto.id, 20270405, null) }
    }

    @Test
    fun aDateThatIsNotOneIsRefused() {
        val s = d.add(from = 20270114)
        for (bad in listOf(20270115, 20270231, 0, 20270113)) assertFailsWith<IllegalArgumentException> { d.actions.paid(s.id, bad) }
        assertFailsWith<IllegalArgumentException> { d.actions.failed(s.id, 20270114) }
        assertFailsWith<IllegalArgumentException> { d.actions.paid(s.id, 20270114, 20270102, null, null) }
        assertFailsWith<IllegalArgumentException> { d.actions.paid("nope", 20270114) }
        assertFailsWith<IllegalArgumentException> { d.add(from = 20261231) }
        assertTrue(d.store.list(EntityTypes.subPayment).isEmpty())
        // Paid twice is one payment, and the second press writes nothing.
        d.actions.paid(s.id, 20270114)
        d.store.markSynced(d.store.pending(100))
        d.now += 5000
        d.actions.paid(s.id, 20270114)
        assertTrue(d.store.pending(100).isEmpty())
        // Deleted here while the other device still shows it.
        d.actions.delete(s.id)
        assertFailsWith<IllegalArgumentException> { d.actions.paid(s.id, 20270114) }
    }

    @Test
    fun severalActionsAllOrNothing() {
        val s = d.add(from = 20270114)
        d.store.markSynced(d.store.pending(100))
        assertFailsWith<IllegalArgumentException> {
            d.actions.together {
                d.actions.update(s, s.copy(name = "Renamed"))
                d.actions.changePlan(s.id, d.schedule(s.id).plan!!.copy(amount = 1_000), 20270214)
                d.actions.moveNext(s.id, d.schedule(s.id).plan!!, 20200101)
            }
        }
        assertEquals("Netflix" to 1, d.store.get(EntityTypes.sub, s.id)!!.name to d.store.list(EntityTypes.subTerm).size)
        assertTrue(d.store.pending(100).isEmpty())
        d.actions.update(s, s.copy(name = "Renamed"))
        assertEquals(1, d.store.pending(100).size, "and the store still works")
    }

    @Test
    fun aNewPriceKeepsTheOldOneAndTheThirtyFirst() {
        val s = d.add(from = 20270131)
        d.goTo(20270210)
        d.actions.changePlan(s.id, d.schedule(s.id).plan!!.copy(amount = 300_000_000, day = 0), 20270228)
        assertEquals(listOf(20270131 to 260_000L, 20270228 to 300_000L, 20270331 to 300_000L), d.schedule(s.id).dates(day(20270101), day(20270331)).map { it.due to it.cost })
        assertEquals(listOf("260,000 ₫", "300,000 ₫"), d.center.details(s.id)!!.prices.map { it.text })
        // A slip of the finger: the same day again overwrites, it doesn't add.
        d.actions.changePlan(s.id, d.schedule(s.id).plan!!.copy(amount = 290_000_000), 20270228)
        assertEquals(listOf("260,000 ₫", "290,000 ₫"), d.center.details(s.id)!!.prices.map { it.text })
        d.actions.removePlan(s.id, 20270228)
        assertEquals(listOf(20270131, 20270228, 20270331), d.schedule(s.id).stamps(20270101, 20270331))
        assertEquals(listOf("260,000 ₫"), d.center.details(s.id)!!.prices.map { it.text })
        d.actions.removePlan(s.id, 20270131)
        assertEquals(1, d.store.list(EntityTypes.subTerm).size, "the last one stays")
    }

    @Test
    fun movingTheNextDateDropsTheOldOne() {
        val monthly = d.add(from = 20270114)
        d.actions.moveNext(monthly.id, d.schedule(monthly.id).plan!!, 20270120)
        assertEquals(listOf(20270120, 20270220), d.schedule(monthly.id).stamps(20270101, 20270228))
        val weekly = d.add(from = 20270105, every = 2, unit = SubTerm.WEEK)
        d.goTo(20270110)
        d.actions.moveNext(weekly.id, d.schedule(weekly.id).plan!!, 20270121)
        assertEquals(listOf(20270105, 20270121, 20270204), d.schedule(weekly.id).stamps(20270101, 20270210), "what was paid stays")
        d.actions.moveNext(weekly.id, d.schedule(weekly.id).plan!!, 20270118)
        assertEquals(listOf(20270105, 20270118, 20270201), d.schedule(weekly.id).stamps(20270101, 20270210), "and back again")
    }

    @Test
    fun aTrialKeptMovedAndCancelled() {
        val s = d.add("Spotify", 59_000, 20270120, trialEnds = 20270120)
        assertTrue(d.row(s.id).trial)
        d.actions.moveTrial(s.id, 20270125)
        assertEquals(listOf(20270125, 20270225), d.schedule(s.id).stamps(20270101, 20270228))
        d.actions.moveTrial(s.id, 20270110)
        assertEquals(listOf(20270110, 20270210), d.schedule(s.id).stamps(20270101, 20270228))
        d.goTo(20270108)
        assertEquals(SubNeed.TRIAL, d.row(s.id).need)
        d.actions.keep(s.id)
        assertNull(d.row(s.id).need)
        d.actions.cancel(s.id, null)
        assertEquals("Usable until Sun 10 Jan", d.row(s.id).line)
        assertEquals(0, d.center.board().totals!!.year)
        d.goTo(20270301)
        assertEquals("Ended 10 Jan", d.row(s.id).line)
        assertTrue(d.schedule(s.id).stamps(20270101, 20271231).isEmpty())
        val paying = d.add(from = 20270302)
        d.goTo(20270303)
        assertFailsWith<IllegalArgumentException> { d.actions.moveTrial(paying.id, 20270401) }
    }

    @Test
    fun cancelledThenRenewedInventsNoPayments() {
        val s = d.add(from = 20270114)
        d.goTo(20270210)
        d.actions.changePlan(s.id, d.schedule(s.id).plan!!.copy(amount = 300_000_000), 20270514)
        d.actions.cancel(s.id, null)
        val cancelled = d.store.get(EntityTypes.sub, s.id)!!
        assertEquals(20270210 to 20270214, cancelled.cancelledOn to cancelled.usableUntil)
        d.actions.usableUntil(s.id, 20270220)
        assertEquals("Usable until Sat 20 Feb", d.row(s.id).line)
        d.goTo(20270601)
        d.actions.renew(s.id, 20270610, null)
        assertEquals(listOf(20270114, 20270610, 20270710), d.schedule(s.id).stamps(20270101, 20270731))
        assertEquals(20270610, d.row(s.id).due)
        assertNull(d.row(s.id).need, "renewed on purpose: not asked about at once")
        // Renewed while it was still usable: nothing in between to leave out.
        val quick = d.add("Claude", from = 20270614)
        d.goTo(20270620)
        d.actions.cancel(quick.id, null)
        d.actions.renew(quick.id, 20270714, null)
        assertEquals(listOf(20270614, 20270714, 20270814), d.schedule(quick.id).stamps(20270101, 20270831))
        assertEquals(2, d.store.list(EntityTypes.subTerm).count { it.subId == quick.id })
    }

    /** Everything stored about [id] but the times of writing, tombstones left out. */
    private fun kept(id: String) = d.store.get(EntityTypes.sub, id)!!.copy(updatedAt = 0) to d.store.list(EntityTypes.subTerm).filter { it.subId == id }.map { it.copy(updatedAt = 0) }.sortedBy { it.id }

    @Test
    fun renewedAndTakenBackIsExactlyAsBefore() {
        // With a later price that renewing drops, a pause it puts in between, and an answer to "Still using it?".
        val s = d.add(from = 20270114)
        d.goTo(20270210)
        d.actions.keep(s.id)
        d.actions.changePlan(s.id, d.schedule(s.id).plan!!.copy(amount = 300_000_000), 20270514)
        d.actions.cancel(s.id, 20270220)
        for ((today, from) in listOf(20270211 to 20270220, 20270211 to 20270514, 20270601 to 20270610)) {
            d.goTo(today)
            val before = kept(s.id)
            val row = d.row(s.id); val dates = d.schedule(s.id).stamps(20270101, 20271231); val prices = d.center.details(s.id)!!.prices
            val undo = d.actions.renew(s.id, from, SubPlan(199_000_000, 3, SubTerm.MONTH, pays = SubTerm.HAND))
            assertEquals(from, d.row(s.id).due)
            d.actions.restoreRenewed(s.id, undo)
            assertEquals(before, kept(s.id), "renewed from $from")
            assertEquals(Triple(row.line, dates, prices), Triple(d.row(s.id).line, d.schedule(s.id).stamps(20270101, 20271231), d.center.details(s.id)!!.prices))
            // And once more: the term it writes is a deleted one now.
            d.actions.restoreRenewed(s.id, d.actions.renew(s.id, from, null))
            assertEquals(before, kept(s.id), "again from $from")
        }
    }

    @Test
    fun takingARenewalBackLeavesWhatCameAfterIt() {
        val s = d.add("Gym", trialEnds = 20270114)
        d.goTo(20270105)
        d.actions.cancel(s.id, null)
        val undo = d.actions.renew(s.id, 20270120, null)
        val now = d.store.get(EntityTypes.sub, s.id)!!
        assertNull(now.trialEnds, "no free days any more")
        d.actions.update(now, now.copy(name = "Gym and pool"))
        d.actions.restoreRenewed(s.id, undo)
        val back = d.store.get(EntityTypes.sub, s.id)!!
        assertEquals(listOf<Any?>("Gym and pool", 20270114, 20270105, null), listOf(back.name, back.trialEnds, back.cancelledOn, back.keptOn))
        // Deleted meanwhile, perhaps elsewhere: it stays deleted.
        val again = d.actions.renew(s.id, 20270120, null)
        d.actions.delete(s.id)
        d.actions.restoreRenewed(s.id, again)
        assertTrue(d.store.list(EntityTypes.sub).isEmpty() && d.store.list(EntityTypes.subTerm).isEmpty())
    }

    @Test
    fun peoplePayTheirPart() {
        val s = d.add(from = 20270114)
        d.goTo(20270115)
        val lan = d.actions.addPerson(s.id, " Lan ", null)
        assertEquals("Paid to 14 Jan", d.center.details(s.id)!!.people.single().line, "owes nothing for the time before")
        d.goTo(20270320)
        assertEquals("Owes 260,000 ₫", d.center.details(s.id)!!.people.single().line)
        repeat(2) { d.actions.personPaid(lan.id, 0) }
        assertEquals("Paid to 14 Mar", d.center.details(s.id)!!.people.single().line)
        repeat(2) { d.actions.personPaid(lan.id, 3) }
        assertEquals("Paid to 14 Jun", d.center.details(s.id)!!.people.single().line)
        // A charge that failed or was left out is nobody's part.
        d.goTo(20270720)
        d.actions.skip(s.id, 20270714)
        assertEquals("Paid to 14 Jun", d.center.details(s.id)!!.people.single().line)
        d.actions.removePerson(lan.id)
        assertTrue(d.center.details(s.id)!!.people.isEmpty())
        // Without an amount it is a number of payments, unless the part was fixed.
        d.goTo(20270801)
        val free = d.add("Spotify", null, 20270805)
        d.actions.addPerson(free.id, "An", null)
        d.actions.addPerson(free.id, "Bo", 30_000_000)
        d.goTo(20270806)
        assertEquals(listOf("Owes 1 payment", "Owes 30,000 ₫"), d.center.details(free.id)!!.people.map { it.line })
        d.goTo(20270906)
        assertEquals(listOf("Owes 2 payments", "Owes 60,000 ₫"), d.center.details(free.id)!!.people.map { it.line })
        assertEquals(listOf(null, "30,000 ₫"), d.center.details(free.id)!!.people.map { it.partText })
    }

    @Test
    fun cardsMoveAndGoAway() {
        val old = d.actions.addCard("Visa gold", "gold", 202701)
        val new = d.actions.addCard("MoMo", null, null)
        val a = d.add("A", cardId = old.id)
        val b = d.add("B", cardId = old.id)
        d.actions.cancel(b.id, null)
        assertEquals(listOf(a.id), d.center.board().cards.single().toMove)
        d.actions.moveCard(old.id, new.id)
        assertTrue(d.center.board().cards.isEmpty())
        assertEquals("MoMo", d.center.details(a.id)!!.card?.name)
        d.actions.deleteCard(new.id)
        assertNull(d.store.get(EntityTypes.sub, a.id)!!.cardId)
    }

    @Test
    fun deletingTakesEverythingOfItAndNothingElse() {
        val s = d.add(pays = SubTerm.HAND)
        val other = d.add("Other", pays = SubTerm.HAND)
        d.actions.paid(s.id, 20270114)
        d.actions.paid(other.id, 20270114)
        d.actions.addPerson(s.id, "Lan", null)
        d.actions.delete(s.id)
        assertEquals(listOf(other.id), d.store.list(EntityTypes.sub).map { it.id })
        assertEquals(listOf(other.id), d.store.list(EntityTypes.subTerm).map { it.subId })
        assertEquals(listOf(other.id), d.store.list(EntityTypes.subPayment).map { it.subId })
        assertTrue(d.store.list(EntityTypes.subPerson).isEmpty())
    }

    @Test
    fun settingsKeepWhatANewerAppWrote() {
        d.center.setPrefs(SubPrefs(askEvery = 6))
        val pref = d.store.get(EntityTypes.preference, SubPrefs.KEY)!!
        d.store.update(EntityTypes.preference, SubPrefs.KEY) { it.copy(value = pref.value.dropLast(1) + ",\"fromTheFuture\":[1]}") }
        d.center.setPrefs(d.center.prefs().copy(askEvery = 0))
        assertTrue("\"fromTheFuture\":[1]" in d.store.get(EntityTypes.preference, SubPrefs.KEY)!!.value)
        assertEquals(0, d.center.prefs().askEvery)
        // Broken or impossible values are the defaults, not a crash.
        assertEquals(SubPrefs(), SubPrefs.parse("nonsense"))
        val odd = SubPrefs.parse("""{"askEvery":-4,"renewalDays":900,"trialRemind":"soon","summaryDay":31}""")
        assertEquals(SubPrefs(), odd)
    }

    @Test
    fun nothingHappensUntilACurrencyIsPicked() {
        val new = Desk(20270101, currency = null)
        assertNull(new.center.currency())
        assertNull(new.center.board().currency)
        assertTrue(SubscriptionActions.NO_CURRENCY in assertFailsWith<IllegalArgumentException> { new.add() }.message!!)
        assertNull(new.center.read("Netflix 260k", emptySet()))
        assertNull(new.center.amount("260k", null))
        assertNull(new.center.summary())
        assertTrue(new.store.pending(10).isEmpty(), "and asking writes nothing")
        assertNull(new.center.confirmCurrency("VND"), "the first pick needs no question")
        new.center.setCurrency("VND")
        assertEquals("VND", new.center.board().currency)
        new.add()
        assertEquals("260,000 ₫", new.center.board().all.single().amountText)
        assertEquals("SGD", new.center.currencies("", "SGD").first().code)
    }

    @Test
    fun anotherCurrencyKeepsEveryNumber() {
        assertNull(d.center.confirmCurrency("USD"), "no amounts yet")
        val s = d.add()
        d.goTo(20270120)
        d.actions.paid(s.id, 20270114, null, 255_000_000, null)
        d.actions.addPerson(s.id, "Lan", 50_000_000)
        d.store.markSynced(d.store.pending(100) + d.store.firsts())
        assertEquals(CurrencyChange("Change to US dollar?", "Amounts keep their numbers. 260,000 ₫ becomes \$260,000."), d.center.confirmCurrency("USD"))
        assertNull(d.center.confirmCurrency("VND"))
        val before = d.center.details(s.id)!!
        d.center.setCurrency("USD")
        assertEquals(1, d.store.pending(100).size, "only the setting changes")
        val after = d.center.details(s.id)!!
        assertEquals(listOf("\$260,000 · monthly", "\$255,000", "\$50,000"), listOf(after.plan, after.payments.single().amountText, after.people.single().partText))
        d.center.setCurrency("VND")
        assertEquals(before.plan to before.payments, d.center.details(s.id)!!.let { it.plan to it.payments })
        // Cents survive a currency without them, also in a field nobody touched.
        d.center.setCurrency("USD")
        val c = d.actions.create(SubDraft("iCloud+", SubPlan(9_990), 20270122))
        d.center.setCurrency("VND")
        assertEquals("9.99 ₫", d.row(c.id).amountText)
        assertEquals(9_990, d.center.amount("9.99", 9_990))
        assertNull(d.center.amount("9.98", 9_990), "typed new it has to fit")
        assertNull(d.center.amount("$10", null))
        assertEquals(260_000_000, d.center.amount("260k", 9_990))
    }

    @Test
    fun withoutAnAmountEverythingWorks() {
        val s = d.add("Internet", null, 20270112, pays = SubTerm.HAND)
        d.goTo(20270114)
        assertEquals(listOf<Any?>(SubNeed.LATE, null, null), d.row(s.id).let { listOf(it.need, it.amount, it.amountText) })
        d.actions.paid(s.id, 20270112)
        assertEquals(SubPayment.PAID to null, d.store.get(EntityTypes.subPayment, "pay_${s.id}_20270112")!!.let { it.state to it.amount }, "Paid doesn't ask for one")
        assertEquals("monthly", d.center.details(s.id)!!.plan)
        assertEquals(listOf<Any?>("Paid 14 Jan", null), d.center.details(s.id)!!.payments.single().let { listOf(it.line, it.amountText) })
        assertNull(d.center.board().totals!!.line)
        // Put right afterwards: this one payment had an amount. Undo takes it away again.
        fun paid() = d.center.details(s.id)!!.payments.single().amountText
        val before = d.actions.correct(s.id, 20270112, 20270113, 275_000_000, null)
        assertEquals("275,000 ₫", paid())
        d.actions.restore(s.id, 20270112, before)
        assertEquals(null to 20270114, paid() to d.center.details(s.id)!!.payments.single().paidOn)
        d.actions.correct(s.id, 20270112, 20270114, 275_000_000, null)
        d.actions.paid(s.id, 20270112)
        assertEquals("275,000 ₫", paid(), "pressed again it stays")
        d.actions.correct(s.id, 20270112, 20270114, null, null)
        assertNull(paid())
        d.actions.keep(s.id)
        d.actions.moveNext(s.id, d.schedule(s.id).plan!!, 20270220)
        d.actions.cancel(s.id, null)
        assertEquals("Usable until Sat 20 Feb", d.row(s.id).line)
        d.actions.renew(s.id, 20270301, null)
        assertEquals(20270301, d.row(s.id).due)
    }

    @Test
    fun aPriceGivenLater() {
        val s = d.add(amount = null)
        d.goTo(20270220)
        val paid = { d.center.details(s.id)!!.payments.map { it.amountText } }
        assertEquals(listOf(null, null), paid())
        d.actions.setPrice(s.id, 260_000_000, null)
        assertEquals(listOf<String?>("260,000 ₫", "260,000 ₫"), paid(), "where there was none it fills what went by")
        assertEquals(1, d.store.list(EntityTypes.subTerm).size)
        d.actions.setPrice(s.id, 300_000_000, null)
        assertEquals(listOf("260,000 ₫" to "Jan 2027", "300,000 ₫" to "from 14 Mar"), d.center.details(s.id)!!.prices.map { it.text to it.since }, "a new price starts at the next date")
        d.actions.setPrice(s.id, 280_000_000, 20270214)
        assertEquals(listOf<String?>("280,000 ₫", "260,000 ₫"), paid())
        d.actions.setPrice(s.id, null, null)
        assertNull(d.row(s.id).amount, "and it can go again")
        assertEquals(listOf<String?>("280,000 ₫", "260,000 ₫"), paid())
        assertFailsWith<IllegalArgumentException> { d.actions.setPrice(s.id, 0, null) }
        // "From April": the 14th stays the day.
        d.actions.setPrice(s.id, 310_000_000, 20270401)
        assertEquals(listOf(20270314 to null, 20270414 to 310_000L, 20270514 to 310_000L), d.schedule(s.id).dates(day(20270301), day(20270531)).map { it.due to it.cost })
        // One that counts from the day it is paid, and is late: the price of the date that waits.
        val gym = d.add("Gym", 450_000, 20270220, pays = SubTerm.HAND, counts = SubTerm.PAID)
        d.goTo(20270222)
        d.actions.setPrice(gym.id, 500_000_000, null)
        assertEquals(listOf(20270220 to 500_000L), d.schedule(gym.id).dates(day(20270201), day(20270630)).map { it.due to it.cost })
        d.actions.cancel(gym.id, null)
        assertFailsWith<IllegalArgumentException> { d.actions.setPrice(gym.id, 1_000, null) }
    }
}
