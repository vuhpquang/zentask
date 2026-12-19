import Foundation
import Observation
@preconcurrency import ZenTaskShared

/// What the habit sheet shows.
enum HabitSheet: Identifiable, Hashable {
    case new
    case edit(String)
    var id: String { if case .edit(let id) = self { "edit:\(id)" } else { "new" } }
}

/// State of the Habits area: every habit with its stats (built off the main thread by the shared
/// core, refreshed when any record changes), the selection and the month shown in the detail.
@MainActor
@Observable
final class HabitsModel {
    let core: ZenTaskCore
    let calendar: Calendar

    private(set) var rows: [HabitRow] = []
    private(set) var today: Int32 = 0
    /// This week's progress (Monday to Sunday).
    private(set) var week: [HabitDay] = []
    private(set) var sections: [HabitSection] = []
    /// Folded section keys, remembered on this Mac.
    private(set) var folded: Set<String> = Set(UserDefaults.standard.stringArray(forKey: "habits.folded") ?? [])
    var selection: String?
    var sheet: HabitSheet?
    var confirmDelete: Habit?
    var showArchived = false
    /// Any day in the month the detail heatmap shows.
    var month: Date = .now

    private var started = false
    private var pending: _Concurrency.Task<Void, Never>?
    /// Whether the screen showing this model is on screen (set by the view).
    @ObservationIgnored private var visible = false
    @ObservationIgnored private var stale = false

    func setVisible(_ on: Bool) {
        visible = on
        if on && stale {
            stale = false
            _Concurrency.Task { await reload() }
        }
    }

    init(core: ZenTaskCore, calendar: Calendar = CalendarModel.mondayFirst()) {
        self.core = core
        self.calendar = calendar
    }

    func start() {
        guard !started else { return }
        started = true
        _Concurrency.Task { await reload() }
        // "Today" moves at midnight (or with a time-zone change) even when no record changes.
        _Concurrency.Task {
            for await _ in NotificationCenter.default.notifications(named: .NSCalendarDayChanged) { await reload() }
        }
        _Concurrency.Task {
            for await _ in core.recordChanges {
                // Hidden screens only note that they're stale and reload when shown.
                guard visible else { stale = true; continue }
                pending?.cancel()
                pending = _Concurrency.Task {
                    try? await _Concurrency.Task.sleep(for: .milliseconds(80))
                    guard !_Concurrency.Task.isCancelled else { return }
                    await reload()
                }
            }
        }
    }

    func reload() async {
        let core = self.core
        let (rows, today, week, sections) = await _Concurrency.Task.detached(priority: .userInitiated) {
            (core.habitRows(), core.todayStamp(), core.habitWeek(), core.habitSections())
        }.value
        self.rows = rows
        self.today = today
        self.week = week
        self.sections = sections
        if selection == nil || !rows.contains(where: { $0.habit.id == selection }) {
            selection = active.first?.habit.id
        }
    }

    var active: [HabitRow] { rows.filter { !$0.archived } }

    struct Group {
        let key: String
        /// nil when there are no sections at all (one untitled group).
        let title: String?
        let rows: [HabitRow]
    }

    /// Active habits by section (TickTick's habit sections), in section order; ones without a section last.
    var groups: [Group] {
        let live = active
        guard !sections.isEmpty else { return Self.byFrequency(live) }
        let known = Set(sections.map(\.id))
        var out = sections.compactMap { s -> Group? in
            let r = live.filter { $0.habit.sectionId == s.id }
            return r.isEmpty ? nil : Group(key: s.id, title: s.name, rows: r)
        }
        let rest = live.filter { $0.habit.sectionId.map { !known.contains($0) } ?? true }
        if !rest.isEmpty { out.append(Group(key: "others", title: "Others", rows: rest)) }
        return out
    }

    /// Without sections: Every day, Each week, Each month (by the habit's rule), in that order.
    static func byFrequency(_ rows: [HabitRow]) -> [Group] {
        let kinds: [(String, String, String)] = [("freq:daily", "Every day", "FREQ=DAILY"), ("freq:weekly", "Each week", "FREQ=WEEKLY"),
                                                 ("freq:monthly", "Each month", "FREQ=MONTHLY")]
        var out = kinds.compactMap { key, title, rule -> Group? in
            let r = rows.filter { $0.habit.repeatRule?.contains(rule) == true }
            return r.isEmpty ? nil : Group(key: key, title: title, rows: r)
        }
        let rest = rows.filter { row in !kinds.contains { row.habit.repeatRule?.contains($0.2) == true } }
        if !rest.isEmpty { out.append(Group(key: "others", title: out.isEmpty ? nil : "Other", rows: rest)) }
        return out
    }

    func isFolded(_ key: String) -> Bool { folded.contains(key) }

    func toggleFold(_ key: String) {
        if folded.contains(key) { folded.remove(key) } else { folded.insert(key) }
        UserDefaults.standard.set(Array(folded).sorted(), forKey: "habits.folded")
    }
    var archived: [HabitRow] { rows.filter(\.archived) }
    var selected: HabitRow? { rows.first { $0.habit.id == selection } }

    /// ↑/↓ in the list: the next or previous visible habit.
    func moveSelection(_ by: Int) {
        let ids = (groups.filter { !isFolded($0.key) }.flatMap(\.rows) + (showArchived ? archived : [])).map(\.habit.id)
        guard !ids.isEmpty else { return }
        let i = selection.flatMap { ids.firstIndex(of: $0) } ?? -by
        selection = ids[max(0, min(ids.count - 1, i + by))]
    }

    // MARK: Days

    func stamp(_ date: Date) -> Int32 { Self.stamp(date, calendar: calendar) }

    /// yyyyMMdd of a local day.
    nonisolated static func stamp(_ date: Date, calendar: Calendar) -> Int32 {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return Int32((c.year ?? 0) * 10_000 + (c.month ?? 0) * 100 + (c.day ?? 0))
    }

    func date(_ stamp: Int32) -> Date {
        calendar.date(from: DateComponents(year: Int(stamp / 10_000), month: Int(stamp / 100 % 100), day: Int(stamp % 100))) ?? .now
    }

    /// Monday to Sunday of the current week.
    func weekDays() -> [Date] {
        let today = date(self.today == 0 ? stamp(.now) : self.today)
        let start = calendar.dateInterval(of: .weekOfYear, for: today)?.start ?? today
        return (0..<7).compactMap { calendar.date(byAdding: .day, value: $0, to: start) }
    }

    /// The last [count] days ending today, oldest first.
    func lastDays(_ count: Int = 7) -> [Date] {
        let end = date(today == 0 ? stamp(.now) : today)
        return (0..<count).reversed().compactMap { calendar.date(byAdding: .day, value: -$0, to: end) }
    }

    /// The shown month as weeks of 7 cells (nil = padding before the 1st / after the last day).
    func monthGrid() -> [[Date?]] {
        guard let interval = calendar.dateInterval(of: .month, for: month) else { return [] }
        let first = interval.start
        let lead = (calendar.component(.weekday, from: first) - calendar.firstWeekday + 7) % 7
        let days = calendar.range(of: .day, in: .month, for: first)?.count ?? 30
        var cells: [Date?] = Array(repeating: nil, count: lead)
        cells += (0..<days).map { calendar.date(byAdding: .day, value: $0, to: first) }
        while cells.count % 7 != 0 { cells.append(nil) }
        return stride(from: 0, to: cells.count, by: 7).map { Array(cells[$0..<$0 + 7]) }
    }

    func isDone(_ row: HabitRow, _ day: Date) -> Bool { row.doneStamps.contains(KotlinInt(value: stamp(day))) }

    func value(_ row: HabitRow, _ day: Date) -> Double { row.values[KotlinInt(value: stamp(day))]?.doubleValue ?? 0 }

    func isFuture(_ day: Date) -> Bool { stamp(day) > today }

    /// Done days in the shown month and the share of its scheduled days so far (0…1). Days before the habit
    /// existed don't count; every-N-days habits only count their own days.
    func monthStats(_ row: HabitRow) -> (done: Int, rate: Double) {
        let draft = HabitDraft(habit: row.habit)
        let created = row.habit.createdAt > 0 ? calendar.startOfDay(for: Date(timeIntervalSince1970: Double(row.habit.createdAt) / 1000)) : .distantPast
        let anchor = row.habit.targetStartDate.map { date($0.int32Value) } ?? created
        let days = monthGrid().flatMap { $0 }.compactMap { $0 }.filter { !isFuture($0) && $0 >= created }
        let done = days.filter { isDone(row, $0) }.count
        let due: Double
        switch draft.frequency {
        case .daily:
            if draft.interval > 1, anchor != .distantPast {
                due = Double(days.filter { (calendar.dateComponents([.day], from: anchor, to: $0).day ?? 0) % draft.interval == 0 }.count)
            } else {
                due = Double(days.count)
            }
        case .weekdays(let set): due = Double(days.filter { set.contains(calendar.component(.weekday, from: $0)) }.count)
        case .timesAWeek(let n): due = (Double(days.count) / 7 * Double(n)).rounded(.up)
        case .timesAMonth(let n): due = Double(n)
        }
        return (done, due > 0 ? min(1, Double(done) / due) : 0)
    }

    // MARK: Actions

    /// Yes/no: toggles the day. Number: adds the habit's step. Future days are ignored.
    func tap(_ row: HabitRow, on day: Date) {
        guard !isFuture(day) else { return }
        core.habitCheckIn(habitId: row.habit.id, stamp: stamp(day))
    }

    func add(_ row: HabitRow, amount: Double, on day: Date) {
        guard !isFuture(day), amount > 0 else { return }
        core.habitAdd(habitId: row.habit.id, stamp: stamp(day), amount: amount)
    }

    func clear(_ row: HabitRow, on day: Date) {
        core.habitClear(habitId: row.habit.id, stamp: stamp(day))
    }

    /// [original] = the habit as the editor opened it (nil = new): only what the editor changed is written.
    func save(_ draft: HabitDraft, original: Habit?) {
        let a = core.habitActions
        if let original {
            a.update(original: original, name: draft.name, icon: draft.storedIcon, color: draft.color, type: draft.type,
                     goal: draft.goal, step: draft.step, unit: draft.unit, repeatRule: draft.repeatRule)
            if draft.reminders != original.reminders { a.setReminders(id: original.id, times: draft.reminders) }
            if draft.remindFrom != original.remindFrom?.intValue { a.setRemindFrom(id: original.id, day: draft.remindFrom.map { KotlinInt(value: Int32($0)) }) }
            if draft.placeId != original.placeId || (draft.placeId != nil && draft.placeTrigger != original.placeTrigger) {
                // The Mac has no editor for the place condition yet: keep what Android set.
                a.setPlace(id: original.id, placeId: draft.placeId, trigger: draft.placeTrigger,
                           mode: original.placeMode, from: original.placeFrom, to: original.placeTo)
            }
        } else {
            let h = a.create(name: draft.name, icon: draft.storedIcon, color: draft.color, type: draft.type,
                             goal: draft.goal, step: draft.step, unit: draft.unit, repeatRule: draft.repeatRule)
            if !draft.reminders.isEmpty { a.setReminders(id: h.id, times: draft.reminders) }
            if let from = draft.remindFrom { a.setRemindFrom(id: h.id, day: KotlinInt(value: Int32(from))) }
            if let place = draft.placeId { a.setPlace(id: h.id, placeId: place, trigger: draft.placeTrigger, mode: nil, from: nil, to: nil) }
            selection = h.id
        }
    }

    func archive(_ habit: Habit) {
        if habit.archivedAt == nil { core.habitActions.archive(id: habit.id) } else { core.habitActions.unarchive(id: habit.id) }
    }

    func delete(_ habit: Habit) {
        core.habitActions.delete(id: habit.id)
        if selection == habit.id { selection = nil }
    }
}

/// The editable fields of a habit, with the repeat rule in TickTick's format.
struct HabitDraft: Equatable {
    enum Frequency: Equatable {
        case daily
        /// Calendar weekdays (1 = Sunday … 7 = Saturday).
        case weekdays(Set<Int>)
        case timesAWeek(Int)
        case timesAMonth(Int)

        var isCounted: Bool { switch self { case .timesAWeek, .timesAMonth: true; default: false } }
    }

    var name = ""
    var icon = ""
    var color: String? = Palette.colors[0]
    var isNumber = false
    var goal: Double = 1
    var step: Double = 1
    var unit = ""
    var frequency: Frequency = .daily
    /// Reminder times, "HH:mm" (notifications on due days not done yet).
    var reminders: [String] = []
    /// Counted habits: reminders start on this ISO weekday (1 = Monday) or day of the month; nil = every day.
    var remindFrom: Int?
    /// Location reminder: a Place id and Place.ARRIVE / Place.LEAVE.
    var placeId: String?
    var placeTrigger = Place.companion.ARRIVE
    /// "Every N days" (from INTERVAL); the editor keeps such rules as they are.
    private(set) var interval = 1
    /// What the habit had when the editor opened: kept unless the user changes that part
    /// (TickTick icon names and rules the editor can't show, like every 2 days, survive a rename).
    private var originalRule: String?
    private var originalFrequency: Frequency?
    private var originalIcon: String?
    private var originalIconText = ""

    private static let codes = [1: "SU", 2: "MO", 3: "TU", 4: "WE", 5: "TH", 6: "FR", 7: "SA"]

    /// UserDefaults: the reminder a new habit starts with ("HH:mm"; empty = none). Settings → Habits.
    static let defaultReminderKey = "habits.defaultReminder"

    /// A new habit: starts with the default reminder time, if one is set.
    init() {
        if let time = UserDefaults.standard.string(forKey: Self.defaultReminderKey), !time.isEmpty { reminders = [time] }
    }

    init(habit: Habit) {
        name = habit.name
        icon = HabitLook.emoji(habit.icon) ?? ""
        originalIcon = habit.icon
        originalIconText = icon
        originalRule = habit.repeatRule
        color = habit.color
        isNumber = habit.type == Habit.companion.TYPE_REAL
        goal = habit.goal
        step = habit.step
        unit = habit.unit
        reminders = habit.reminders
        remindFrom = habit.remindFrom?.intValue
        placeId = habit.placeId
        placeTrigger = habit.placeTrigger ?? Place.companion.ARRIVE
        let parts = Dictionary((habit.repeatRule ?? "").replacingOccurrences(of: "RRULE:", with: "").split(separator: ";").compactMap { p -> (String, String)? in
            let kv = p.split(separator: "=", maxSplits: 1)
            return kv.count == 2 ? (kv[0].uppercased(), String(kv[1])) : nil
        }, uniquingKeysWith: { a, _ in a })
        interval = parts["INTERVAL"].flatMap(Int.init).map { max(1, $0) } ?? 1
        if let n = parts["TT_TIMES"].flatMap(Int.init), n > 0 {
            frequency = parts["FREQ"] == "MONTHLY" ? .timesAMonth(n) : .timesAWeek(n)
        } else if parts["FREQ"] == "WEEKLY", let days = parts["BYDAY"] {
            let set = Set(days.split(separator: ",").compactMap { code in Self.codes.first { $0.value == code.uppercased() }?.key })
            frequency = set.isEmpty || set.count == 7 ? .daily : .weekdays(set)
        }
        originalFrequency = frequency
    }

    /// The icon to store: the original one (even a TickTick icon name) unless the field was edited.
    var storedIcon: String? {
        let typed = icon.trimmingCharacters(in: .whitespaces)
        if originalFrequency != nil, typed == originalIconText { return originalIcon }
        return typed.isEmpty ? nil : typed
    }

    var type: String { isNumber ? Habit.companion.TYPE_REAL : Habit.companion.TYPE_BOOLEAN }

    var repeatRule: String {
        if let originalRule, frequency == originalFrequency { return originalRule }
        return switch frequency {
        case .daily: "RRULE:FREQ=DAILY;INTERVAL=1"
        case .weekdays(let set): "RRULE:FREQ=WEEKLY;BYDAY=" + [2, 3, 4, 5, 6, 7, 1].filter(set.contains).compactMap { Self.codes[$0] }.joined(separator: ",")
        case .timesAWeek(let n): "RRULE:FREQ=WEEKLY;TT_TIMES=\(n)"
        case .timesAMonth(let n): "RRULE:FREQ=MONTHLY;TT_TIMES=\(n)"
        }
    }

    var isValid: Bool {
        guard !name.trimmingCharacters(in: .whitespaces).isEmpty else { return false }
        if case .weekdays(let set) = frequency, set.isEmpty { return false }
        return !isNumber || (goal > 0 && step > 0)
    }
}
