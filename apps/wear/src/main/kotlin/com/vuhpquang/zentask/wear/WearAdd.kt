package com.vuhpquang.zentask.wear

import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter

/** The day a task added on the watch is due. */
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
data class WearList(val id: String, val emoji: String, val name: String)

object WearLists {
    /** What the watch offers, in this order: the first open list whose name (emoji and spaces aside) starts with one of these. */
    private val wanted = listOf("personal", "work")

    /**
     * Personal and Work, matched by name ("🏠Personal", "🏢Works"). Lists that are archived, trashed or notes
     * don't count. Neither found → Inbox, so Add task always has somewhere to go.
     */
    fun pick(projects: List<Project>): List<WearList> {
        val open = projects
            .filter { !it.deleted && !it.closed && it.trashedAt == null && it.kind == Project.KIND_TASK }
            .sortedBy { it.sortOrder }
        val found = wanted.mapNotNull { key -> open.firstOrNull { letters(it.name).startsWith(key) } }
        return found.ifEmpty { listOf(Project(id = Project.INBOX_ID, name = "Inbox", isInbox = true)) }.map(::toWearList)
    }

    fun toWearList(p: Project): WearList {
        val name = p.name.trim()
        val start = name.indexOfFirst { it.isLetterOrDigit() }
        if (start <= 0) return WearList(p.id, "", name)
        return WearList(p.id, name.substring(0, start).trim(), name.substring(start).trim())
    }

    private fun letters(s: String) = s.filter { it.isLetterOrDigit() }.lowercase()
}
