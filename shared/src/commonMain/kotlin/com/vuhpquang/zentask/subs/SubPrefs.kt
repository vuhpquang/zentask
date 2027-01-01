package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.notify.NotificationPlanner
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Settings → Subscriptions, synced as one `Preference` row ([KEY]). Times are minutes after local midnight. Whether this
 * device notifies at all is the device's own setting and not here. Broken or impossible values read as the defaults.
 */
@Serializable
data class SubPrefs(
    /** Days before a renewal; 0 = on the day, [OFF] = never. */
    val renewalDays: Int = 1,
    /** The same for plans of a year and longer. */
    val renewalDaysYearly: Int = 7,
    val renewalMinutes: Int = 9 * 60,
    /** By hand: on the day, then once a day until it is paid. */
    val dailyUntilPaid: Boolean = true,
    val trials: Boolean = true,
    /** "<days before>@HH:mm", for trials without their own. */
    val trialRemind: String = "1@09:00",
    /** "Still using it?" every so many months; 0 = never. */
    val askEvery: Int = 3,
    val cards: Boolean = true,
    val summary: Boolean = true,
    /** Day of the month, 1 to 28. */
    val summaryDay: Int = 1,
    val summaryMinutes: Int = 9 * 60,
    /** Renewals on Today and in the Calendar. */
    val today: Boolean = true,
    val calendar: Boolean = true,
    /** Typed rates: currency → ₫ for one unit, decimal text. A typed one always wins over the server's. */
    val rates: Map<String, String> = emptyMap(),
) {
    /** With [text] as typed ("26.001") for [currency]; blank takes the typed rate away. Anything that isn't a rate changes nothing. */
    fun withRate(currency: String, text: String): SubPrefs =
        if (text.isBlank()) copy(rates = rates - currency)
        else AmountText.rate(text)?.takeIf { Currencies.isCode(currency) }?.let { copy(rates = rates + (currency to it)) } ?: this

    private fun checked(): SubPrefs {
        val d = SubPrefs()
        return SubPrefs(
            renewalDays = renewalDays.takeIf { it in OFF..60 } ?: d.renewalDays,
            renewalDaysYearly = renewalDaysYearly.takeIf { it in OFF..60 } ?: d.renewalDaysYearly,
            renewalMinutes = renewalMinutes.takeIf { it in MINUTES } ?: d.renewalMinutes,
            dailyUntilPaid = dailyUntilPaid, trials = trials,
            trialRemind = trialRemind.takeIf { NotificationPlanner.parseCountdownReminder(it) != null } ?: d.trialRemind,
            askEvery = askEvery.takeIf { it in 0..60 } ?: d.askEvery,
            cards = cards, summary = summary,
            summaryDay = summaryDay.takeIf { it in 1..28 } ?: d.summaryDay,
            summaryMinutes = summaryMinutes.takeIf { it in MINUTES } ?: d.summaryMinutes,
            today = today, calendar = calendar,
            rates = rates.filter { (currency, rate) -> Currencies.isCode(currency) && SubRates.scaled(rate) != null },
        )
    }

    /** As JSON, over [before]: settings only a newer app knows stay. */
    fun encode(before: String?): String {
        val kept = before?.let { runCatching { ZenJson.parseToJsonElement(it).jsonObject }.getOrNull() }.orEmpty()
        return ZenJson.encodeToString(JsonObject.serializer(), JsonObject(kept + ZenJson.encodeToJsonElement(serializer(), checked()).jsonObject))
    }

    companion object {
        const val KEY = "subscriptions"
        const val OFF = -1
        private val MINUTES = 0 until 24 * 60

        fun parse(json: String): SubPrefs = try {
            ZenJson.decodeFromString(serializer(), json).checked()
        } catch (_: Exception) {
            SubPrefs()
        }
    }
}
