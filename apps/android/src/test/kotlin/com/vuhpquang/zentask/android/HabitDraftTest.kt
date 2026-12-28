package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.HabitDraft
import com.vuhpquang.zentask.android.ui.HabitPresets
import com.vuhpquang.zentask.android.ui.Repeat
import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.notify.RuleKind
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HabitDraftTest {
    private val today = LocalDate(2026, 12, 28)
    private val kinds = listOf(Habit.KIND_BUILD, Habit.KIND_QUIT, Habit.KIND_LIMIT, Habit.KIND_CHORE, Habit.KIND_GOAL, Habit.KIND_TRACK)

    @Test
    fun sixReadyPresetsPerKindWithDrawnIcons() {
        val icons = HabitIcons.ALL.map { it.id }.toSet()
        for (k in kinds) {
            val all = HabitPresets.of(k, today)
            assertEquals(6, all.size, k)
            for (p in all) {
                assertTrue(p.draft.iconId in icons, "${p.name}: ${p.draft.iconId}")
                assertTrue(p.draft.tone in HabitIcons.TONES, p.name)
                assertTrue(p.draft.ready && p.draft.kind == k, p.name)
            }
        }
    }

    @Test
    fun everyPresetSurvivesSavingAndReopening() {
        for (k in kinds) for (p in HabitPresets.of(k, today)) {
            val saved = p.draft.on(Habit(id = "h"))
            assertEquals(saved, HabitDraft.of(saved).on(saved), p.name)
        }
    }

    @Test
    fun olderClientsKeepAnEmojiAndAColour() {
        val h = HabitPresets.of(Habit.KIND_BUILD, today).first().draft.on(Habit(id = "h"))
        assertEquals(HabitIcons.emojiFor(h.iconId!!), h.icon)
        assertEquals(HabitIcons.TONE_HEX[h.tone], h.color)
    }

    @Test
    fun turningIntoAHabitToStopKeepsOnlyTheEveningQuestion() {
        val old = Habit(id = "h", name = "News", reminders = listOf("08:00"), placeId = "p", remindWhen = "{}")
        val h = HabitDraft.of(old).copy(kind = Habit.KIND_QUIT, askAt = "22:00").on(old)
        assertEquals(listOf("22:00"), h.reminders)
        assertNull(h.placeId); assertNull(h.remindWhen)
        assertEquals(emptyList(), HabitDraft.of(h).copy(kind = Habit.KIND_BUILD).on(h).reminders)
    }

    @Test
    fun anotherKindKeepsAnOwnName() {
        val mine = HabitDraft(name = "Piano", iconId = "music", tone = "blue")
        val turned = mine.turn(Habit.KIND_CHORE, HabitPresets.of(Habit.KIND_CHORE, today), own = true)
        assertEquals("Piano" to "music", turned.name to turned.iconId)
        assertEquals("Epic free games", mine.turn(Habit.KIND_CHORE, HabitPresets.of(Habit.KIND_CHORE, today), own = false).name)
    }

    @Test
    fun aPlaceIsOnlyUsedWhenThereIsOne() {
        fun kindsOf(home: String?) = HabitPresets.of(Habit.KIND_CHORE, today, home).flatMap { it.draft.reminder.cards.flatten() }.map { it.k }
        assertTrue(RuleKind.PLACE !in kindsOf(null))
        assertTrue(RuleKind.PLACE in kindsOf("home"))
    }

    @Test
    fun repeatsAreWrittenTheWayTheyAreRead() {
        for (r in listOf(Repeat.Days(setOf(1, 3, 5)), Repeat.Days(Repeat.ALL_DAYS), Repeat.Every(3), Repeat.Week(3), Repeat.Month(2))) assertEquals(r, Repeat.of(r.rule()))
        assertEquals(Repeat.Every(7), Repeat.of(Repeat.counted(Repeat.Days(setOf(4)).rule(), last = true, weekday = 4)))
        assertEquals(Repeat.Days(setOf(4)), Repeat.of(Repeat.counted(Repeat.Every(7).rule(), last = false, weekday = 4)))
    }
}
