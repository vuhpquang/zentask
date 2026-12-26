package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.model.ZenJson
import kotlinx.serialization.Serializable

/** Which days (ISO, 1 = Monday … 7) and hours (minutes after midnight) times may be suggested in. */
@Serializable
data class SuggestHours(
    val days: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val from: Int = 8 * 60,
    val to: Int = 21 * 60,
) {
    fun withDay(day: Int, on: Boolean): SuggestHours = copy(days = (if (on) days + day else days - day).distinct().sorted())

    /** Moving the start past the end pushes the end along (at least an hour of room). */
    fun withFrom(minute: Int): SuggestHours = minute.coerceIn(0, DAY - HOUR).let { copy(from = it, to = maxOf(to, it + HOUR)) }

    fun withTo(minute: Int): SuggestHours = minute.coerceIn(HOUR, DAY).let { copy(to = it, from = minOf(from, it - HOUR)) }

    /** "Every day", "Mon – Fri", "Sat, Sun", "No days". */
    fun daysLabel(): String = when {
        days.size == 7 -> "Every day"
        days.isEmpty() -> "No days"
        days.size > 2 && days.last() - days.first() == days.size - 1 -> "${NAMES[days.first() - 1]} – ${NAMES[days.last() - 1]}"
        else -> days.joinToString(", ") { NAMES[it - 1] }
    }

    fun label(): String = if (days.isEmpty()) daysLabel() else "${daysLabel()} · ${Durations.clock(from)} – ${Durations.clock(to)}"

    private companion object {
        const val DAY = 24 * 60
        const val HOUR = 60
        val NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    }
}

/**
 * Settings → Timeline, synced (one `Preference` row, [KEY]): block lengths, and when times are suggested. The hours only
 * limit suggestions; a task can be dragged to any time. Older or broken JSON decodes to the defaults.
 */
@Serializable
data class TimelinePrefs(
    /** Length of a suggested block. */
    val suggestMinutes: Int = 30,
    /** Length a task gets when it is put on the timeline by hand. */
    val dropMinutes: Int = 15,
    /** All lists. */
    val hours: SuggestHours = SuggestHours(),
    /** Lists with their own hours, by project id (`inbox` too); the others use [hours]. */
    val lists: Map<String, SuggestHours> = emptyMap(),
    val keepLunch: Boolean = true,
    val lunchFrom: Int = 12 * 60,
    val lunchTo: Int = 13 * 60,
    /** Lists kept out of Today's Suggestions card, by project id. Doesn't touch "Suggest times" ([lists] does). */
    val noSuggestions: List<String> = emptyList(),
) {
    fun suggestsFrom(projectId: String): Boolean = projectId !in noSuggestions

    fun withSuggestions(projectId: String, on: Boolean): TimelinePrefs =
        copy(noSuggestions = if (on) noSuggestions - projectId else (noSuggestions + projectId).distinct())

    fun hoursFor(projectId: String): SuggestHours = lists[projectId] ?: hours

    fun ownHours(projectId: String): SuggestHours? = lists[projectId]

    fun withSuggestMinutes(minutes: Int): TimelinePrefs = copy(suggestMinutes = minutes)
    fun withDropMinutes(minutes: Int): TimelinePrefs = copy(dropMinutes = minutes)
    fun withLunch(on: Boolean): TimelinePrefs = copy(keepLunch = on)

    /** Hours of one list (null = back to the All lists hours), or of all lists when [projectId] is null. */
    fun withHours(projectId: String?, value: SuggestHours?): TimelinePrefs = when {
        projectId == null -> copy(hours = value ?: SuggestHours())
        value == null -> copy(lists = lists - projectId)
        else -> copy(lists = lists + (projectId to value))
    }

    fun encode(): String = ZenJson.encodeToString(serializer(), this)

    companion object {
        const val KEY = "timeline"
        val LENGTHS = listOf(15, 30, 45, 60)

        fun parse(json: String): TimelinePrefs = try {
            ZenJson.decodeFromString(serializer(), json)
        } catch (_: Exception) {
            TimelinePrefs()
        }
    }
}

object Durations {
    /** "15 min", "1 h", "1 h 30". */
    fun label(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')}"
    }

    /** Minutes after midnight as "09:30" (1440 = "24:00"). */
    fun clock(minute: Int): String = "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"
}
