package com.vuhpquang.zentask.server.mcp

import com.vuhpquang.zentask.habits.HabitBoard
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.lists.FilterRule
import com.vuhpquang.zentask.lists.SortOrder
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Filter
import com.vuhpquang.zentask.model.Countdown
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.model.toFields
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.tasks.QuickAddParser
import com.vuhpquang.zentask.tasks.Recurrence
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import com.vuhpquang.zentask.tasks.isDone
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Clock
import kotlin.time.Instant

/** A tool's answer: text for the model, an error flag, and the task ids it changed (for the audit). */
class ToolResult(val text: String, val isError: Boolean = false, val changed: List<String> = emptyList())

/** A failure the model should read and correct (bad id, bad date…): becomes `isError: true`, not a protocol error. */
class ToolError(message: String) : Exception(message)

/** One MCP tool: name, description, JSON schema of its arguments, whether it writes, and its handler. */
class Tool(
    val name: String,
    val description: String,
    val schema: JsonObject,
    val writes: Boolean,
    val run: (args: JsonObject, ctx: McpReplica.Context, zone: TimeZone) -> ToolResult,
)

/** The ZenTask tools (spec §10a). Deletion moves to Trash unless `permanent` on a task already in Trash. */
object McpTools {
    private const val MAX_TITLE = 500
    private const val MAX_NOTES = 20_000
    /** "tag_<name>" must fit the 64-character id limit of /v1/sync. */
    private const val MAX_TAG = 50

    val all: List<Tool> by lazy {
        listOf(
            Tool(
                "search_tasks",
                "Find tasks. Defaults to open tasks. Combine filters freely. Returns at most `limit` tasks (default 50).",
                schema(
                    "query" to str("Text to find in titles and notes (case and accent insensitive)"),
                    "smart_list" to str("today, tomorrow, next_7_days, inbox, all — or the name of a custom smart list"),
                    "list" to str("List name or id"),
                    "tag" to str("Tag name"),
                    "status" to enumStr("Which tasks (default open)", "open", "completed", "wont_do", "trashed", "any"),
                    "due_after" to str("ISO date: due on or after"),
                    "due_before" to str("ISO date: due on or before"),
                    "limit" to int("Max results, 1-200"),
                    "timezone" to str("IANA zone for dates, default Asia/Ho_Chi_Minh"),
                ),
                writes = false,
            ) { a, ctx, zone -> searchTasks(a, ctx, zone) },
            Tool(
                "get_task", "One task with notes, checklist and subtasks.",
                schema("id" to str("Task id"), required = listOf("id")), writes = false,
            ) { a, ctx, zone -> ToolResult(json(fullTask(task(ctx, a.req("id")), ctx, zone))) },
            Tool(
                "create_task",
                "Create a task. Either give fields, or `quick_add` text like \"Pay rent tomorrow 9am #home !high ^personal\" (English or Vietnamese).",
                schema(
                    "title" to str("Title"),
                    "quick_add" to str("Quick-add text; parsed like the app's add field"),
                    "list" to str("List name or id (default Inbox)"),
                    "due" to str("ISO date (all-day) or date-time, e.g. 2026-11-09 or 2026-11-09T09:00"),
                    "priority" to enumStr("Priority", "high", "medium", "low", "none"),
                    "tags" to strArray("Tag names"),
                    "notes" to str("Notes (markdown)"),
                    "parent_id" to str("Make it a subtask of this task"),
                    "end" to str("ISO date-time the task ends (with a timed `due`: a time block)"),
                    "reminders" to strArray(REMINDERS_HELP),
                    "repeat" to str(REPEAT_HELP),
                    "timezone" to str("IANA zone for dates, default Asia/Ho_Chi_Minh"),
                ),
                writes = true,
            ) { a, ctx, zone -> createTask(a, ctx, zone) },
            Tool(
                "update_task",
                "Change fields of a task. Only the fields you pass change. `due: null` clears the date.",
                schema(
                    "id" to str("Task id"),
                    "title" to str("New title"),
                    "notes" to str("New notes"),
                    "due" to buildJsonObject {
                        putJsonArray("type") { add(JsonPrimitive("string")); add(JsonPrimitive("null")) }
                        put("description", "ISO date or date-time; null clears")
                    },
                    "priority" to enumStr("Priority", "high", "medium", "low", "none"),
                    "tags" to strArray("Replace all tags"),
                    "add_tags" to strArray("Tags to add"),
                    "remove_tags" to strArray("Tags to remove"),
                    "list" to str("Move to this list (name or id)"),
                    "end" to str("ISO date-time the task ends (makes due…end a time block)"),
                    "reminders" to strArray("Replace the reminders. " + REMINDERS_HELP + " [] = none"),
                    "repeat" to nullable(REPEAT_HELP + " null stops repeating"),
                    "remind_from" to int(
                        "Start reminding for weekly/monthly repeats: from this weekday (1=Mon … 7=Sun) or day of the month (1–31), " +
                            "or 101–107 = the month's first Mon … Sun; then daily until done. 0 clears",
                    ),
                    "timezone" to str("IANA zone for dates, default Asia/Ho_Chi_Minh"),
                    required = listOf("id"),
                ),
                writes = true,
            ) { a, ctx, zone -> updateTask(a, ctx, zone) },
            simple("complete_task", "Complete a task. A repeating task keeps a completed copy and moves to its next date.") { ctx, id -> ctx.actions.complete(id) },
            simple("reopen_task", "Mark a completed or won't-do task as open again.") { ctx, id -> ctx.actions.uncomplete(id) },
            simple("wont_do_task", "Mark a task as won't do.") { ctx, id -> ctx.actions.wontDo(id) },
            simple("trash_task", "Move a task (and its subtasks) to Trash. It can be restored.") { ctx, id -> notTrashed(ctx, id); ctx.actions.trash(id) },
            simple("restore_task", "Bring a task back from Trash.") { ctx, id -> ctx.actions.restore(id) },
            Tool(
                "delete_task",
                "Delete a task: moves it to Trash. With permanent=true (only for a task already in Trash) it is deleted for good.",
                schema("id" to str("Task id"), "permanent" to bool("Delete for good (task must be in Trash)"), required = listOf("id")),
                writes = true,
            ) { a, ctx, zone ->
                val t = task(ctx, a.req("id"))
                if (a.bool("permanent") == true) {
                    if (t.trashedAt == null) throw ToolError("The task is not in Trash. Call trash_task first, or delete without permanent.")
                    ctx.actions.deleteForever(t.id)
                    ToolResult("Deleted permanently: ${t.title}", changed = listOf(t.id))
                } else {
                    notTrashed(ctx, t.id)
                    ctx.actions.trash(t.id)
                    ToolResult("Moved to Trash: " + json(brief(ctx.store.get(EntityTypes.task, t.id)!!, ctx, zone)), changed = listOf(t.id))
                }
            },
            Tool(
                "add_subtask", "Add a subtask under a task.",
                schema("parent_id" to str("Parent task id"), "title" to str("Title"), required = listOf("parent_id", "title")), writes = true,
            ) { a, ctx, zone ->
                val parent = task(ctx, a.req("parent_id"))
                val sub = ctx.actions.addSubtask(parent.id, title(a.req("title")))
                ToolResult(json(brief(sub, ctx, zone)), changed = listOf(sub.id))
            },
            Tool(
                "add_checklist_item", "Add a checklist item to a task (the task becomes a checklist).",
                schema("task_id" to str("Task id"), "title" to str("Item text"), required = listOf("task_id", "title")), writes = true,
            ) { a, ctx, zone ->
                val t = task(ctx, a.req("task_id"))
                val item = ctx.actions.addItem(t.id, title(a.req("title")))
                ToolResult("Added item ${item.id} to ${t.title}", changed = listOf(t.id))
            },
            Tool(
                "set_checklist_item", "Tick, untick or rename a checklist item.",
                schema("item_id" to str("Item id"), "done" to bool("Ticked or not"), "title" to str("New text"), required = listOf("item_id")), writes = true,
            ) { a, ctx, _ ->
                val id = a.req("item_id")
                val item = ctx.store.get(EntityTypes.checklistItem, id)?.takeIf { !it.deleted } ?: throw ToolError("No checklist item $id")
                val done = a.bool("done")
                val newTitle = a.str("title")?.let(::title)
                done?.let { want -> if ((item.status != TaskStatus.OPEN) != want) ctx.actions.toggleItem(id) }
                newTitle?.let { ctx.actions.renameItem(id, it) }
                ToolResult("Updated item $id", changed = listOf(item.taskId))
            },
            Tool(
                "create_list", "Create a list, optionally in a folder.",
                schema("name" to str("Name"), "color" to str("#RRGGBB"), "folder" to str("Folder name"), required = listOf("name")), writes = true,
            ) { a, ctx, _ ->
                val name = title(a.req("name"))
                val color = a.str("color")?.let(::color)
                val folder = a.str("folder")?.let { folder(ctx, it).id }
                val p = ctx.lists.createList(name, color, folder)
                ToolResult(json(listJson(ctx, ctx.store.get(EntityTypes.project, p.id)!!)))
            },
            Tool(
                "update_list", "Rename, recolour, move to a folder (\"\" = none), archive or unarchive a list.",
                schema(
                    "list" to str("List name or id"), "new_name" to str("New name"), "color" to str("#RRGGBB"),
                    "folder" to str("Folder name, or empty for none"), "archived" to bool("Archive (true) or unarchive (false)"),
                    required = listOf("list"),
                ),
                writes = true,
            ) { a, ctx, _ ->
                val p = project(ctx, a.req("list"), includeArchived = true)
                val newName = a.str("new_name")?.let(::title)
                val color = a.str("color")?.let(::color)
                val folder = a.str("folder")?.let { if (it.isBlank()) "" else folder(ctx, it).id }
                val archived = a.bool("archived")
                if (p.id == Project.INBOX_ID && (newName != null || archived == true)) throw ToolError("The Inbox can't be renamed or archived")
                newName?.let { ctx.lists.rename(p.id, it) }
                color?.let { ctx.lists.setColor(p.id, it) }
                folder?.let { ctx.lists.move(p.id, it.ifEmpty { null }) }
                archived?.let { if (it) ctx.lists.archive(p.id) else ctx.lists.unarchive(p.id) }
                ToolResult(json(listJson(ctx, ctx.store.get(EntityTypes.project, p.id)!!)))
            },
            Tool(
                "trash_list", "Move a list and its tasks to Trash (restorable with restore_list). Lists are never deleted permanently through MCP.",
                schema("list" to str("List name or id"), required = listOf("list")), writes = true,
            ) { a, ctx, _ ->
                val p = project(ctx, a.req("list"), includeArchived = true)
                if (p.id == Project.INBOX_ID) throw ToolError("The Inbox can't be moved to Trash")
                val ids = ctx.store.idsWhere(EntityTypes.task, "projectId", p.id)
                ctx.lists.trash(p.id)
                ToolResult("Moved to Trash: ${p.name} (${ids.size} tasks)", changed = ids)
            },
            Tool(
                "restore_list", "Bring a list (and the tasks trashed with it) back from Trash.",
                schema("list" to str("List name or id"), required = listOf("list")), writes = true,
            ) { a, ctx, _ ->
                val key = a.req("list")
                val p = ctx.index.projects.firstOrNull { (it.id == key || it.name.equals(key, ignoreCase = true)) && it.trashedAt != null && !it.deleted }
                    ?: throw ToolError("No list named $key in Trash")
                val ids = ctx.store.idsWhere(EntityTypes.task, "projectId", p.id)
                ctx.lists.restore(p.id)
                ToolResult("Restored: ${p.name}", changed = ids)
            },
            Tool(
                "create_folder", "Create a folder for lists.",
                schema("name" to str("Name"), required = listOf("name")), writes = true,
            ) { a, ctx, _ ->
                val g = ctx.lists.createFolder(title(a.req("name")))
                ToolResult("Created folder ${g.name} (${g.id})")
            },
            Tool(
                "create_section", "Add a section (column) to a list.",
                schema("list" to str("List name or id"), "name" to str("Section name"), required = listOf("list", "name")), writes = true,
            ) { a, ctx, _ ->
                val p = project(ctx, a.req("list"))
                val c = ctx.lists.createColumn(p.id, title(a.req("name")))
                ToolResult("Added section ${c.name} (${c.id}) to ${p.name}")
            },
            Tool(
                "move_task_to_section", "Move a task into a section of its list (or another list's section).",
                schema("task_id" to str("Task id"), "section" to str("Section name or id"), "list" to str("List name or id (default: the task's list)"), required = listOf("task_id", "section")),
                writes = true,
            ) { a, ctx, zone ->
                val t = task(ctx, a.req("task_id"))
                val p = a.str("list")?.let { project(ctx, it) }
                val projectId = p?.id ?: t.projectId
                val key = a.req("section")
                val column = ctx.index.columns(projectId).firstOrNull { it.id == key || it.name.equals(key, ignoreCase = true) }
                    ?: throw ToolError("No section named $key in that list")
                if (projectId != t.projectId) ctx.actions.move(t.id, projectId)
                val last = ctx.store.idsWhere(EntityTypes.task, "columnId", column.id).filter { it != t.id }.lastOrNull()
                ctx.lists.reorderTask(t.id, after = last, before = null, columnId = column.id)
                ToolResult(json(brief(ctx.store.get(EntityTypes.task, t.id)!!, ctx, zone)), changed = listOf(t.id))
            },
            Tool("list_smart_lists", "Custom smart lists with their rules and open-task counts.", schema(), writes = false) { _, ctx, zone ->
                val counts = ctx.index.counts(Clock.System.now(), zone)
                ToolResult(
                    json(
                        buildJsonArray {
                            ctx.index.filters.forEach { f ->
                                add(
                                    buildJsonObject {
                                        put("id", f.id); put("name", f.name)
                                        put("rule", ZenJson.parseToJsonElement(f.rule))
                                        put("open", counts[TaskFilter.Custom(f.id)] ?: 0)
                                    },
                                )
                            }
                        },
                    ),
                )
            },
            Tool(
                "create_smart_list",
                "Create a custom smart list. Fields combine with AND, values inside one field with OR.",
                schema(
                    "name" to str("Name"), "lists" to strArray("List names or ids"), "tags" to strArray("Tag names"),
                    "priorities" to strArray("high, medium, low, none"),
                    "due" to enumStr("Date range", "any", "today", "tomorrow", "next7", "overdue", "nodate"),
                    "keyword" to str("Text the task must contain"),
                    required = listOf("name"),
                ),
                writes = true,
            ) { a, ctx, _ ->
                val rule = FilterRule(
                    lists = a.strings("lists").map { project(ctx, it).id },
                    tags = a.strings("tags").map(::tagName),
                    priorities = a.strings("priorities").map(::priority),
                    due = a.str("due")?.takeIf { it != "any" },
                    keyword = a.str("keyword"),
                )
                val last = ctx.store.list(EntityTypes.filter).maxOfOrNull { it.sortOrder }
                val f = Filter(id = kotlin.uuid.Uuid.random().toString(), name = title(a.req("name")), rule = rule.encode(), sortOrder = SortOrder.between(last, null)!!)
                ctx.store.put(EntityTypes.filter, f)
                ToolResult("Created smart list ${f.name} (${f.id})")
            },
            Tool(
                "list_events",
                "Calendar events (Google/iCal, read-only) between two dates, inclusive. Default: today.",
                schema("from" to str("ISO date, e.g. 2026-11-09"), "to" to str("ISO date (inclusive)"), "query" to str("Text in title or location"), "timezone" to str("IANA zone, default Asia/Ho_Chi_Minh")),
                writes = false,
            ) { a, ctx, zone ->
                val today = Clock.System.now().toLocalDateTime(zone).date.toString()
                val from = date(a.str("from") ?: today, zone).first
                val until = endOfDay(a.str("to") ?: a.str("from") ?: today, zone)
                val accounts = ctx.store.list(EntityTypes.calendarAccount).filter { !it.deleted }.map { it.id }.toSet()
                val sources = ctx.store.list(EntityTypes.calendarSource).filter { !it.deleted && it.accountId in accounts }.associateBy { it.id }
                val key = a.str("query")?.let { QuickAddParser.fold(it.lowercase()) }
                val events = ctx.store.list(EntityTypes.calendarEvent)
                    .filter { !it.deleted && it.sourceId in sources && it.start <= until && (it.end > from || (it.end <= it.start && it.start >= from)) }
                    .filter { e -> key == null || QuickAddParser.fold((e.title + " " + e.location).lowercase()).contains(key) }
                    .sortedBy { it.start }
                fun fmt(ms: Long, allDay: Boolean) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).let { if (allDay) it.date.toString() else it.toString().take(16) }
                ToolResult(
                    json(
                        buildJsonObject {
                            putJsonArray("events") {
                                events.take(200).forEach { e ->
                                    add(
                                        buildJsonObject {
                                            put("title", e.title)
                                            put("start", fmt(e.start, e.isAllDay))
                                            put("end", fmt(if (e.isAllDay) e.end - 1 else e.end, e.isAllDay))
                                            if (e.isAllDay) put("all_day", true)
                                            if (e.location.isNotEmpty()) put("location", e.location)
                                            put("calendar", sources[e.sourceId]?.name.orEmpty())
                                        },
                                    )
                                }
                            }
                        },
                    ),
                )
            },
            Tool(
                "list_habits",
                "Habits with their kind, schedule, streaks and today's check-in. Quit and limit habits are good until something is logged: their streak counts clean days.",
                schema("include_archived" to bool("Also archived habits"), "timezone" to str("IANA zone, default Asia/Ho_Chi_Minh")),
                writes = false,
            ) { a, ctx, zone ->
                val today = Clock.System.now().toLocalDateTime(zone).date
                val rows = com.vuhpquang.zentask.habits.HabitCenter(ctx.store, zone = { zone }).rowsOn(today)
                    .filter { a.bool("include_archived") == true || !it.archived }
                ToolResult(json(buildJsonObject { putJsonArray("habits") { rows.forEach { add(habitJson(it)) } } }))
            },
            Tool(
                "create_habit",
                "Create a habit. Default: every day, done or not. Give goal (+unit) for an amount; days or times_a_week for the schedule.",
                schema(
                    "name" to str("Name"), "goal" to int("Daily amount to reach, e.g. 8 (makes it an amount habit)"),
                    "unit" to str("Unit of the amount, e.g. cups"), "step" to int("Amount one check-in adds (default 1)"),
                    "days" to strArray("Weekdays: MO TU WE TH FR SA SU"), "times_a_week" to int("N times a week on any days"),
                    "times_a_month" to int("N times a month on any days"),
                    "remind_from" to int("With times_a_week: weekday reminders start (1 = Monday … 7 = Sunday); with times_a_month: day of the month 1–31, or 101–107 = the month's first Monday … Sunday. Then daily until done"),
                    "reminders" to strArray("Reminder times, HH:mm"),
                    "icon" to str("An emoji"), "color" to str("#RRGGBB"),
                    "kind" to str("build (default), quit (something to stop; days are clean until a slip), limit (stay at or under goal a day), chore, goal (amounts add up to goal), track (only records a value)"),
                    required = listOf("name"),
                ),
                writes = true,
            ) { a, ctx, _ ->
                val goal = a.int("goal")
                val rule = habitRule(a) ?: "RRULE:FREQ=DAILY;INTERVAL=1"
                if (goal != null && goal <= 0) throw ToolError("goal must be more than 0")
                val from = remindFrom(a, rule)
                val times = a.strings("reminders").map(::clock)
                val kind = habitKind(a)
                if (goal == null && kind in setOf(Habit.KIND_LIMIT, Habit.KIND_GOAL)) throw ToolError("A $kind habit needs goal")
                val h = ctx.habits.create(
                    title(a.req("name")), a.str("icon")?.take(8), a.str("color")?.let(::color),
                    if (goal != null || kind == Habit.KIND_TRACK) Habit.TYPE_REAL else Habit.TYPE_BOOLEAN, (goal ?: 1).toDouble(),
                    (a.int("step")?.takeIf { it > 0 } ?: 1).toDouble(), a.str("unit")?.take(30).orEmpty(), rule,
                )
                if (times.isNotEmpty()) ctx.habits.setReminders(h.id, times)
                from?.let { ctx.habits.setRemindFrom(h.id, it) }
                if (kind != null) ctx.store.get(EntityTypes.habit, h.id)?.let { ctx.habits.edit(it, it.copy(kind = kind)) }
                ToolResult("Created habit ${h.name} (${h.id})", changed = listOf(h.id))
            },
            Tool(
                "update_habit",
                "Change a habit. Only the fields you pass change. archived=true archives it (history kept), false restores it.",
                schema(
                    "habit" to str("Habit name or id"), "name" to str("New name"), "icon" to str("An emoji"), "color" to str("#RRGGBB"),
                    "goal" to int("Daily amount (amount habits)"), "unit" to str("Unit"),
                    "days" to strArray("Weekdays: MO TU WE TH FR SA SU"), "times_a_week" to int("N times a week"),
                    "times_a_month" to int("N times a month"), "every_day" to bool("Back to every day"),
                    "remind_from" to buildJsonObject {
                        putJsonArray("type") { add(JsonPrimitive("integer")); add(JsonPrimitive("null")) }
                        put("description", "Start-reminding day (see create_habit); null = every day")
                    },
                    "reminders" to strArray("Replace reminder times, HH:mm ([] = none)"),
                    "kind" to str("build, quit (something to stop; days are clean until a slip), limit (stay at or under goal a day), chore, goal (amounts add up to goal), track (only records a value)"),
                    "archived" to bool("Archive (true) or restore (false)"),
                    required = listOf("habit"),
                ),
                writes = true,
            ) { a, ctx, zone ->
                val h = habit(ctx, a.req("habit"))
                val rule = if (a.bool("every_day") == true) "RRULE:FREQ=DAILY;INTERVAL=1" else habitRule(a) ?: h.repeatRule.orEmpty()
                val goal = a.int("goal")?.also { if (it <= 0) throw ToolError("goal must be more than 0") }
                val fromGiven = a.containsKey("remind_from")
                val from = if (fromGiven) remindFrom(a, rule) else null
                val times = if (a.containsKey("reminders")) a.strings("reminders").map(::clock) else null
                val name = a.str("name")?.let(::title) ?: h.name
                val type = if (goal != null) Habit.TYPE_REAL else h.type
                ctx.habits.update(h, name, a.str("icon")?.take(8) ?: h.icon, a.str("color")?.let(::color) ?: h.color, type,
                    goal?.toDouble() ?: h.goal, h.step, a.str("unit")?.take(30) ?: h.unit, rule)
                times?.let { ctx.habits.setReminders(h.id, it) }
                if (fromGiven) ctx.habits.setRemindFrom(h.id, from)
                habitKind(a)?.let { kind ->
                    val now = ctx.store.get(EntityTypes.habit, h.id)!!
                    if (kind in setOf(Habit.KIND_LIMIT, Habit.KIND_GOAL) && now.type != Habit.TYPE_REAL) throw ToolError("A $kind habit needs goal")
                    ctx.habits.edit(now, now.copy(kind = kind, type = if (kind == Habit.KIND_QUIT) Habit.TYPE_BOOLEAN else if (kind == Habit.KIND_TRACK) Habit.TYPE_REAL else now.type))
                }
                when (a.bool("archived")) { true -> ctx.habits.archive(h.id); false -> ctx.habits.unarchive(h.id); null -> {} }
                val today = Clock.System.now().toLocalDateTime(zone).date
                val row = HabitBoard.rows(listOf(ctx.store.get(EntityTypes.habit, h.id)!!), ctx.store.list(EntityTypes.habitCheckin), today, zone).single()
                ToolResult(json(habitJson(row)), changed = listOf(h.id))
            },
            Tool(
                "delete_habit", "Delete a habit and all its check-ins on every device. Prefer update_habit archived=true to keep the history.",
                schema("habit" to str("Habit name or id"), required = listOf("habit")), writes = true,
            ) { a, ctx, _ ->
                val h = habit(ctx, a.req("habit"))
                ctx.habits.delete(h.id)
                ToolResult("Deleted habit ${h.name}", changed = listOf(h.id))
            },
            Tool(
                "check_in_habit",
                "Check in a habit for a day (default today). Yes/no habits become done (calling twice keeps them done); " +
                    "amount habits add `amount` (default their step). undo=true clears the day. Quit habits: a check-in says the day " +
                    "stayed clean, slip=true logs a slip. skip=true leaves the day out without breaking the streak.",
                schema(
                    "habit" to str("Habit name or id"), "date" to str("ISO date, default today"), "amount" to buildJsonObject { put("type", "number"); put("description", "Amount to add (amount habits), e.g. 1.5") },
                    "undo" to bool("Clear the day instead"), "slip" to bool("Quit habits: it happened"), "skip" to bool("Skip the day"), "timezone" to str("IANA zone, default Asia/Ho_Chi_Minh"),
                    required = listOf("habit"),
                ),
                writes = true,
            ) { a, ctx, zone ->
                val h = habit(ctx, a.req("habit"))
                val today = Clock.System.now().toLocalDateTime(zone).date
                val day = a.str("date")?.let { s -> runCatching { LocalDate.parse(s.trim()) }.getOrElse { throw ToolError("Can't read the date \"$s\". Use 2026-11-09") } } ?: today
                if (day > today) throw ToolError("Can't check in a future day")
                if (day.year < 2000) throw ToolError("That date is too far back")
                val amount = (a["amount"] as? JsonPrimitive)?.let { p -> p.contentOrNull?.toDoubleOrNull() ?: throw ToolError("amount must be a number") }
                if (amount != null && amount <= 0) throw ToolError("amount must be more than 0")
                val before = ctx.habits.checkins(h.id, day)
                when {
                    a.bool("undo") == true -> ctx.habits.clear(h.id, day)
                    a.bool("slip") == true -> if (h.kind == Habit.KIND_QUIT) ctx.habits.slip(h.id, day) else throw ToolError("Only quit habits have slips")
                    a.bool("skip") == true -> if (before.none { it.status == HabitCheckin.SKIPPED }) ctx.habits.skip(h.id, day)
                    h.type == Habit.TYPE_REAL -> ctx.habits.checkIn(h.id, day, amount)
                    before.none { it.status == 2 } -> ctx.habits.checkIn(h.id, day, null)
                }
                val after = ctx.habits.checkins(h.id, day)
                val changed = after.filter { it !in before }.map { it.id }
                val row = HabitBoard.rows(listOf(ctx.store.get(EntityTypes.habit, h.id)!!), ctx.store.list(EntityTypes.habitCheckin), today, zone).single()
                ToolResult(json(habitJson(row)), changed = changed)
            },
            Tool(
                "list_countdowns",
                "Countdowns (days until or since a date; birthdays and anniversaries repeat yearly), soonest first.",
                schema("include_archived" to bool("Also archived ones"), "timezone" to str("IANA zone, default Asia/Ho_Chi_Minh")),
                writes = false,
            ) { a, ctx, zone ->
                val today = Clock.System.now().toLocalDateTime(zone).date
                val cards = HabitBoard.countdowns(ctx.store.list(EntityTypes.countdown), today, zone)
                    .filter { a.bool("include_archived") == true || it.countdown.archivedAt == null }
                ToolResult(
                    json(
                        buildJsonObject {
                            putJsonArray("countdowns") {
                                cards.forEach { c ->
                                    add(
                                        buildJsonObject {
                                            put("id", c.countdown.id); put("name", c.countdown.name)
                                            put("type", c.countdown.type.lowercase())
                                            put("date", Instant.fromEpochMilliseconds(c.dateMillis).toLocalDateTime(zone).date.toString())
                                            put("days_left", c.daysLeft)
                                            if (c.countdown.repeat == "yearly") put("yearly", true)
                                            if (c.years > 0) put("years", c.years)
                                            if (c.countdown.note.isNotEmpty()) put("note", c.countdown.note)
                                            if (c.countdown.archivedAt != null) put("archived", true)
                                        },
                                    )
                                }
                            }
                        },
                    ),
                )
            },
            Tool(
                "create_countdown",
                "Create a countdown to (or since) a date. Birthdays and anniversaries repeat yearly unless yearly=false.",
                schema(
                    "name" to str("Name"), "date" to str("ISO date, e.g. 2027-01-20 (a birth date for birthdays)"),
                    "type" to enumStr("Kind", "countdown", "birthday", "anniversary", "holiday"),
                    "yearly" to bool("Repeat every year"), "note" to str("Note"), "color" to str("#RRGGBB"),
                    "show_in_calendar" to bool("Show on the calendar (default true)"),
                    "reminders" to strArray(COUNTDOWN_REMINDERS_HELP),
                    required = listOf("name", "date"),
                ),
                writes = true,
            ) { a, ctx, _ ->
                val raw = a.req("date")
                val d = runCatching { LocalDate.parse(raw.trim()) }.getOrElse { throw ToolError("Can't read the date \"$raw\". Use 2027-01-20") }
                val type = (a.str("type") ?: "countdown").uppercase()
                if (type !in listOf("COUNTDOWN", "BIRTHDAY", "ANNIVERSARY", "HOLIDAY")) throw ToolError("type must be countdown, birthday, anniversary or holiday")
                val yearly = a.bool("yearly") ?: (type == "BIRTHDAY" || type == "ANNIVERSARY")
                val c = ctx.countdowns.create(
                    title(a.req("name")), Stamp.of(d), type, if (yearly) "yearly" else "none", a.str("color")?.let(::color), null,
                    notes(a.str("note").orEmpty()), a.bool("show_in_calendar") ?: true,
                )
                if (a.containsKey("reminders")) ctx.countdowns.setReminders(c.id, countdownReminders(a))
                ToolResult("Created countdown ${c.name} (${c.id})", changed = listOf(c.id))
            },
            Tool(
                "update_countdown",
                "Change a countdown. Only the fields you pass change. reminders: null = the app's defaults. archived archives / restores.",
                schema(
                    "countdown" to str("Countdown name or id"), "name" to str("New name"), "date" to str("ISO date"),
                    "type" to enumStr("Kind", "countdown", "birthday", "anniversary", "holiday"),
                    "yearly" to bool("Repeat every year"), "note" to str("Note"), "color" to str("#RRGGBB"),
                    "show_in_calendar" to bool("Show on the calendar"),
                    "reminders" to buildJsonObject {
                        putJsonArray("type") { add(JsonPrimitive("array")); add(JsonPrimitive("null")) }
                        putJsonObject("items") { put("type", "string") }
                        put("description", COUNTDOWN_REMINDERS_HELP + " null = the defaults from Settings")
                    },
                    "archived" to bool("Archive (true) or restore (false)"),
                    required = listOf("countdown"),
                ),
                writes = true,
            ) { a, ctx, _ ->
                val c = countdown(ctx, a.req("countdown"))
                val d = a.str("date")?.let { raw -> runCatching { LocalDate.parse(raw.trim()) }.getOrElse { throw ToolError("Can't read the date \"$raw\". Use 2027-01-20") } }
                val type = a.str("type")?.uppercase()?.also { if (it !in listOf("COUNTDOWN", "BIRTHDAY", "ANNIVERSARY", "HOLIDAY")) throw ToolError("type must be countdown, birthday, anniversary or holiday") }
                val reminders = if (a.containsKey("reminders")) (if (a["reminders"] is JsonNull) null else countdownReminders(a)) else c.reminders
                ctx.countdowns.update(
                    c, a.str("name")?.let(::title) ?: c.name, d?.let(Stamp::of) ?: c.date, type ?: c.type,
                    a.bool("yearly")?.let { if (it) "yearly" else "none" } ?: c.repeat, a.str("color")?.let(::color) ?: c.color, c.icon,
                    a.str("note")?.let(::notes) ?: c.note, a.bool("show_in_calendar") ?: c.showInCalendar,
                )
                if (a.containsKey("reminders")) ctx.countdowns.setReminders(c.id, reminders)
                when (a.bool("archived")) { true -> ctx.countdowns.archive(c.id); false -> ctx.countdowns.unarchive(c.id); null -> {} }
                ToolResult("Updated countdown ${c.name} (${c.id})", changed = listOf(c.id))
            },
            Tool(
                "delete_countdown", "Delete a countdown on every device. Prefer update_countdown archived=true to keep it.",
                schema("countdown" to str("Countdown name or id"), required = listOf("countdown")), writes = true,
            ) { a, ctx, _ ->
                val c = countdown(ctx, a.req("countdown"))
                ctx.countdowns.delete(c.id)
                ToolResult("Deleted countdown ${c.name}", changed = listOf(c.id))
            },
            Tool("list_places", "Saved places for location reminders (home, work, custom) with their Wi-Fi names.", schema(), writes = false) { _, ctx, _ ->
                ToolResult(json(buildJsonObject {
                    putJsonArray("places") {
                        ctx.places.list().forEach { p ->
                            add(buildJsonObject {
                                put("id", p.id); put("name", p.name); put("kind", p.kind)
                                put("latitude", p.latitude); put("longitude", p.longitude); put("radius_m", p.radius)
                                if (p.wifi.isNotEmpty()) putJsonArray("wifi") { p.wifi.forEach { add(JsonPrimitive(it)) } }
                            })
                        }
                    }
                }))
            },
            Tool(
                "set_location_reminder",
                "Remind about a task when arriving at or leaving a saved place (see list_places). place=null clears it.",
                schema(
                    "id" to str("Task id"), "place" to nullable("Place name or id; null removes the location reminder"),
                    "when" to enumStr("Arrive or leave (default arrive)", "arrive", "leave"),
                    "mode" to enumStr(
                        "or (default): the time reminder or the place, whichever comes first, reminds that day. " +
                            "and: only at the place inside the from–to window", "or", "and",
                    ),
                    "from" to str("Window start HH:mm for mode=and (default: the task's reminder time)"),
                    "to" to str("Window end HH:mm for mode=and (default 23:59)"),
                    required = listOf("id", "place"),
                ),
                writes = true,
            ) { a, ctx, zone ->
                val t = task(ctx, a.req("id"))
                val key = a.str("place")?.trim()
                if (key.isNullOrEmpty()) {
                    ctx.actions.setLocationReminder(t.id, null, null)
                } else {
                    val places = ctx.places.list()
                    val p = places.firstOrNull { it.id == key || it.name.equals(key, ignoreCase = true) || it.kind == key.lowercase() }
                        ?: throw ToolError("No place named \"$key\". Places: ${places.joinToString { it.name }.ifEmpty { "none yet (set them in the app)" }}")
                    val trigger = when (a.str("when") ?: "arrive") { "leave" -> com.vuhpquang.zentask.model.Place.LEAVE; else -> com.vuhpquang.zentask.model.Place.ARRIVE }
                    val mode = a.str("mode")?.lowercase()
                    if (mode != null && mode != "or" && mode != "and") throw ToolError("mode must be or / and")
                    val from = a.str("from")?.also { if (com.vuhpquang.zentask.tasks.PlaceWindow.minutes(it) == null) throw ToolError("from must be HH:mm") }
                    val to = a.str("to")?.also { if (com.vuhpquang.zentask.tasks.PlaceWindow.minutes(it) == null) throw ToolError("to must be HH:mm") }
                    // Arguments left out keep the task's current condition.
                    ctx.actions.setLocationReminder(t.id, p.id, trigger, mode ?: t.placeMode, from ?: t.placeFrom, to ?: t.placeTo)
                }
                ToolResult(json(brief(ctx.store.get(EntityTypes.task, t.id)!!, ctx, zone)), changed = listOf(t.id))
            },
            Tool("list_templates", "Task templates (title, notes, checklist, subtasks) to make tasks from.", schema(), writes = false) { _, ctx, _ ->
                ToolResult(json(buildJsonObject {
                    putJsonArray("templates") {
                        ctx.templates.list().forEach { t ->
                            add(buildJsonObject {
                                put("id", t.id); put("name", t.name); put("title", t.title)
                                if (t.checklist.isNotEmpty()) put("checklist_items", t.checklist.size)
                                if (t.subtasks.isNotEmpty()) put("subtasks", t.subtasks.size)
                            })
                        }
                    }
                }))
            },
            Tool(
                "create_from_template", "Make a new task from a template (see list_templates), optionally in a list.",
                schema("template" to str("Template name or id"), "list" to str("List name or id (default Inbox)"), required = listOf("template")),
                writes = true,
            ) { a, ctx, zone ->
                val key = a.req("template").trim()
                val all = ctx.templates.list()
                val tpl = all.firstOrNull { it.id == key || it.name.equals(key, ignoreCase = true) }
                    ?: throw ToolError("No template named \"$key\". Templates: ${all.joinToString { it.name }.ifEmpty { "none yet" }}")
                val projectId = a.str("list")?.let { project(ctx, it).id }
                val made = ctx.templates.use(tpl.id, null, projectId) ?: throw ToolError("The template is gone")
                ToolResult(json(fullTask(made, ctx, zone)), changed = listOf(made.id))
            },
            Tool(
                "list_focus",
                "Focus sessions (Pomodoro / stopwatch) in a date range, newest first, with the task each was for and the total minutes.",
                schema("from" to str("ISO date, default 7 days ago"), "to" to str("ISO date, default today"), "timezone" to str("IANA zone, default Asia/Ho_Chi_Minh")),
                writes = false,
            ) { a, ctx, zone -> listFocus(a, ctx, zone) },
            Tool(
                "summarize_period",
                "What got done (and what is still open) in a date range, grouped by list, e.g. \"what did I finish this week\".",
                schema("from" to str("ISO date, default 7 days ago"), "to" to str("ISO date, default today"), "timezone" to str("IANA zone, default Asia/Ho_Chi_Minh")),
                writes = false,
            ) { a, ctx, zone -> summarize(a, ctx, zone) },
            Tool("list_lists", "All lists with their folder and open-task count.", schema(), writes = false) { _, ctx, zone ->
                val counts = ctx.index.counts(Clock.System.now(), zone)
                val groups = ctx.store.list(EntityTypes.projectGroup).associate { it.id to it.name }
                ToolResult(
                    json(
                        buildJsonArray {
                            ctx.index.projects.filter { it.trashedAt == null && !it.deleted }.forEach { p ->
                                add(
                                    buildJsonObject {
                                        put("id", p.id); put("name", p.name)
                                        p.groupId?.let { put("folder", groups[it]) }
                                        put("open", counts[TaskFilter.InProject(p.id)] ?: 0)
                                        if (p.closed) put("archived", true)
                                    },
                                )
                            }
                        },
                    ),
                )
            },
            Tool("list_tags", "All tags with colour, parent and open-task count.", schema(), writes = false) { _, ctx, zone ->
                val counts = ctx.index.counts(Clock.System.now(), zone)
                ToolResult(
                    json(
                        buildJsonArray {
                            ctx.index.tags.filter { !it.deleted }.forEach { t ->
                                add(
                                    buildJsonObject {
                                        put("name", t.name)
                                        if (t.label.isNotEmpty() && t.label != t.name) put("label", t.label)
                                        t.color?.let { put("color", it) }
                                        t.parent?.let { put("parent", it) }
                                        put("open", counts[TaskFilter.WithTag(t.name)] ?: 0)
                                    },
                                )
                            }
                        },
                    ),
                )
            },
            Tool(
                "rename_tag", "Rename a tag on every task (merges into an existing tag of that name).",
                schema("name" to str("Current name"), "new_name" to str("New name"), required = listOf("name", "new_name")), writes = true,
            ) { a, ctx, _ ->
                val from = existingTag(ctx, a.req("name"))
                val to = tagName(a.req("new_name"))
                val affected = tagged(ctx, from)
                ctx.tags.rename(from, to)
                ToolResult("Renamed #$from to #$to on ${affected.size} tasks", changed = affected)
            },
            Tool(
                "set_tag_color", "Set a tag's colour (#RRGGBB).",
                schema("name" to str("Tag"), "color" to str("#RRGGBB"), required = listOf("name", "color")), writes = true,
            ) { a, ctx, _ ->
                val color = a.req("color")
                if (!Regex("^#[0-9A-Fa-f]{6}$").matches(color)) throw ToolError("Colour must look like #2E9E88")
                val name = existingTag(ctx, a.req("name"))
                ctx.tags.setColor(name, color)
                ToolResult("Colour of #$name set to $color")
            },
            Tool(
                "delete_tag", "Remove a tag from every task and delete it. No task is deleted.",
                schema("name" to str("Tag"), required = listOf("name")), writes = true,
            ) { a, ctx, _ ->
                val name = existingTag(ctx, a.req("name"))
                val affected = tagged(ctx, name)
                ctx.tags.delete(name)
                ToolResult("Deleted #$name (removed from ${affected.size} tasks)", changed = affected)
            },
        ) + SubscriptionTools.all
    }

    fun byName(name: String): Tool? = all.firstOrNull { it.name == name }

    private val WEEKDAYS = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    private fun habitJson(r: HabitRow): JsonObject = buildJsonObject {
        put("id", r.habit.id); put("name", r.habit.name)
        if (r.habit.kind != Habit.KIND_BUILD) put("kind", r.habit.kind)
        put("schedule", r.schedule)
        if (r.habit.type == Habit.TYPE_REAL) {
            put("goal", r.habit.goal); put("unit", r.habit.unit); put("today_value", r.todayValue)
        }
        put("done_today", r.doneToday)
        put("due_today", r.dueToday)
        put("streak", r.stats.currentStreak); put("longest_streak", r.stats.longestStreak); put("streak_unit", r.stats.unit)
        put("total_days", r.stats.totalDays)
        if (r.archived) put("archived", true)
    }

    // ---- handlers ----

    private fun simple(name: String, description: String, action: (McpReplica.Context, String) -> Unit) = Tool(
        name, description, schema("id" to str("Task id"), required = listOf("id")), writes = true,
    ) { a, ctx, zone ->
        val t = task(ctx, a.req("id"))
        fun copies() = ctx.store.list(EntityTypes.task).filter { it.repeatTaskId == t.id }.map { it.id }.toSet()
        val before = copies()
        action(ctx, t.id)
        val changed = listOf(t.id) + (copies() - before) // a repeating task's new completed copy
        ToolResult(json(brief(ctx.store.get(EntityTypes.task, t.id)!!, ctx, zone)), changed = changed)
    }

    private fun searchTasks(a: JsonObject, ctx: McpReplica.Context, zone: TimeZone): ToolResult {
        val now = Clock.System.now()
        val limit = (a.int("limit") ?: 50).coerceIn(1, 200)
        val status = a.str("status") ?: "open"
        var tasks: List<Task> = when (val smart = a.str("smart_list")) {
            null -> ctx.index.allTasks
            else -> {
                val list = when (smart) {
                    "today" -> SmartList.TODAY
                    "tomorrow" -> SmartList.TOMORROW
                    "next_7_days" -> SmartList.NEXT_7_DAYS
                    "inbox" -> SmartList.INBOX
                    "all" -> SmartList.ALL
                    else -> null
                }
                val filter = list?.let { TaskFilter.Smart(it) }
                    ?: ctx.index.filters.firstOrNull { it.name.equals(smart, ignoreCase = true) || it.id == smart }?.let { TaskFilter.Custom(it.id) }
                    ?: throw ToolError("Unknown smart_list $smart. Use list_smart_lists to see custom ones.")
                ctx.index.rows(filter, now, zone).flatMap { listOf(it.task) + it.subtasks }
            }
        }
        tasks = tasks.filter {
            when (status) {
                "open" -> it.status == TaskStatus.OPEN && it.trashedAt == null
                "completed" -> it.isDone && it.trashedAt == null
                "wont_do" -> it.status == TaskStatus.WONT_DO && it.trashedAt == null
                "trashed" -> it.trashedAt != null
                "any" -> true
                else -> throw ToolError("Unknown status $status")
            }
        }
        a.str("list")?.let { name -> val p = project(ctx, name); tasks = tasks.filter { it.projectId == p.id } }
        a.str("tag")?.let { tag -> val k = tag.removePrefix("#").lowercase(); tasks = tasks.filter { t -> t.tags.any { it.lowercase() == k } } }
        a.str("query")?.let { q ->
            val k = QuickAddParser.fold(q.lowercase())
            tasks = tasks.filter { QuickAddParser.fold((it.title + "\n" + it.content + "\n" + it.desc).lowercase()).contains(k) }
        }
        a.str("due_after")?.let { d -> val from = date(d, zone).first; tasks = tasks.filter { (it.dueDate ?: it.startDate ?: Long.MIN_VALUE) >= from } }
        a.str("due_before")?.let { d -> val until = endOfDay(d, zone); tasks = tasks.filter { (it.dueDate ?: it.startDate ?: Long.MAX_VALUE) <= until } }
        val shown = tasks.take(limit)
        return ToolResult(
            json(
                buildJsonObject {
                    put("count", tasks.size)
                    if (tasks.size > shown.size) put("shown", shown.size)
                    put("tasks", JsonArray(shown.map { brief(it, ctx, zone) }))
                },
            ),
        )
    }

    private fun createTask(a: JsonObject, ctx: McpReplica.Context, zone: TimeZone): ToolResult {
        val quick = a.str("quick_add")?.let { QuickAddParser.parse(it, Clock.System.now(), zone, ctx.index.projects.filter { p -> !p.closed }) }
        val name = title(a.str("title") ?: quick?.title ?: throw ToolError("Give a title or quick_add text"))
        val parent = a.str("parent_id")?.let { task(ctx, it) }
        val due = a.str("due")?.let { date(it, zone) }
        val projectId = a.str("list")?.let { project(ctx, it).id } ?: quick?.projectId
        val prio = a.str("priority")?.let(::priority) ?: quick?.priority
        val tags = (a.strings("tags") + quick?.tags.orEmpty()).map(::tagName).distinct()
        val notes = a.str("notes")?.let(::notes)
        val created = if (parent != null) {
            ctx.actions.addSubtask(parent.id, name).also { sub ->
                prio?.let { ctx.actions.setPriority(sub.id, it) }
                if (tags.isNotEmpty()) ctx.actions.setTags(sub.id, tags)
                (due?.first ?: quick?.due)?.let { ctx.actions.setDue(sub.id, it, due?.second ?: quick?.allDay ?: true) }
            }
        } else {
            ctx.actions.create(
                title = name, filter = null, projectId = projectId, priority = prio, tags = tags,
                due = due?.first ?: quick?.due, allDay = due?.second ?: quick?.allDay ?: true,
            )
        }
        notes?.let { ctx.actions.setContent(created.id, it) }
        applyTimeFields(a, ctx, zone, ctx.store.get(EntityTypes.task, created.id)!!)
        return ToolResult(json(brief(ctx.store.get(EntityTypes.task, created.id)!!, ctx, zone)), changed = listOf(created.id))
    }

    /** `end`, `reminders` and `repeat` (checked before writing, applied after the date is set). */
    private fun applyTimeFields(a: JsonObject, ctx: McpReplica.Context, zone: TimeZone, t: Task) {
        val end = a.str("end")?.let { date(it, zone) }
        val start = t.startDate ?: t.dueDate
        if (end != null) {
            if (start == null || t.isAllDay) throw ToolError("`end` needs a timed `due` (e.g. 2026-11-09T09:00)")
            if (end.first <= start) throw ToolError("`end` must be after `due`")
        }
        val reminders = if (a.containsKey("reminders")) a.strings("reminders").map { triggerOf(it, t.isAllDay) } else null
        val repeatGiven = a.containsKey("repeat")
        val repeat = a.str("repeat")?.takeIf { it.isNotBlank() }?.let(::repeatRule)
        if (repeat != null && start == null) throw ToolError("A repeating task needs a date")
        end?.let { ctx.actions.setSpan(t.id, start!!, it.first) }
        reminders?.let { ctx.actions.setReminders(t.id, it) }
        if (repeatGiven) ctx.actions.setRepeat(t.id, repeat, t.repeatFrom ?: "due")
    }

    /** Friendly reminder → TickTick trigger: "on_time", "15m", "1h", "1d" before; all-day tasks: "on_day", "1d", "2d", "7d"; or a raw TRIGGER. */
    private fun triggerOf(raw: String, allDay: Boolean): String {
        val s = raw.trim().lowercase()
        if (s.startsWith("trigger:")) return raw.trim().uppercase()
        if (s == "on_time" || s == "on_day" || s == "0") return if (allDay) "TRIGGER:PT9H" else "TRIGGER:PT0S"
        val m = Regex("""^(\d{1,3})\s*([mhd])$""").matchEntire(s) ?: throw ToolError("Can't read the reminder \"$raw\". Use on_time, 15m, 1h, 1d")
        val n = m.groupValues[1].toInt()
        if (allDay) {
            if (m.groupValues[2] != "d" || n < 1) throw ToolError("All-day tasks take on_day or days before (1d, 2d, 7d)")
            return if (n == 1) "TRIGGER:-PT15H" else "TRIGGER:-P${n - 1}DT15H"
        }
        return when (m.groupValues[2]) { "m" -> "TRIGGER:-PT${n}M"; "h" -> "TRIGGER:-PT${n}H"; else -> "TRIGGER:-P${n}D" }
    }

    private fun repeatRule(raw: String): String {
        val rule = when (raw.trim().lowercase()) {
            "daily" -> "RRULE:FREQ=DAILY;INTERVAL=1"
            "weekdays" -> "RRULE:FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,TU,WE,TH,FR"
            "weekly" -> "RRULE:FREQ=WEEKLY;INTERVAL=1"
            "monthly" -> "RRULE:FREQ=MONTHLY;INTERVAL=1"
            "yearly" -> "RRULE:FREQ=YEARLY;INTERVAL=1"
            else -> raw.trim().let { if (it.uppercase().startsWith("RRULE:")) it else "RRULE:$it" }
        }
        if (!Recurrence.isSupported(rule)) throw ToolError("Can't repeat \"$raw\". Use daily, weekdays, weekly, monthly, yearly or an RRULE like FREQ=WEEKLY;BYDAY=MO,TH")
        return rule
    }

    private fun habitKind(a: JsonObject): String? = a.str("kind")?.trim()?.lowercase()?.also {
        if (it !in HABIT_KINDS) throw ToolError("kind must be one of ${HABIT_KINDS.joinToString()}")
    }

    private val HABIT_KINDS = listOf(Habit.KIND_BUILD, Habit.KIND_QUIT, Habit.KIND_LIMIT, Habit.KIND_CHORE, Habit.KIND_GOAL, Habit.KIND_TRACK)

    private fun habitRule(a: JsonObject): String? {
        val days = a.strings("days").map { it.trim().uppercase().take(2) }
        if (days.any { it !in WEEKDAYS }) throw ToolError("days must be among MO TU WE TH FR SA SU")
        val week = a.int("times_a_week")?.also { if (it !in 1..7) throw ToolError("times_a_week must be 1 to 7") }
        val month = a.int("times_a_month")?.also { if (it !in 1..31) throw ToolError("times_a_month must be 1 to 31") }
        return when {
            month != null -> "RRULE:FREQ=MONTHLY;TT_TIMES=$month"
            week != null -> "RRULE:FREQ=WEEKLY;TT_TIMES=$week"
            days.isNotEmpty() -> "RRULE:FREQ=WEEKLY;BYDAY=" + WEEKDAYS.filter { it in days }.joinToString(",")
            else -> null
        }
    }

    private fun remindFrom(a: JsonObject, rule: String): Int? {
        val d = a.int("remind_from") ?: return null
        val monthly = rule.contains("FREQ=MONTHLY")
        val weekly = rule.contains("TT_TIMES") && !monthly
        if (!monthly && !weekly) throw ToolError("remind_from only works with times_a_week or times_a_month")
        if (weekly && d !in 1..7) throw ToolError("remind_from must be 1 (Monday) to 7 (Sunday)")
        if (monthly && d !in 1..31 && d !in 101..107) throw ToolError("remind_from must be a day of the month (1 to 31) or 101 to 107 for the first Monday to Sunday")
        return d
    }

    private fun clock(raw: String): String {
        val m = NotificationPlanner.clockMinutes(raw) ?: throw ToolError("Can't read the time \"$raw\". Use HH:mm, e.g. 08:30")
        return NotificationPlanner.countdownReminder(0, m).substringAfter('@')
    }

    private fun countdownReminders(a: JsonObject): List<String> = a.strings("reminders").map { r ->
        val p = NotificationPlanner.parseCountdownReminder(r) ?: throw ToolError("Can't read the reminder \"$r\". Use <days before>@HH:mm, e.g. 7@09:00")
        NotificationPlanner.countdownReminder(p.first, p.second)
    }

    private fun habit(ctx: McpReplica.Context, raw: String): Habit {
        val key = raw.trim()
        val live = ctx.store.list(EntityTypes.habit).filter { !it.deleted }
        val exact = live.filter { it.id == key || it.name.equals(key, ignoreCase = true) }
        val folded = QuickAddParser.fold(key.lowercase())
        val candidates = exact.ifEmpty { live.filter { QuickAddParser.fold(it.name.lowercase()).contains(folded) } }
        return when (candidates.size) {
            1 -> candidates.single()
            0 -> throw ToolError("No habit named \"$key\". Call list_habits for the names")
            else -> throw ToolError("\"$key\" matches several habits: ${candidates.joinToString { "${it.name} (${it.id})" }}. Pass the id")
        }
    }

    private fun countdown(ctx: McpReplica.Context, raw: String): Countdown {
        val key = raw.trim()
        val live = ctx.store.list(EntityTypes.countdown).filter { !it.deleted }
        val exact = live.filter { it.id == key || it.name.equals(key, ignoreCase = true) }
        val folded = QuickAddParser.fold(key.lowercase())
        val candidates = exact.ifEmpty { live.filter { QuickAddParser.fold(it.name.lowercase()).contains(folded) } }
        return when (candidates.size) {
            1 -> candidates.single()
            0 -> throw ToolError("No countdown named \"$key\". Call list_countdowns for the names")
            else -> throw ToolError("\"$key\" matches several countdowns: ${candidates.joinToString { "${it.name} (${it.id})" }}. Pass the id")
        }
    }

    /** from/to as dates (default: the last 7 days through today). */
    private fun period(a: JsonObject, zone: TimeZone): Pair<LocalDate, LocalDate> {
        fun day(k: String) = a.str(k)?.let { s -> runCatching { LocalDate.parse(s.trim()) }.getOrElse { throw ToolError("Can't read the date \"$s\". Use 2026-11-09") } }
        val today = Clock.System.now().toLocalDateTime(zone).date
        val to = day("to") ?: today
        val from = day("from") ?: to.minus(6, DateTimeUnit.DAY)
        if (from > to) throw ToolError("`from` is after `to`")
        if (from.daysUntil(to) > 366) throw ToolError("Ask for a year at most")
        return from to to
    }

    private fun listFocus(a: JsonObject, ctx: McpReplica.Context, zone: TimeZone): ToolResult {
        val (from, to) = period(a, zone)
        val start = from.atStartOfDayIn(zone).toEpochMilliseconds()
        val end = to.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds()
        val records = ctx.store.list(EntityTypes.focusRecord).filter { !it.deleted && it.start >= start && it.start < end }.sortedByDescending { it.start }
        val titles = ctx.store.list(EntityTypes.task).associate { it.id to it.title }
        return ToolResult(json(buildJsonObject {
            put("from", from.toString()); put("to", to.toString())
            put("total_minutes", records.sumOf { it.minutes })
            put("sessions", records.size)
            putJsonArray("records") {
                records.take(200).forEach { r ->
                    add(buildJsonObject {
                        put("start", Instant.fromEpochMilliseconds(r.start).toLocalDateTime(zone).toString().take(16))
                        put("minutes", r.minutes); put("kind", r.kind)
                        r.taskId?.let { id -> put("task_id", id); titles[id]?.let { put("task", it) } }
                        if (r.note.isNotEmpty()) put("note", r.note)
                    })
                }
            }
        }))
    }

    private fun summarize(a: JsonObject, ctx: McpReplica.Context, zone: TimeZone): ToolResult {
        val (from, to) = period(a, zone)
        val s = ctx.index.summary(from, to, Clock.System.now(), zone)
        fun sections(list: List<com.vuhpquang.zentask.tasks.TaskSection>) = buildJsonArray {
            list.forEach { sec ->
                add(buildJsonObject {
                    put("list", sec.title)
                    put("count", sec.rows.size)
                    putJsonArray("tasks") { sec.rows.take(100).forEach { add(JsonPrimitive(it.task.title)) } }
                })
            }
        }
        return ToolResult(json(buildJsonObject {
            put("from", from.toString()); put("to", to.toString())
            put("done", s.done.sumOf { it.rows.size }); put("open", s.open.sumOf { it.rows.size })
            put("done_by_list", sections(s.done)); put("open_by_list", sections(s.open))
        }))
    }

    private fun updateTask(a: JsonObject, ctx: McpReplica.Context, zone: TimeZone): ToolResult {
        val t = task(ctx, a.req("id"))
        // Read and check every argument before the first write: a bad one must not leave half an edit.
        val newTitle = a.str("title")?.let(::title)
        val newNotes = a.str("notes")?.let(::notes)
        val dueGiven = a.containsKey("due")
        val due = a.str("due")?.takeIf { it.isNotEmpty() }?.let { date(it, zone) }
        val newPriority = a.str("priority")?.let(::priority)
        val remove = a.strings("remove_tags").map(::tagName).toSet()
        val tags = (if (a.containsKey("tags")) a.strings("tags").map(::tagName) else t.tags + a.strings("add_tags").map(::tagName))
            .filterNot { it in remove }.distinct()
        val list = a.str("list")?.let { project(ctx, it) }
        // Same for reminders / repeat / end (applied after the date, which they depend on).
        a.str("repeat")?.takeIf { it.isNotBlank() }?.let(::repeatRule)
        if (a.containsKey("reminders")) a.strings("reminders").forEach { triggerOf(it, if (dueGiven) due?.second ?: false else t.isAllDay) }
        a.str("end")?.let { date(it, zone) }
        val remindFrom = a.int("remind_from")?.also { if (it != 0 && it !in 1..31 && it !in 101..107) throw ToolError("remind_from must be 1–31, 101–107 or 0") }

        newTitle?.let { ctx.actions.rename(t.id, it) }
        newNotes?.let { ctx.actions.setContent(t.id, it) }
        if (dueGiven) ctx.actions.setDue(t.id, due?.first, due?.second ?: false)
        newPriority?.let { ctx.actions.setPriority(t.id, it) }
        if (tags != t.tags) ctx.actions.setTags(t.id, tags)
        list?.let { ctx.actions.move(t.id, it.id) }
        applyTimeFields(a, ctx, zone, ctx.store.get(EntityTypes.task, t.id)!!)
        remindFrom?.let { ctx.actions.setRemindFrom(t.id, it.takeIf { d -> d != 0 }) }
        return ToolResult(json(brief(ctx.store.get(EntityTypes.task, t.id)!!, ctx, zone)), changed = listOf(t.id))
    }

    // ---- lookups and parsing ----

    private fun task(ctx: McpReplica.Context, id: String): Task =
        ctx.store.get(EntityTypes.task, id)?.takeIf { !it.deleted } ?: throw ToolError("No task with id $id. Use search_tasks to find ids.")

    private fun project(ctx: McpReplica.Context, nameOrId: String, includeArchived: Boolean = false): Project {
        val live = ctx.index.projects.filter { it.trashedAt == null && !it.deleted && (includeArchived || !it.closed) }
        live.firstOrNull { it.id == nameOrId }?.let { return it }
        val key = QuickAddParser.fold(nameOrId.lowercase()).trim()
        if (key == "inbox") return live.firstOrNull { it.id == Project.INBOX_ID } ?: Project(id = Project.INBOX_ID, name = "Inbox", isInbox = true)
        fun norm(p: Project) = QuickAddParser.fold(p.name.lowercase()).dropWhile { !it.isLetterOrDigit() }.trim()
        return live.firstOrNull { norm(it) == key } ?: live.firstOrNull { norm(it).startsWith(key) }
            ?: throw ToolError("No list named $nameOrId. Use list_lists to see the lists.")
    }

    /** A tag name as stored: no `#`, lowercase; must start with a letter and fit the sync id limit. */
    private fun tagName(raw: String): String {
        val n = raw.trim().removePrefix("#").lowercase()
        if (n.isEmpty() || !n.first().isLetter()) throw ToolError("Tag \"$raw\" must start with a letter")
        if (n.length > MAX_TAG) throw ToolError("Tag \"$raw\" is longer than $MAX_TAG characters")
        return n
    }

    /** The normalised name of a tag that exists (as a tag record or on a task). */
    private fun existingTag(ctx: McpReplica.Context, raw: String): String {
        val n = raw.trim().removePrefix("#").lowercase()
        val known = ctx.index.tags.any { it.name.lowercase() == n } || tagged(ctx, n).isNotEmpty()
        if (!known) throw ToolError("No tag named #$n. Use list_tags to see the tags.")
        return n
    }

    private fun notTrashed(ctx: McpReplica.Context, id: String) {
        if (task(ctx, id).trashedAt != null) throw ToolError("The task is already in Trash. Use restore_task to bring it back.")
    }

    private fun notes(s: String): String {
        if (s.length > MAX_NOTES) throw ToolError("Notes are longer than $MAX_NOTES characters")
        return s
    }

    private fun folder(ctx: McpReplica.Context, nameOrId: String) =
        ctx.store.list(EntityTypes.projectGroup).firstOrNull { it.id == nameOrId || it.name.equals(nameOrId.trim(), ignoreCase = true) }
            ?: throw ToolError("No folder named $nameOrId. Create it with create_folder.")

    private fun color(c: String): String {
        if (!Regex("^#[0-9A-Fa-f]{6}$").matches(c)) throw ToolError("Colour must look like #2E9E88")
        return c
    }

    private fun listJson(ctx: McpReplica.Context, p: Project) = buildJsonObject {
        put("id", p.id); put("name", p.name)
        p.color?.let { put("color", it) }
        p.groupId?.let { g -> ctx.store.get(EntityTypes.projectGroup, g)?.let { put("folder", it.name) } }
        put("archived", p.closed)
    }

    private fun tagged(ctx: McpReplica.Context, name: String): List<String> {
        val k = name.removePrefix("#").lowercase()
        return ctx.store.list(EntityTypes.task).filter { t -> t.tags.any { it.lowercase() == k } }.map { it.id }
    }

    private fun title(s: String): String {
        val t = s.trim()
        if (t.isEmpty()) throw ToolError("The title is empty")
        if (t.length > MAX_TITLE) throw ToolError("The title is longer than $MAX_TITLE characters")
        return t
    }

    private fun priority(s: String): Int = when (s.lowercase()) {
        "high", "5" -> 5
        "medium", "3" -> 3
        "low", "1" -> 1
        "none", "0" -> 0
        else -> throw ToolError("Priority must be high, medium, low or none")
    }

    /** ISO date → (start-of-day millis, allDay=true); date-time → (millis, false). */
    internal fun date(s: String, zone: TimeZone): Pair<Long, Boolean> {
        val v = s.trim()
        runCatching { return LocalDate.parse(v).atStartOfDayIn(zone).toEpochMilliseconds() to true }
        runCatching { return LocalDateTime.parse(v).toInstant(zone).toEpochMilliseconds() to false }
        runCatching { return Instant.parse(v).toEpochMilliseconds() to false }
        // 2026-11-09T09:00+07:00 (no seconds) → add them.
        Regex("""^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2})(Z|[+-]\d{2}:?\d{2})$""").matchEntire(v)?.let { m ->
            runCatching { return Instant.parse(m.groupValues[1] + ":00" + m.groupValues[2]).toEpochMilliseconds() to false }
        }
        throw ToolError("Can't read the date \"$s\". Use 2026-11-09 or 2026-11-09T09:00")
    }

    private fun endOfDay(s: String, zone: TimeZone): Long {
        val (ms, allDay) = date(s, zone)
        return if (allDay) ms + 86_400_000L - 1 else ms
    }

    // ---- output ----

    private fun brief(t: Task, ctx: McpReplica.Context, zone: TimeZone): JsonObject = buildJsonObject {
        put("id", t.id)
        put("title", t.title)
        put("list", ctx.index.projects.firstOrNull { it.id == t.projectId }?.name ?: if (t.projectId == Project.INBOX_ID) "Inbox" else t.projectId)
        put("status", when { t.isDone -> "completed"; t.status == TaskStatus.WONT_DO -> "wont_do"; else -> "open" })
        put("priority", when (t.priority) { 5 -> "high"; 3 -> "medium"; 1 -> "low"; else -> "none" })
        (t.startDate ?: t.dueDate)?.let { put("due", formatDue(it, t, zone)) }
        if (t.tags.isNotEmpty()) putJsonArray("tags") { t.tags.forEach { add(JsonPrimitive(it)) } }
        t.repeatRule?.let { put("repeat", Recurrence.describe(it)) }
        t.parentId?.let { put("parent_id", it) }
        if (t.trashedAt != null) put("trashed", true)
    }

    private fun fullTask(t: Task, ctx: McpReplica.Context, zone: TimeZone): JsonObject {
        val base = brief(t, ctx, zone)
        return JsonObject(
            base + buildJsonObject {
                if (t.content.isNotEmpty() || t.desc.isNotEmpty()) put("notes", t.content.ifEmpty { t.desc })
                val items = ctx.index.items(t.id)
                if (items.isNotEmpty()) putJsonArray("checklist") {
                    items.forEach { i -> add(buildJsonObject { put("id", i.id); put("title", i.title); put("done", i.status != TaskStatus.OPEN) }) }
                }
                val subs = ctx.index.subtasks(t.id)
                if (subs.isNotEmpty()) putJsonArray("subtasks") { subs.forEach { add(brief(it, ctx, zone)) } }
                t.completedAt?.let { put("completed_at", Instant.fromEpochMilliseconds(it).toString()) }
                if (t.reminders.isNotEmpty()) putJsonArray("reminders") { t.reminders.forEach { add(JsonPrimitive(it)) } }
                t.placeId?.let { pid -> ctx.store.get(EntityTypes.place, pid)?.let { put("location_reminder", (if (t.placeTrigger == "leave") "leaving " else "arriving at ") + it.name) } }
                val files = ctx.store.idsWhere(EntityTypes.attachment, "taskId", t.id).mapNotNull { ctx.store.get(EntityTypes.attachment, it) }.filter { !it.deleted }
                if (files.isNotEmpty()) putJsonArray("attachments") { files.forEach { f -> add(JsonPrimitive("${f.name} (${f.size / 1024} KB)")) } }
            },
        )
    }

    private fun formatDue(ms: Long, t: Task, zone: TimeZone): String {
        val z = if (t.isAllDay) t.timeZone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: zone else zone
        val local = Instant.fromEpochMilliseconds(ms).toLocalDateTime(z)
        return if (t.isAllDay) local.date.toString() else local.toString().take(16)
    }

    internal fun json(e: JsonElement): String = ZenJson.encodeToString(JsonElement.serializer(), e)

    /**
     * Before/after audit payload: every record named by [ids], whatever its kind (task, list, section,
     * smart list, folder, checklist item), as stored.
     */
    internal fun snapshot(ctx: McpReplica.Context, ids: List<String>): JsonObject = buildJsonObject {
        val kinds = listOf(
            EntityTypes.task, EntityTypes.project, EntityTypes.column, EntityTypes.filter, EntityTypes.projectGroup, EntityTypes.checklistItem, EntityTypes.tag,
            EntityTypes.habit, EntityTypes.habitCheckin, EntityTypes.countdown,
            EntityTypes.sub, EntityTypes.subTerm, EntityTypes.subPayment, EntityTypes.subPerson,
        )
        ids.distinct().forEach { id ->
            val raw = kinds.firstNotNullOfOrNull { k -> ctx.store.rawRecord(k.name, id)?.let { k.name to it } }
            put(id, raw?.let { (kind, r) -> buildJsonObject { put("kind", kind); put("fields", JsonObject(r.fields)) } } ?: JsonNull)
        }
    }

    /** Record ids a call is about, read from its arguments (ids, and list names resolved to list ids). */
    internal fun touched(args: JsonObject, ctx: McpReplica.Context): List<String> {
        val direct = listOf("id", "task_id", "parent_id", "item_id").mapNotNull { (args[it] as? JsonPrimitive)?.contentOrNull }
        val list = (args["list"] as? JsonPrimitive)?.contentOrNull?.let { key ->
            ctx.index.projects.firstOrNull { it.id == key || it.name.equals(key, ignoreCase = true) }?.id
        }
        val sub = (args["subscription"] as? JsonPrimitive)?.contentOrNull?.let { SubscriptionTools.find(ctx, it).singleOrNull() }
        return direct + listOfNotNull(list) + sub?.let { SubscriptionTools.records(ctx, it.id) }.orEmpty()
    }

    // ---- schema helpers ----

    internal fun schema(vararg props: Pair<String, JsonObject>, required: List<String> = emptyList()) = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { props.forEach { (k, v) -> put(k, v) } }
        if (required.isNotEmpty()) putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
        put("additionalProperties", false)
    }

    internal fun str(d: String) = buildJsonObject { put("type", "string"); put("description", d) }
    internal fun nullable(d: String) = buildJsonObject {
        putJsonArray("type") { add(JsonPrimitive("string")); add(JsonPrimitive("null")) }
        put("description", d)
    }
    private const val REMINDERS_HELP = "Reminders: on_time, 5m, 30m, 1h, 1d (before); all-day tasks: on_day (09:00), 1d, 2d, 7d before."
    private const val REPEAT_HELP = "daily, weekdays, weekly, monthly, yearly, or an RRULE like FREQ=WEEKLY;BYDAY=MO,TH."
    private const val COUNTDOWN_REMINDERS_HELP = "Reminders as <days before>@HH:mm, e.g. [\"7@09:00\", \"0@08:00\"]; [] = none."
    internal fun int(d: String) = buildJsonObject { put("type", "integer"); put("description", d) }
    internal fun bool(d: String) = buildJsonObject { put("type", "boolean"); put("description", d) }
    private fun strArray(d: String) = buildJsonObject { put("type", "array"); putJsonObject("items") { put("type", "string") }; put("description", d) }
    internal fun enumStr(d: String, vararg values: String) = buildJsonObject {
        put("type", "string"); put("description", d); putJsonArray("enum") { values.forEach { add(JsonPrimitive(it)) } }
    }

    // ---- argument helpers ----

    internal fun JsonObject.str(k: String): String? = when (val v = this[k]) {
        null, is JsonNull -> null
        is JsonPrimitive -> if (v.isString) v.content else throw ToolError("$k must be a string")
        else -> throw ToolError("$k must be a string")
    }

    internal fun JsonObject.req(k: String): String = str(k)?.takeIf { it.isNotBlank() } ?: throw ToolError("Missing $k")

    internal fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.let { it.intOrNull ?: throw ToolError("$k must be a number") }

    internal fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.let { it.booleanOrNull ?: throw ToolError("$k must be true or false") }

    private fun JsonObject.strings(k: String): List<String> = when (val v = this[k]) {
        null, is JsonNull -> emptyList()
        is JsonArray -> v.map { (it as? JsonPrimitive)?.contentOrNull ?: throw ToolError("$k must be a list of strings") }
        else -> throw ToolError("$k must be a list of strings")
    }
}
