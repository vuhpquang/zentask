package com.vuhpquang.zentask.wear

/** What the tiles and the complication show, worked out from [WearToday]. Pure, so it is unit tested. */
data class WearGlance(
    val left: Int,
    val done: Int,
    val streak: Int,
    /** Today tile rows: overdue first, at most [ROWS]. */
    val rows: List<GlanceRow>,
    /** Quick add tile circles: the first [QUICK_LISTS] lists (Personal and Works first), More is added by the tile. */
    val quickLists: List<WearList>,
    val nextTitle: String?,
    val nextLabel: String?,
    val nextTaskId: String? = null,
) {
    data class GlanceRow(val taskId: String, val title: String, val label: String?, val overdue: Boolean)

    val total: Int get() = left + done

    /** Share of today's tasks done (0 when there were none). */
    val progress: Float get() = if (total == 0) 0f else done.toFloat() / total

    companion object {
        const val ROWS = 3
        const val QUICK_LISTS = 3

        fun of(t: WearToday): WearGlance {
            val overdueIds = t.overdue.map { it.task.id }.toSet()
            val next = t.next
            return WearGlance(
                left = t.left,
                done = t.doneToday,
                streak = t.streak,
                rows = t.ordered.take(ROWS).map { r ->
                    GlanceRow(r.task.id, r.task.title.ifBlank { "Untitled" }, r.label, r.task.id in overdueIds)
                },
                quickLists = t.lists.take(QUICK_LISTS),
                nextTitle = next?.task?.title?.ifBlank { "Untitled" },
                nextLabel = next?.let { r -> if (r.task.id in overdueIds) "Overdue" else r.label?.let { "Next · $it" } ?: "Next" },
                nextTaskId = next?.task?.id,
            )
        }
    }
}

/**
 * Tile taps that act without opening the app come back as the tile request's last clickable id. Each id carries
 * the time the tile was drawn, so a later redraw that still reports the same id doesn't tick a second task (a
 * repeating task would otherwise jump twice).
 */
object TileClicks {
    private const val DONE = "done"

    fun done(taskId: String, drawnAt: Long): String = "$DONE|$taskId|$drawnAt"

    /** The task to complete for [clickId], unless it isn't a tick or was [handled] already. */
    fun taskToComplete(clickId: String?, handled: String?): String? {
        if (clickId == null || clickId == handled) return null
        val parts = clickId.split('|')
        return if (parts.size == 3 && parts[0] == DONE && parts[1].isNotEmpty()) parts[1] else null
    }
}
