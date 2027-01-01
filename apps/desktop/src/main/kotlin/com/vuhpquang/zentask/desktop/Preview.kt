package com.vuhpquang.zentask.desktop

import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Development only (`ZENTASK_DESKTOP_PREVIEW=1`): a throwaway database with made-up tasks and habits and no sign-in, so the
 * screens can be looked at without the owner's server or data. An installed copy does it too: that is how the installers are
 * tried (`scripts/desktop/`).
 */
internal object Preview {
    val enabled: Boolean get() = System.getenv("ZENTASK_DESKTOP_PREVIEW") == "1"

    /** `ZENTASK_DESKTOP_OPEN=about`: a preview that starts with About open. */
    val opensAbout: Boolean get() = enabled && System.getenv("ZENTASK_DESKTOP_OPEN") == "about"

    /**
     * New each time, or with `ZENTASK_DESKTOP_DATA_DIR` the one of that folder, kept as it is: so a try can look at the data
     * an older version left there, without signing in.
     */
    fun database(): File {
        System.getenv("ZENTASK_DESKTOP_DATA_DIR")?.takeIf { it.isNotBlank() }?.let { return File(it, "zentask.db") }
        val dir = File(System.getProperty("java.io.tmpdir"), "zentask-preview").apply { mkdirs() }
        return File(dir, "preview.db").apply { delete() }
    }

    private fun millis(d: LocalDate, t: LocalTime) = d.atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun seed(core: ZenTaskCore) {
        val today = TaskFilter.Smart(SmartList.TODAY)
        val projects = core.store.list(EntityTypes.project)
        fun add(title: String) = core.quickAdd(title, today, projects, emptySet())!!.id

        // Timed rows for the Schedule.
        val plan = add("Plan the day")
        val standup = add("Standup")
        val notes = add("Write release notes")
        val review = add("Review the TechDay slides !high")
        core.placeOnTimeline(plan, millis(LocalDate.now(), LocalTime.of(8, 30)), millis(LocalDate.now(), LocalTime.of(8, 45)))
        core.placeOnTimeline(standup, millis(LocalDate.now(), LocalTime.of(9, 0)), millis(LocalDate.now(), LocalTime.of(9, 15)))
        core.placeOnTimeline(notes, millis(LocalDate.now(), LocalTime.of(10, 30)), millis(LocalDate.now(), LocalTime.of(11, 0)))
        core.placeOnTimeline(review, millis(LocalDate.now(), LocalTime.of(14, 0)), millis(LocalDate.now(), LocalTime.of(15, 0)))

        // Any time, and two overdue tasks.
        add("Update the CV")
        add("Check the savings rate")
        listOf("Apply the dynamic UI flow", "Take photos of the keepsakes").forEach { title ->
            val id = add(title)
            val yesterday = LocalDate.now().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            core.actions.setDue(id, yesterday, allDay = true)
        }

        // Done today.
        listOf(add("Book the dentist"), add("Send the TechDay agenda")).forEach { core.actions.complete(it) }

        // Habits.
        val h1 = core.habitActions.create("Read 20 pages", null, "#5357D6", Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "FREQ=DAILY")
        core.habitActions.create("Drink water", null, "#4FB3A6", Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "FREQ=DAILY")
        core.habitActions.create("Meditate", null, "#9479E0", Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "FREQ=WEEKLY;TT_TIMES=3")
        core.habitActions.create("Vào PMP mỗi tuần", null, "#E39A52", Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "FREQ=MONTHLY;TT_TIMES=2")
        core.habitCheckIn(h1.id, core.todayStamp())
    }
}
