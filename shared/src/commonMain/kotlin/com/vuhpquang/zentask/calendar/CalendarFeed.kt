package com.vuhpquang.zentask.calendar

import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * The dated tasks CalSlide (the owner's read-only calendar viewer) shows: lists plus one item per task or
 * repeat occurrence inside a window around today. The JSON file written from this is a file format
 * (version 1): add fields, never rename. Pure.
 */
object CalendarFeed {
    data class FeedList(val id: String, val name: String, val color: String?)

    data class FeedItem(
        val id: String,
        val taskId: String,
        val listId: String,
        val title: String,
        val start: Long,
        val end: Long,
        val allDay: Boolean,
        val done: Boolean,
    )

    data class Feed(val lists: List<FeedList>, val items: List<FeedItem>)

    private val OPTIONS = CalendarViewOptions(
        showCompleted = true, showHabits = false, showCountdowns = false, showChecklist = false,
        showFocus = false, showRepeats = true, colorBy = "list",
    )

    fun build(tasks: List<Task>, projects: List<Project>, today: LocalDate, zone: TimeZone, back: Int = 90, ahead: Int = 365): Feed {
        val live = projects.filter { !it.deleted && it.trashedAt == null && it.id != Project.INBOX_ID && !it.isInbox }
        val inbox = projects.firstOrNull { it.id == Project.INBOX_ID && !it.deleted }
        val lists = (listOf(FeedList(Project.INBOX_ID, inbox?.name?.ifBlank { null } ?: "Inbox", inbox?.color)) +
            live.map { FeedList(it.id, it.name, it.color) }).distinctBy { it.id }
        val known = lists.mapTo(HashSet()) { it.id }

        val first = today.minus(back, DateTimeUnit.DAY)
        val days = CalendarQueries.days(
            events = emptyList(), sources = emptyList(), accounts = emptyList(), tasks = tasks.filter { it.projectId in known },
            first = first, count = back + ahead + 1, zone = zone, hidden = emptySet(), options = OPTIONS, projects = projects,
        )
        val taskById = tasks.associateBy { it.id }
        val seen = HashSet<String>()
        val items = ArrayList<FeedItem>()
        for (day in days) {
            for (e in day.allDay + day.timed.map { it.entry }) {
                if (e.kind != "task" && e.kind != "repeat") continue
                val taskId = e.taskId ?: e.id
                val task = taskById[taskId] ?: continue
                val id = if (e.kind == "repeat") e.id else "${e.id}@${e.start}"
                if (!seen.add(id)) continue
                items += FeedItem(id, taskId, task.projectId, e.title, e.start, e.end, e.allDay, e.done)
            }
        }
        items.sortWith(compareBy({ it.start }, { it.id }))
        return Feed(lists, items)
    }
}
