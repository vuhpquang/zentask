package com.vuhpquang.zentask.android.ui

import android.content.SharedPreferences
import com.vuhpquang.zentask.subs.CardName
import com.vuhpquang.zentask.subs.SubDraft
import com.vuhpquang.zentask.subs.SubPlan
import com.vuhpquang.zentask.subs.SubscriptionDraftText
import com.vuhpquang.zentask.subs.SubscriptionDraftText.Kind

/**
 * A subscription while it is being added: the line, and what was picked in the tiles. Typed words win over a tile; picking in a
 * tile takes the words typed for it out of the line. Pure, so it can be tested without a screen.
 */
internal data class SubAddDraft(
    val text: String = "",
    /** Where washed words start that were said to be part of the name. */
    val ignored: Set<Int> = emptySet(),
    /** yyyyMMdd: the next date, or the day it stops being free. */
    val day: Int? = null,
    val free: Boolean = false,
    val every: Int? = null,
    val unit: String? = null,
    val pays: String? = null,
    val amount: Long? = null,
    val cardId: String? = null,
    val people: List<String> = emptyList(),
    val iconId: String? = null,
    val tone: String? = null,
) {
    /** The line was changed to [new]. Backspace right after a washed word keeps the word and takes the wash away. */
    fun typed(new: String, parsed: SubscriptionDraftText?): SubAddDraft {
        val clean = new.replace('\n', ' ')
        val washed = parsed?.tokens?.firstOrNull { it.end <= text.length && clean.length == text.length - 1 && text.removeRange(it.end - 1, it.end) == clean }
        if (washed != null) return copy(ignored = ignored + washed.start)
        return copy(text = clean, ignored = moved(ignored, text, clean))
    }

    /** Without the words of these [kinds], for the value picked in a tile. */
    private fun without(parsed: SubscriptionDraftText?, vararg kinds: Kind): SubAddDraft {
        var out = this
        for (t in parsed?.tokens.orEmpty().filter { it.kind in kinds }.sortedByDescending { it.start }) {
            val left = out.text.substring(0, t.start).trimEnd()
            val right = out.text.substring(t.end.coerceAtMost(out.text.length)).trimStart()
            val cut = if (left.isEmpty() || right.isEmpty()) left + right else "$left $right"
            out = out.copy(text = cut, ignored = moved(out.ignored, out.text, cut))
        }
        return out
    }

    fun pickDay(parsed: SubscriptionDraftText?, day: Int, free: Boolean) = without(parsed, Kind.DATE, Kind.TRIAL).copy(day = day, free = free)
    fun pickEvery(parsed: SubscriptionDraftText?, every: Int, unit: String) = without(parsed, Kind.REPEAT).copy(every = every, unit = unit)
    fun pickPays(parsed: SubscriptionDraftText?, pays: String) = without(parsed, Kind.PAYS).copy(pays = pays)
    fun pickAmount(parsed: SubscriptionDraftText?, amount: Long?) = without(parsed, Kind.AMOUNT, Kind.FOREIGN).copy(amount = amount)

    /** What the tiles show and what is added. */
    fun values(parsed: SubscriptionDraftText?): SubAddValues? {
        val p = parsed ?: return null
        fun said(vararg kinds: Kind) = p.tokens.any { it.kind in kinds }
        val typedTrial = p.trialEnds != null
        val typedDay = said(Kind.DATE)
        val own = day.takeIf { !typedTrial && !typedDay }
        return SubAddValues(
            name = p.name, day = own ?: p.trialEnds ?: p.from, free = if (own != null) free else typedTrial, daySaid = typedTrial || typedDay || own != null,
            every = if (said(Kind.REPEAT)) p.every else every ?: p.every, unit = if (said(Kind.REPEAT)) p.unit else unit ?: p.unit, everySaid = said(Kind.REPEAT) || every != null,
            pays = if (said(Kind.PAYS)) p.pays else pays ?: p.pays, paysSaid = said(Kind.PAYS) || pays != null,
            amount = if (said(Kind.AMOUNT)) p.amount else amount,
            // The day of the month the words said (the 31st), unless another day was picked.
            dayOfMonth = if (own == null) p.plan.day else 0,
            question = p.foreignQuestion, refused = p.cardNumber,
        )
    }

    fun draft(v: SubAddValues, plan: SubPlan): SubDraft =
        SubDraft(v.name, plan.copy(amount = v.amount, every = v.every, unit = v.unit, day = v.dayOfMonth, pays = v.pays), v.day, v.day.takeIf { v.free }, cardId, iconId, tone, people = people)

    /** A card number is never kept, here as little as in a subscription. */
    private val holdsNumber: Boolean get() = CardName.holdsNumber(text) || people.any(CardName::holdsNumber)

    fun save(prefs: SharedPreferences) = if (holdsNumber) prefs.edit().clear().apply() else prefs.edit().clear().putString("text", text).putString("ignored", ignored.joinToString(",")).putInt("day", day ?: 0).putBoolean("free", free)
        .putInt("every", every ?: 0).putString("unit", unit).putString("pays", pays).putLong("amount", amount ?: -1).putString("cardId", cardId)
        .putString("people", people.joinToString("\n")).putString("iconId", iconId).putString("tone", tone).apply()

    companion object {
        /** What was left in the card, without a day that has gone by since. */
        fun of(prefs: SharedPreferences, today: Int): SubAddDraft {
            val text = prefs.getString("text", "").orEmpty()
            if (text.isBlank()) return SubAddDraft()
            val day = prefs.getInt("day", 0).takeIf { it >= today }
            return SubAddDraft(
                text, prefs.getString("ignored", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet(), day, day != null && prefs.getBoolean("free", false),
                prefs.getInt("every", 0).takeIf { it > 0 }, prefs.getString("unit", null), prefs.getString("pays", null), prefs.getLong("amount", -1).takeIf { it >= 0 },
                prefs.getString("cardId", null), prefs.getString("people", "").orEmpty().split('\n').filter { it.isNotBlank() }, prefs.getString("iconId", null), prefs.getString("tone", null),
            )
        }

        /** The offsets after the text changed from [old] to [new]; those whose word was changed are forgotten. */
        internal fun moved(offsets: Set<Int>, old: String, new: String): Set<Int> {
            if (offsets.isEmpty() || old == new) return offsets
            val head = old.commonPrefixWith(new).length
            val tail = old.substring(head).commonSuffixWith(new.substring(head)).length
            val end = old.length - tail
            return offsets.mapNotNull { at ->
                val word = old.indexOf(' ', at).let { if (it < 0) old.length else it }
                when {
                    head > word || head == word && new.getOrNull(head)?.isWhitespace() != false -> at
                    end <= at -> at + new.length - old.length
                    // While it is being deleted it stays a part of the name; typed on, it is read again.
                    new.length < old.length && head > at -> at
                    else -> null
                }
            }.toSet()
        }
    }
}

/** The values of a [SubAddDraft], words and tiles together. "Said" = not just what it is when nothing is said. */
internal data class SubAddValues(
    val name: String, val day: Int, val free: Boolean, val daySaid: Boolean, val every: Int, val unit: String, val everySaid: Boolean, val pays: String, val paysSaid: Boolean,
    val amount: Long?, val dayOfMonth: Int, /** "How much is $20 in ₫?" */ val question: String?, /** A card number was typed. */ val refused: Boolean,
) {
    val ready: Boolean get() = name.isNotBlank() && !refused
}
