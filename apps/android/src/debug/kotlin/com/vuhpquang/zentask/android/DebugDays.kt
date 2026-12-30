package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.CalendarAccount
import com.vuhpquang.zentask.model.CalendarEvent
import com.vuhpquang.zentask.model.CalendarSource
import com.vuhpquang.zentask.model.Entity
import com.vuhpquang.zentask.model.EntityType
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.sync.Hlc
import com.vuhpquang.zentask.sync.SyncRecord
import com.vuhpquang.zentask.model.toFields

/**
 * Made-up days for the two large widgets; each one replaces everything in the app. `board` = the day on the approved canvas,
 * `empty` = its empty day, `edge` = long names, overlaps, over midnight, all day, `many` = 30 tasks, `none` = nothing at all.
 */
class DebugDays(private val core: ZenTaskCore, private val midnight: Long) {
    private var tick = 0
    private fun at(day: Int, hours: Double) = midnight + day * 86_400_000L + (hours * 3_600_000).toLong()

    /** Newer than every event there is, also after the emulator's clock was set back. */
    private val stamp = core.store.list(EntityTypes.calendarEvent).flatMap { core.store.rawRecord(EntityTypes.calendarEvent.name, it.id)?.clocks?.values.orEmpty() }
        .mapNotNull { Hlc.parse(it)?.millis }.plus(System.currentTimeMillis()).max()

    /** Calendar records come from the server only. */
    private fun <T : Entity> remote(type: EntityType<T>, value: T) {
        val fields = type.toFields(value)
        val clock = Hlc(stamp + 1, tick++, "debug").encode()
        core.store.applyRemote(listOf(SyncRecord(type.name, value.id, fields, fields.mapValues { clock })))
    }

    private fun event(title: String, from: Double, to: Double, calendar: String = "violet", day: Int = 0, allDay: Boolean = false) =
        remote(EntityTypes.calendarEvent, CalendarEvent(id = "dbg-${tick}-${System.nanoTime()}", sourceId = "dbg-$calendar", title = title, start = at(day, from), end = at(day, to), isAllDay = allDay))

    private fun task(title: String, list: String, priority: Int = 0, day: Int = 0, from: Double? = null, to: Double? = null) {
        val t = core.actions.create(title, null, projectId = list, priority = priority, due = at(day, to ?: from ?: 0.0), allDay = from == null)
        if (from != null && to != null) core.store.put(EntityTypes.task, t.copy(startDate = at(day, from), dueDate = at(day, to)), base = t)
    }

    private fun habit(name: String, icon: String, tone: String, value: Double = 0.0, goal: Double = 1.0) {
        val h = core.habitActions.create(name, HabitIcons.emojiFor(icon), HabitIcons.TONE_HEX[tone], Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "RRULE:FREQ=DAILY;INTERVAL=1")
        core.habitActions.edit(h, h.copy(iconId = icon, tone = tone, goal = goal, type = if (goal > 1) Habit.TYPE_REAL else Habit.TYPE_BOOLEAN, unit = if (goal > 1) "cups" else "", createdAt = at(0, -240.0)))
        val stamp = core.todayStamp()
        if (value > 0) core.store.put(EntityTypes.habitCheckin, HabitCheckin(id = "chk_${h.id}_$stamp", habitId = h.id, stamp = stamp, value = value, goal = goal, status = if (value >= goal) HabitCheckin.DONE else HabitCheckin.PARTIAL, checkinAt = System.currentTimeMillis()))
    }

    private fun wipe() {
        for (t in core.store.list(EntityTypes.task)) core.store.delete(EntityTypes.task, t.id)
        for (h in core.store.list(EntityTypes.habit)) core.store.delete(EntityTypes.habit, h.id)
        for (c in core.store.list(EntityTypes.habitCheckin)) core.store.delete(EntityTypes.habitCheckin, c.id)
        for (c in core.store.list(EntityTypes.countdown)) core.store.delete(EntityTypes.countdown, c.id)
        for (e in core.store.list(EntityTypes.calendarEvent)) if (!e.deleted) remote(EntityTypes.calendarEvent, e.copy(deleted = true))
        remote(EntityTypes.calendarAccount, CalendarAccount(id = "dbg", email = "me@example.com"))
        for ((name, hex) in COLOURS) remote(EntityTypes.calendarSource, CalendarSource(id = "dbg-$name", accountId = "dbg", name = name, color = hex))
    }

    private fun list(name: String, colour: String) = core.store.list(EntityTypes.project).firstOrNull { it.name == name && !it.deleted }?.id ?: core.listActions.createList(name, COLOURS[colour]!!).id

    fun seed(scene: String) {
        wipe()
        if (scene == "none") return
        val home = list("Home", "green")
        val town = list("Town", "blue")
        val empty = scene == "empty"
        habit("Drink water", "glass", "blue", if (empty) 8.0 else 5.0, 8.0)
        habit("Stretch", "stretch", "green", 1.0)
        habit("Walk after lunch", "shoe", "teal", if (empty) 1.0 else 0.0)
        habit("Read 20 pages", "book", "violet")
        habit("Water plants", "plant", "green", 1.0)
        habit("In bed by 23:00", "moon", "violet")
        // Tomorrow, and the trip after it.
        task("Buy flowers for the table", home, day = 1, from = 9.0)
        task("Wrap the gifts", home, 3, day = 1)
        event("New Year's Eve dinner", 19.0, 22.0, "amber", day = 1)
        when (scene) {
            "board" -> board(home, town)
            "empty" -> repeat(6) { i -> core.actions.create("Done $i", null, projectId = home, due = at(0, 0.0)).let { core.actions.complete(it.id) } }
            "edge" -> edge(home, town)
            "many" -> {
                board(home, town)
                for (i in 1..30) task("Sắp xếp lại ngăn kéo số $i", home, listOf(0, 1, 3, 5)[i % 4])
                for (i in 1..9) task("Trả sách mượn lần $i", town, day = -i)
                habit("Practise guitar", "music", "amber"); habit("Tidy the desk", "sponge", "teal"); habit("Call home", "chat", "pink", 1.0)
            }
        }
    }

    private fun board(home: String, town: String) {
        task("Book the train to Đà Lạt", town, 5, day = -2)
        task("Renew the passport photos", town)
        task("Order film for the camera", town, 1)
        task("Fix the bike light", home, 3)
        event("Guitar lesson", 10.0, 11.0)
        task("Pick up the framed photos", town, 3, from = 11.5)
        event("Lunch with Grandma", 13.0, 14.5, "pink")
        task("Repot the monstera", home, from = 15.0, to = 16.0)
        task("Return the library books", town, from = 17.0)
        event("Film night", 19.0, 21.0)
    }

    private fun edge(home: String, town: String) {
        task("Đặt vé tàu đi Đà Lạt cho cả nhà trước khi hết chỗ, nhớ chọn toa giường nằm", town, 5, day = -2)
        task("Gọi thợ sửa máy lạnh", home, from = 7.0)
        task("Mua quà sinh nhật cho bà ngoại và gói lại cho thật đẹp trước cuối tuần này", home, 3)
        event("Hội sách mùa đông ở công viên thành phố", 0.0, 24.0, "pink", allDay = true)
        event("Đường hoa mở cửa", 0.0, 24.0, "amber", allDay = true)
        event("Ông bà ở chơi", 0.0, 24.0, "green", allDay = true)
        event("Chuyến xe đêm về", -2.0, 1.5, "blue")
        event("Buổi tập đàn ghi-ta với thầy và các bạn trong nhóm nhạc", 10.0, 12.0)
        task("Dọn lại góc làm việc và phân loại giấy tờ cũ", home, 5, from = 10.25, to = 11.0)
        event("Cà phê", 10.5, 11.25, "amber")
        event("Bốn việc cùng lúc", 10.5, 11.5, "pink")
        task("Gửi thư", town, from = 13.0)
        task("Lấy ảnh đã đóng khung ở tiệm gần chợ", town, 3, from = 13.5)
        event("Ăn trưa với bà ngoại ở quán quen gần hồ, nhớ mang theo ảnh", 14.0, 15.5, "pink")
        event("Tiệc giao thừa kéo dài qua nửa đêm", 22.5, 26.0, "amber")
        task("Uống thuốc", home, 1, from = 23.9)
    }

    companion object {
        val SCENES = listOf("board", "empty", "edge", "many", "none")
        private val COLOURS = mapOf("amber" to "#E39A52", "green" to "#6CBF7A", "blue" to "#5F8FE0", "violet" to "#9479E0", "pink" to "#DD78A8")
    }
}
