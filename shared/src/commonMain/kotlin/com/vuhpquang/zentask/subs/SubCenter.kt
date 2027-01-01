package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.Preference
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.QuickAddParser
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** Subscriptions for the apps: what to draw, and [actions] to change them. Ask again after every change in the store. */
class SubCenter(
    private val store: ZenStore,
    private val clock: () -> Instant = { Clock.System.now() },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    val actions = SubscriptionActions(store, { clock().toEpochMilliseconds() }, zone)

    private fun day(): LocalDate = clock().toLocalDateTime(zone()).date

    /** yyyyMMdd, as every date here. */
    fun today(): Int = Stamp.of(day())

    private fun data() = SubData(
        currency(), store.list(EntityTypes.sub), store.list(EntityTypes.subTerm), store.list(EntityTypes.subPayment),
        store.list(EntityTypes.subPerson), store.list(EntityTypes.payCard),
    )

    // ---- The currency ----

    /** The one everything is in; null = not picked yet, and then nothing else works. */
    fun currency(): String? = store.subCurrency()

    /**
     * To pick from. For a blank [text] the first five: [region], the currency of the device's region, then the usual ones, with
     * the picked one among them. Else every currency with that in its name, code or sign ("kr", "won", "sgd").
     */
    fun currencies(text: String, region: String?): List<SubCurrency> = CurrencyNames.find(text, region, currency())

    /** A day (yyyyMMdd) in the words of the page: "Thu 14 Jan". */
    fun dayText(day: Int): String = SubText.weekday(day, day())

    /** The name and sign of [code]. */
    fun currencyOf(code: String): SubCurrency = CurrencyNames.of(code)

    /** What to ask before [setCurrency]: nothing is converted. Null = there is nothing to ask. */
    fun confirmCurrency(code: String): CurrencyChange? {
        val now = currency()?.takeIf { it != code } ?: return null
        val amount = store.list(EntityTypes.subTerm).firstNotNullOfOrNull { it.amount }
            ?: store.list(EntityTypes.subPayment).firstNotNullOfOrNull { it.amount } ?: store.list(EntityTypes.subPerson).firstNotNullOfOrNull { it.part } ?: return null
        return CurrencyChange(
            "Change to ${CurrencyNames.of(code).name}?", "Amounts keep their numbers. ${AmountText.show(amount, now)} becomes ${AmountText.show(amount, code)}.",
        )
    }

    /**
     * The answer to the first question. Nobody may have heard yet that another device has one: that one stays, whether it is here already or comes with
     * a later sync ([ZenStore.putFirst]).
     */
    @Throws(Exception::class)
    fun pickCurrency(code: String) {
        val pick = currencyRow(code)
        store.inTransaction { if (!store.putFirst(EntityTypes.preference, pick) && currency() == null) save(SubPrefs.CURRENCY, code) }
    }

    /** A change in Settings. As long as the server wasn't heard it is still a first pick. */
    @Throws(Exception::class)
    fun setCurrency(code: String) {
        val pick = currencyRow(code)
        store.inTransaction { if (!store.putFirst(EntityTypes.preference, pick)) save(SubPrefs.CURRENCY, code) }
    }

    private fun currencyRow(code: String): Preference {
        require(Currencies.isCode(code)) { "A currency is three letters, like VND or USD" }
        return Preference(id = SubPrefs.CURRENCY, key = SubPrefs.CURRENCY, value = code)
    }

    /** What is typed in an amount field. Null when it isn't an amount in the picked currency; [was] untouched stays as it is. */
    fun amount(text: String, was: Long?): Long? {
        val currency = currency() ?: return null
        return if (was != null && text.trim() == AmountText.number(was, currency)) was else AmountText.read(text, currency)
    }

    // ---- The page ----

    /** The whole page: Needs you, Next 7 days, Later, Cancelled, and the totals. */
    fun board(): SubBoard = SubBoard.build(data(), prefs(), day(), zone())

    fun details(id: String): SubDetails? = SubDetails.of(data(), prefs(), day(), zone(), id)

    fun sub(id: String): Sub? = store.get(EntityTypes.sub, id)?.takeIf { !it.deleted }

    /** Every date of one subscription and what became of it. */
    fun schedule(id: String): SubSchedule? = if (sub(id) == null) null else actions.schedule(id)

    /** Cards, wallets and banks to choose from. */
    fun cards(): List<PayCard> = store.list(EntityTypes.payCard).filter { !it.archived }.sortedBy { it.name.lowercase() }

    /** The month summary as of today; null when there is nothing to say. */
    fun summary(): SubSummary? = SubSummary.of(data(), prefs(), day(), zone())

    /** Those with [text] in their name, without accents: running ones first. For the search of each app. */
    fun find(text: String): List<SubRow> {
        val typed = QuickAddParser.fold(text.trim().lowercase()).ifEmpty { return emptyList() }
        return board().all.filter { typed in QuickAddParser.fold(it.sub.name.lowercase()) }
            .sortedWith(compareBy({ it.sub.cancelledOn != null }, { !QuickAddParser.fold(it.sub.name.lowercase()).startsWith(typed) }, { it.sub.name.lowercase() }))
    }

    // ---- Today, the calendar, widgets, notifications ----

    /** The card "Renewals" on Today; empty when nothing is due, late or paid today, and when it is switched off. */
    fun renewalsToday(): List<SubRow> = SubDays.today(data(), prefs(), day(), zone())

    internal fun calendar(first: LocalDate, count: Int): List<CalendarEntry> = SubDays.calendar(data(), prefs(), first, count, day(), zone())

    /** What a widget shows today and on each of the [days] days after it, with up to [rows] lines. */
    fun widget(days: Int, rows: Int): List<SubWidget> {
        val data = data()
        val prefs = prefs()
        return (0..days).map { SubDays.widget(data, prefs, day().plus(it, DateTimeUnit.DAY), zone(), rows) }
    }

    /** This device's notifications about subscriptions; the app asks for them through `plannedReminders`. */
    fun reminders(): List<PlannedReminder> = SubReminders.plan(data(), prefs(), clock(), zone())

    /** Which of the notifications on screen ([shown] are their ids) to take away: paid, moved, kept or cancelled since. */
    fun outdated(shown: List<String>): List<String> = if (shown.none { it.startsWith(SubReminders.PREFIX) }) emptyList() else SubReminders.outdated(shown, data(), prefs(), day())

    /** One line of text as it is typed; [ignored] are the offsets of washed words that were dismissed. Null until a currency is picked. */
    fun read(text: String, ignored: Set<Int>): SubscriptionDraftText? = currency()?.let { SubscriptionParser.parse(text, day(), it, ignored) }

    // ---- Settings ----

    fun prefs(): SubPrefs = store.get(EntityTypes.preference, SubPrefs.KEY)?.takeIf { !it.deleted }?.let { SubPrefs.parse(it.value) } ?: SubPrefs()

    fun setPrefs(prefs: SubPrefs) = save(SubPrefs.KEY, prefs.encode(store.get(EntityTypes.preference, SubPrefs.KEY)?.value))

    private fun save(key: String, value: String) {
        if (store.get(EntityTypes.preference, key) == null) store.put(EntityTypes.preference, Preference(id = key, key = key, value = value))
        else store.update(EntityTypes.preference, key) { it.copy(value = value, deleted = false) }
    }
}

internal fun ZenStore.subCurrency(): String? = get(EntityTypes.preference, SubPrefs.CURRENCY)?.takeIf { !it.deleted }?.value?.takeIf(Currencies::isCode)
