package com.vuhpquang.zentask.android

import android.content.SharedPreferences
import com.vuhpquang.zentask.android.ui.SubAddDraft
import com.vuhpquang.zentask.android.ui.SubAddDraft.Companion.moved
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.subs.SubPlan
import com.vuhpquang.zentask.subs.SubscriptionDraftText
import com.vuhpquang.zentask.subs.SubscriptionParser
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A subscription while it is typed: words and tiles together. */
class SubAddDraftTest {
    private val today = LocalDate(2027, 1, 1)
    private fun SubAddDraft.parsed(): SubscriptionDraftText = SubscriptionParser.parse(text, today, "VND", ignored)
    private fun SubAddDraft.now() = values(parsed())!!

    @Test fun theLineFillsTheTiles() {
        val v = SubAddDraft("Netflix 260k on the 14th every month").now()
        assertEquals("Netflix", v.name); assertEquals(260_000_000L, v.amount); assertEquals(20270114, v.day); assertEquals(14, v.dayOfMonth)
        assertTrue(v.daySaid && v.everySaid && !v.paysSaid && !v.free && v.ready)
    }

    @Test fun aTileTakesItsWordsOutOfTheLine() {
        val d = SubAddDraft("Netflix 260k on the 14th every month")
        val day = d.pickDay(d.parsed(), 20270120, free = false)
        assertEquals("Netflix 260k every month", day.text); assertEquals(20270120, day.now().day); assertEquals(0, day.now().dayOfMonth)
        val every = day.pickEvery(day.parsed(), 2, SubTerm.WEEK)
        assertEquals("Netflix 260k", every.text); assertEquals(2 to SubTerm.WEEK, every.now().let { it.every to it.unit })
        val none = every.pickAmount(every.parsed(), null)
        assertEquals("Netflix", none.text); assertNull(none.now().amount)
    }

    @Test fun whatIsTypedLaterWinsOverATile() {
        val d = SubAddDraft("Gym", day = 20270120, every = 3, unit = SubTerm.MONTH, amount = 5_000L)
        assertEquals(20270120, d.now().day)
        val typed = d.typed("Gym 600k weekly tomorrow", d.parsed())
        assertEquals(600_000_000L, typed.now().amount); assertEquals(SubTerm.WEEK, typed.now().unit); assertEquals(20270102, typed.now().day)
    }

    @Test fun aTrialIsFreeUntilItsDay() {
        val typed = SubAddDraft("Notion free until 16/1").now()
        assertTrue(typed.free); assertEquals(20270116, typed.day)
        val d = SubAddDraft("Notion")
        val picked = d.pickDay(d.parsed(), 20270116, free = true)
        val made = picked.draft(picked.now(), SubPlan())
        assertEquals(20270116, made.trialEnds); assertEquals("Notion", made.name)
        val next = picked.pickDay(picked.parsed(), 20270116, free = false)
        assertNull(next.draft(next.now(), SubPlan()).trialEnds)
    }

    @Test fun anotherCurrencyIsAskedAboutAndACardNumberRefused() {
        val d = SubAddDraft("ChatGPT $20")
        assertNotNull(d.now().question); assertNull(d.now().amount)
        val answered = d.pickAmount(d.parsed(), 500_000_000L)
        assertEquals("ChatGPT", answered.text); assertNull(answered.now().question); assertEquals(500_000_000L, answered.now().amount)
        assertFalse(SubAddDraft("Visa 4111 1111 1111 1111").now().ready)
        assertFalse(SubAddDraft("260k monthly").now().ready)
    }

    @Test fun backspaceTakesTheWashAwayFirst() {
        val d = SubAddDraft("Movie monthly")
        val once = d.typed("Movie monthl", d.parsed())
        assertEquals("Movie monthly", once.text); assertEquals(setOf(6), once.ignored); assertEquals("Movie monthly", once.now().name)
        val twice = once.typed("Movie monthl", once.parsed())
        assertEquals("Movie monthl", twice.text); assertEquals(setOf(6), twice.ignored)
    }

    @Test fun dismissedWordsKeepTheirPlace() {
        assertEquals(setOf(10), moved(setOf(6), "Movie monthly", "The Movie monthly"))
        assertEquals(setOf(6), moved(setOf(6), "Movie monthly", "Movie monthly 50k"))
        assertEquals(emptySet(), moved(setOf(6), "Movie monthly", "Movie monthlyx"))
        assertEquals(emptySet(), moved(setOf(6), "Movie monthly", ""))
    }

    @Test fun whatIsLeftIsThereAfterARestart() {
        val prefs = FakePrefs()
        val d = SubAddDraft("Spotify", setOf(3), 20270120, true, 2, SubTerm.YEAR, SubTerm.HAND, 59_000_000L, "card1", listOf("Linh", "Minh"), "music", "green")
        d.save(prefs)
        assertEquals(d, SubAddDraft.of(prefs, 20270101))
        // The day went by; "free" says nothing without it.
        assertEquals(d.copy(day = null, free = false), SubAddDraft.of(prefs, 20270121))
        SubAddDraft("Plain").save(prefs)
        assertEquals(SubAddDraft("Plain"), SubAddDraft.of(prefs, 20270101))
        SubAddDraft("", people = listOf("Linh")).save(prefs)
        assertEquals(SubAddDraft(), SubAddDraft.of(prefs, 20270101))
    }

    @Test fun aCardNumberIsNeverKept() {
        val prefs = FakePrefs()
        for (d in listOf(SubAddDraft("Visa 4111 1111 1111 1111"), SubAddDraft("Netflix", people = listOf("Linh", "4111-1111-1111-1111")))) {
            SubAddDraft("Netflix").save(prefs)
            d.save(prefs)
            assertTrue(prefs.all.isEmpty())
        }
    }
}

/** Preferences in memory. */
internal class FakePrefs : SharedPreferences {
    private val map = mutableMapOf<String, Any?>()
    override fun getAll(): MutableMap<String, *> = map
    override fun getString(key: String, def: String?): String? = map[key] as String? ?: def
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, def: MutableSet<String>?): MutableSet<String>? = map[key] as MutableSet<String>? ?: def
    override fun getInt(key: String, def: Int): Int = map[key] as Int? ?: def
    override fun getLong(key: String, def: Long): Long = map[key] as Long? ?: def
    override fun getFloat(key: String, def: Float): Float = map[key] as Float? ?: def
    override fun getBoolean(key: String, def: Boolean): Boolean = map[key] as Boolean? ?: def
    override fun contains(key: String): Boolean = key in map
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = mutableMapOf<String, Any?>()
        private var clears = false
        private fun put(key: String, value: Any?): SharedPreferences.Editor { changes[key] = value; return this }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: MutableSet<String>?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = put(key, null)
        override fun clear(): SharedPreferences.Editor { clears = true; return this }
        override fun commit(): Boolean { if (clears) map.clear(); for ((k, v) in changes) if (v == null) map.remove(k) else map[k] = v; return true }
        override fun apply() { commit() }
    }
}
