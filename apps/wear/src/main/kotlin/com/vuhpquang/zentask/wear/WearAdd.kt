package com.vuhpquang.zentask.wear

import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** The day a task added on the watch is due, picked on the day screen. */
enum class WearDay {
    TODAY, TOMORROW, NONE;

    /** The filter whose defaults [com.vuhpquang.zentask.tasks.TaskActions.create] applies (null = no date). */
    val filter: TaskFilter?
        get() = when (this) {
            TODAY -> TaskFilter.Smart(SmartList.TODAY)
            TOMORROW -> TaskFilter.Smart(SmartList.TOMORROW)
            NONE -> null
        }
}

/** A list the watch offers in Add task: its id, the leading emoji (if any) and the name without it. */
data class WearList(val id: String, val emoji: String, val name: String, val pinned: Boolean = false)

object WearLists {
    /** Pinned to the top, in this order: the first open list whose name (emoji and spaces aside) starts with one of these. */
    private val pinnedKeys = listOf("personal", "work")

    /**
     * Every open task list: Personal and Work first ("🏠Personal", "🏢Works", matched by name), then the others in
     * the app's order, Inbox last. Archived, trashed and note lists don't count. Inbox is always there.
     */
    fun pick(projects: List<Project>): List<WearList> {
        val open = projects
            .filter { !it.deleted && !it.closed && it.trashedAt == null && it.kind == Project.KIND_TASK && it.id != Project.INBOX_ID && !it.isInbox }
            .sortedBy { it.sortOrder }
        val pinned = pinnedKeys.mapNotNull { key -> open.firstOrNull { letters(it.name).startsWith(key) } }.distinct()
        val inbox = projects.firstOrNull { it.id == Project.INBOX_ID } ?: Project(id = Project.INBOX_ID, name = "Inbox", isInbox = true)
        return pinned.map { toWearList(it).copy(pinned = true) } +
            (open - pinned.toSet()).map(::toWearList) +
            toWearList(inbox).let { if (it.name.isBlank()) it.copy(name = "Inbox") else it }
    }

    fun toWearList(p: Project): WearList {
        val name = p.name.trim()
        val start = name.indexOfFirst { it.isLetterOrDigit() }
        if (start <= 0) return WearList(p.id, "", name)
        return WearList(p.id, name.substring(0, start).trim(), name.substring(start).trim())
    }

    private fun letters(s: String) = s.filter { it.isLetterOrDigit() }.lowercase()
}

/** Short date words for the small screen. Pure: the clock and zone are parameters. */
object WearLabels {
    /** "Today", "Tomorrow", "Sat 20 Dec", with " · 17:00" for a timed task; "No date" without one. */
    fun due(due: Long?, allDay: Boolean, now: Instant, zone: TimeZone): String {
        if (due == null) return "No date"
        val at = Instant.fromEpochMilliseconds(due).toLocalDateTime(zone)
        val today = now.toLocalDateTime(zone).date
        val day = when (at.date) {
            today -> "Today"
            today.plus(1, DateTimeUnit.DAY) -> "Tomorrow"
            else -> "${weekday(at.date.dayOfWeek)} ${at.date.day} ${month(at.date)}"
        }
        return if (allDay) day else "$day · ${time(due, zone)}"
    }

    /** "HH:mm" of [millis] in [zone]. */
    fun time(millis: Long, zone: TimeZone): String {
        val t = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone)
        return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
    }

    /** For an overdue task due on [day]: "Yesterday", "3 days ago". */
    fun overdue(day: LocalDate, today: LocalDate): String {
        val n = day.daysUntil(today)
        return if (n <= 1) "Yesterday" else "$n days ago"
    }

    private fun weekday(d: DayOfWeek) = when (d) {
        DayOfWeek.MONDAY -> "Mon"
        DayOfWeek.TUESDAY -> "Tue"
        DayOfWeek.WEDNESDAY -> "Wed"
        DayOfWeek.THURSDAY -> "Thu"
        DayOfWeek.FRIDAY -> "Fri"
        DayOfWeek.SATURDAY -> "Sat"
        DayOfWeek.SUNDAY -> "Sun"
    }

    private fun month(d: LocalDate) =
        listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[d.month.ordinal]
}
