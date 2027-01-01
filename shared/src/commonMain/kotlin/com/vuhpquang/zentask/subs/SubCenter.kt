package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.Preference
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.store.ZenStore
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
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

    private fun today(): LocalDate = clock().toLocalDateTime(zone()).date

    private fun data() = SubData(
        store.list(EntityTypes.sub), store.list(EntityTypes.subTerm), store.list(EntityTypes.subPayment),
        store.list(EntityTypes.subPerson), store.list(EntityTypes.payCard), store.list(EntityTypes.exchangeRate),
    )

    /** The whole page: Needs you, Next 7 days, Later, Cancelled, and the totals. */
    fun board(): SubBoard = SubBoard.build(data(), prefs(), today(), zone())

    fun details(id: String): SubDetails? = SubDetails.of(data(), prefs(), today(), zone(), id)

    fun sub(id: String): Sub? = store.get(EntityTypes.sub, id)?.takeIf { !it.deleted }

    /** Every date of one subscription and what became of it. */
    fun schedule(id: String): SubSchedule? = if (sub(id) == null) null else actions.schedule(id)

    /** Cards, wallets and banks to choose from. */
    fun cards(): List<PayCard> = store.list(EntityTypes.payCard).filter { !it.archived }.sortedBy { it.name.lowercase() }

    /** One line of text as it is typed; [ignored] are the offsets of washed words that were dismissed. */
    fun read(text: String, ignored: Set<Int>): SubscriptionDraftText = SubscriptionParser.parse(text, today(), ignored)

    fun prefs(): SubPrefs = store.get(EntityTypes.preference, SubPrefs.KEY)?.takeIf { !it.deleted }?.let { SubPrefs.parse(it.value) } ?: SubPrefs()

    fun setPrefs(prefs: SubPrefs) {
        val old = store.get(EntityTypes.preference, SubPrefs.KEY)
        val value = prefs.encode(old?.value)
        if (old == null) store.put(EntityTypes.preference, Preference(id = SubPrefs.KEY, key = SubPrefs.KEY, value = value))
        else store.update(EntityTypes.preference, SubPrefs.KEY) { it.copy(value = value, deleted = false) }
    }
}
