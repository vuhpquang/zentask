package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.ExchangeRate
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.store.createSqlDriver
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.time.Instant

// Made-up subscriptions for the tests.

val VN: TimeZone = TimeZone.of("Asia/Ho_Chi_Minh")

fun day(stamp: Int): LocalDate = Stamp.date(stamp)!!

/** Nine in the morning of [stamp] in Vietnam, epoch millis. */
fun morning(stamp: Int): Long = day(stamp).atStartOfDayIn(VN).toEpochMilliseconds() + 9 * 3_600_000L

fun term(
    from: Int, amount: Long = 100_000, every: Int = 1, unit: String = SubTerm.MONTH, day: Int = 0, currency: String = "VND",
    pays: String = SubTerm.AUTO, counts: String = SubTerm.DUE, sub: String = "s", id: String = "term_${sub}_$from",
) = SubTerm(id = id, subId = sub, from = from, amount = amount, currency = currency, every = every, unit = unit, day = day, pays = pays, counts = counts)

fun payment(due: Int, state: Int, paidOn: Int? = null, amount: Long? = null, currency: String? = null, sub: String = "s") =
    SubPayment(id = "pay_${sub}_$due", subId = sub, due = due, state = state, paidOn = paidOn, amount = amount, currency = currency)

fun schedule(today: Int, vararg terms: SubTerm, sub: Sub = Sub(id = "s"), payments: List<SubPayment> = emptyList()) =
    SubSchedule(sub, terms.toList(), payments, day(today))

fun SubSchedule.stamps(from: Int, to: Int): List<Int> = dates(day(from), day(to)).map { it.due }

fun rate(currency: String, rate: String, day: Int) =
    ExchangeRate(id = ExchangeRate.id(currency, day / 100), currency = currency, rate = rate, day = day, source = "test")

/** One device: a store, a clock that can be moved, and the door the apps use. */
class Desk(today: Int = 20270101) {
    var now: Long = morning(today)
    val store = ZenStore(createSqlDriver(null), wall = { now })
    val center = SubCenter(store, clock = { Instant.fromEpochMilliseconds(now) }, zone = { VN })
    val actions: SubscriptionActions get() = center.actions

    fun goTo(stamp: Int) { now = morning(stamp) }

    fun add(
        name: String = "Netflix", amount: Long = 260_000, from: Int = 20270114, currency: String = "VND", every: Int = 1, unit: String = SubTerm.MONTH,
        day: Int = 0, pays: String = SubTerm.AUTO, counts: String = SubTerm.DUE, trialEnds: Int? = null, cardId: String? = null,
    ): Sub = actions.create(SubDraft(name, SubPlan(amount, currency, every, unit, day, pays, counts), from, trialEnds = trialEnds, cardId = cardId))

    fun row(id: String): SubRow = center.board().all.single { it.sub.id == id }
    fun schedule(id: String): SubSchedule = center.schedule(id)!!
}
