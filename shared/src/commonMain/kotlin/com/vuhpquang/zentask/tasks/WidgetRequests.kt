package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.habits.HabitActions
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubscriptionActions
import com.vuhpquang.zentask.sync.Hlc
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * One press on a desktop widget, written as a file by the widget (which can't open the database) and applied by the app.
 * It says the state wanted, never "flip", so applying it twice changes nothing. A file format: add fields, never rename.
 */
@Serializable
data class WidgetRequest(
    val id: String,
    /** [TASK], [HABIT], [TODAY] or [SUBSCRIPTION]. */
    val kind: String,
    val items: List<Item> = emptyList(),
    /** Task, habit: done or open again. Subscription: paid or not. */
    val done: Boolean = true,
    /** Habit: the day checked in. [TODAY]: the day the tasks move to. [SUBSCRIPTION]: the date it was due (yyyyMMdd). */
    val day: Int = 0,
    /** When it was pressed, epoch milliseconds. */
    val at: Long,
) {
    /** [was] = the date the widget showed the task with (its start, else its due date); null = none. */
    @Serializable
    data class Item(val id: String, val was: Long? = null)

    companion object {
        const val TASK = "task"
        const val HABIT = "habit"
        /** Moves overdue tasks to a day. */
        const val TODAY = "today"
        const val SUBSCRIPTION = "subscription"
    }
}

enum class WidgetOutcome {
    /** Written. */
    APPLIED,
    /** It already is that way. */
    ALREADY,
    /** The task or habit was changed after the press, here or on another device: that change stays. */
    STALE,
    /** Deleted, in the Trash or archived. */
    GONE,
    /** Not a request. */
    BROKEN,
}

/** Applies [WidgetRequest]s by the app's own rules. */
class WidgetRequests(
    private val store: ZenStore,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    fun parse(text: String): WidgetRequest? = try {
        ZenJson.decodeFromString(WidgetRequest.serializer(), text).takeIf { r ->
            r.items.isNotEmpty() && r.at > 0 && when (r.kind) {
                WidgetRequest.TASK -> true
                WidgetRequest.HABIT, WidgetRequest.TODAY, WidgetRequest.SUBSCRIPTION -> Stamp.date(r.day) != null
                else -> false
            }
        }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun apply(r: WidgetRequest): WidgetOutcome = store.inTransaction {
        val each = r.items.map { item ->
            when (r.kind) {
                WidgetRequest.TASK -> task(r, item)
                WidgetRequest.HABIT -> habit(r, item)
                WidgetRequest.TODAY -> move(r, item)
                WidgetRequest.SUBSCRIPTION -> subscription(r, item)
                else -> WidgetOutcome.BROKEN
            }
        }
        // Of several, one that was written says the most.
        each.minByOrNull { it.ordinal } ?: WidgetOutcome.BROKEN
    }

    private fun live(id: String): Task? = store.get(EntityTypes.task, id)?.takeIf { !it.deleted && it.trashedAt == null }

    /** [field] of the record was written after the press. */
    private fun newer(entity: String, id: String, at: Long, vararg fields: String): Boolean {
        val clocks = store.rawRecord(entity, id)?.clocks ?: return false
        return fields.any { f -> clocks[f]?.let(Hlc::parse)?.let { it.millis > at } == true }
    }

    private fun task(r: WidgetRequest, item: WidgetRequest.Item): WidgetOutcome {
        val t = live(item.id) ?: return WidgetOutcome.GONE
        val open = t.status == TaskStatus.OPEN
        if (open != r.done) return WidgetOutcome.ALREADY
        // A repeating task that was done elsewhere is open again with its next date, which isn't the one that was ticked.
        if (r.done && (t.startDate ?: t.dueDate) != item.was) return WidgetOutcome.STALE
        if (newer(EntityTypes.task.name, t.id, r.at, "status")) return WidgetOutcome.STALE
        // Completed when it was pressed, not when the app came to it.
        val actions = TaskActions(store, wall = { r.at }, zone = zone)
        if (r.done) actions.complete(t.id) else actions.uncomplete(t.id)
        return WidgetOutcome.APPLIED
    }

    private fun habit(r: WidgetRequest, item: WidgetRequest.Item): WidgetOutcome {
        val h = store.get(EntityTypes.habit, item.id)?.takeIf { !it.deleted && it.archivedAt == null } ?: return WidgetOutcome.GONE
        val day = Stamp.date(r.day) ?: return WidgetOutcome.BROKEN
        val actions = HabitActions(store, wall = { r.at })
        val checkins = actions.checkins(h.id, day)
        if (checkins.any { it.status == HabitCheckin.DONE } == r.done) return WidgetOutcome.ALREADY
        if (checkins.any { newer(EntityTypes.habitCheckin.name, it.id, r.at, "status") }) return WidgetOutcome.STALE
        when {
            !r.done -> actions.clear(h.id, day)
            // An amount is reached at its goal.
            h.type == Habit.TYPE_REAL -> actions.checkIn(h.id, day, (h.goal - (checkins.maxOfOrNull { it.value } ?: 0.0)).coerceAtLeast(h.step))
            else -> actions.checkIn(h.id, day, null)
        }
        return WidgetOutcome.APPLIED
    }

    private fun subscription(r: WidgetRequest, item: WidgetRequest.Item): WidgetOutcome {
        if (store.get(EntityTypes.sub, item.id)?.takeIf { !it.deleted && it.cancelledOn == null } == null) return WidgetOutcome.GONE
        val actions = SubscriptionActions(store, wall = { r.at }, zone = zone)
        // The date was moved or the plan changed after the widget was drawn.
        val date = actions.schedule(item.id).on(r.day) ?: return WidgetOutcome.STALE
        if ((date.state == DueState.PAID) == r.done) return WidgetOutcome.ALREADY
        if (newer(EntityTypes.subPayment.name, SubscriptionActions.paymentId(item.id, r.day), r.at, "state")) return WidgetOutcome.STALE
        if (r.done) actions.paid(item.id, r.day) else actions.clear(item.id, r.day)
        return WidgetOutcome.APPLIED
    }

    private fun move(r: WidgetRequest, item: WidgetRequest.Item): WidgetOutcome {
        val t = live(item.id) ?: return WidgetOutcome.GONE
        if (t.status != TaskStatus.OPEN) return WidgetOutcome.ALREADY
        val date = t.startDate ?: t.dueDate
        // All-day tasks belong to a day of their own zone ([TaskIndex.day]).
        val z = if (t.isAllDay) t.timeZone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: zone() else zone()
        val target = Stamp.date(r.day) ?: return WidgetOutcome.BROKEN
        if (date == null || date != item.was) {
            return if (date != null && Instant.fromEpochMilliseconds(date).toLocalDateTime(z).date == target) WidgetOutcome.ALREADY else WidgetOutcome.STALE
        }
        if (newer(EntityTypes.task.name, t.id, r.at, "startDate", "dueDate", "status")) return WidgetOutcome.STALE
        if (Instant.fromEpochMilliseconds(date).toLocalDateTime(z).date >= target) return WidgetOutcome.ALREADY
        TaskActions(store, wall = { r.at }, zone = zone).moveToDay(t.id, target.atStartOfDayIn(z).toEpochMilliseconds())
        return WidgetOutcome.APPLIED
    }
}
