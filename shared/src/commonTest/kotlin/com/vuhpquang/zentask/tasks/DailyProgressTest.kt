package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DailyProgressTest {
    private val zone = TimeZone.of("Asia/Ho_Chi_Minh")
    private val now = LocalDateTime.parse("2026-12-21T18:00").toInstant(zone) // Monday
    private var n = 0
    private fun done(day: String, count: Int = 1) = (1..count).map {
        Task(id = "t${n++}", title = "x", status = TaskStatus.COMPLETED, completedAt = LocalDateTime.parse("${day}T10:00").toInstant(zone).toEpochMilliseconds())
    }

    @Test
    fun streakCountsActiveDaysAndTodayDoesNotBreakIt() {
        val tasks = done("2026-12-18") + done("2026-12-19") + done("2026-12-20")
        val p = DailyProgress.of(tasks, 1, now, zone)
        assertEquals(3, p.streak, "today has nothing yet: yesterday keeps the streak")
        assertFalse(p.goalMet)
        assertFalse(p.isRecord, "not celebrated until today is done")
        val q = DailyProgress.of(tasks + done("2026-12-21"), 1, now, zone)
        assertEquals(4, q.streak)
        assertTrue(q.isRecord)
        assertEquals(4, q.best)
    }

    @Test
    fun aGoalOfTwoNeedsTwoTasksADay() {
        val tasks = done("2026-12-19", 2) + done("2026-12-20", 1) + done("2026-12-21", 3)
        val p = DailyProgress.of(tasks, 2, now, zone)
        assertEquals(1, p.streak, "the 20th had only one")
        assertEquals(3, p.doneToday)
        assertTrue(p.goalMet)
    }

    @Test
    fun noRecordWhileBelowAnOlderRun() {
        val old = done("2026-12-01") + done("2026-12-02") + done("2026-12-03") + done("2026-12-04")
        val p = DailyProgress.of(old + done("2026-12-20") + done("2026-12-21"), 1, now, zone)
        assertEquals(2, p.streak)
        assertEquals(4, p.best)
        assertFalse(p.isRecord)
    }

    @Test
    fun weekAndMonth() {
        val p = DailyProgress.of(done("2026-12-03", 2) + done("2026-12-21") + done("2026-11-30"), 1, now, zone)
        assertEquals(7, p.week.size)
        assertEquals(20261221, p.week.first().stamp, "weeks start on Monday")
        assertEquals(1, p.activeThisWeek)
        assertTrue(p.week.drop(1).all { it.future })
        assertEquals(31, p.month.size)
        assertEquals(3, p.monthTotal, "November isn't counted")
        assertEquals(20261203, p.busiest?.stamp)
        val nov = DailyProgress.of(done("2026-11-30"), 1, now, zone, LocalDate(2026, 11, 5))
        assertEquals(30, nov.month.size)
        assertEquals(1, nov.monthTotal)
    }
}
