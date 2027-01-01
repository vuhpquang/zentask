package com.vuhpquang.zentask.android

import android.content.Context
import android.content.SharedPreferences
import com.vuhpquang.zentask.android.ui.ListPick
import com.vuhpquang.zentask.tasks.TaskIndex
import java.time.LocalDate

/**
 * How the owner left the app, kept on this phone across restarts (prefs `zentask.view`): the tab, the calendar's view,
 * the open list, folded groups, half-typed quick-add text. Synced options (sort, group, calendar view options) live in the core.
 */
class ViewState(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("zentask.view", Context.MODE_PRIVATE))

    /** An `Area` name. */
    var area: String by text("area", "Today")
    /** A calendar mode name (Day, 3 days, Week, Month, List), as picked in its menu. */
    var calendarMode: String by text("calendar.mode", "WEEK")
    /** What the Lists tab shows: "home" or a [ListPick] key. */
    var listPick: String by text("lists.pick", LISTS_HOME)
    /** Text left in the quick-add sheet of 0.21 and older; the add card takes it over once (its own draft: `zentask.quickadd`). */
    var quickAddDraft: String by text("quickadd.text", "")
    /** The list Today's Suggestions show ("" = all). */
    var suggestionList: String by text("today.suggestionList", "")

    /** How the Habits tab shows them: a `HabitsView` key. */
    var habitsView: String by text("habits.view", "list")
    /** The habit shown beside the list in a wide window ("" = the first one). */
    var habitPick: String by text("habits.pick", "")
    /** The habit review's span: "week" or "month". */
    var habitsReview: String by text("habits.review", "week")

    /** The subscription shown beside the list in a wide window ("" = the first one). */
    var subPick: String by text("subs.pick", "")
    /** Whether the cancelled subscriptions are "open" or "folded". */
    var subsCancelled: String by text("subs.cancelled", "open")

    /**
     * The calendar's day, only while the app runs (opening a task or another tab comes back to it): a new start, or a
     * new day, is on today again.
     */
    var calendarDay: Long = LocalDate.now().toEpochDay()
        get() {
            val today = LocalDate.now().toEpochDay()
            if (calendarDayPickedOn != today) { calendarDayPickedOn = today; field = today }
            return field
        }
        set(value) { calendarDayPickedOn = LocalDate.now().toEpochDay(); field = value }
    private var calendarDayPickedOn = LocalDate.now().toEpochDay()

    /** Folded groups of one list ([pickKey]); "Completed" starts folded. */
    fun folded(pickKey: String): Set<String> = prefs.getStringSet("folded.$pickKey", null)?.toSet() ?: setOf("done")

    fun setFolded(pickKey: String, sections: Set<String>) = prefs.edit().putStringSet("folded.$pickKey", sections.toSet()).apply()

    private fun text(key: String, default: String) = object : kotlin.properties.ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = prefs.getString(key, default) ?: default
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String) = prefs.edit().putString(key, value).apply()
    }

    companion object {
        const val LISTS_HOME = "home"

        /** True if a remembered list can still be shown (a list, tag or smart list may be gone since). */
        fun stillThere(pickKey: String, index: TaskIndex): Boolean = when (val pick = ListPick.parse(pickKey)) {
            is ListPick.InProject -> index.projects.any { it.id == pick.id && !it.deleted && !it.closed && it.trashedAt == null }
            is ListPick.WithTag -> index.tags.any { it.name == pick.name && !it.deleted }
            is ListPick.Custom -> index.filters.any { it.id == pick.id }
            is ListPick.Smart, ListPick.Matrix -> true
        }
    }
}
