import Foundation
import Observation
@preconcurrency import ZenTaskShared

/// What the habit sheet shows.
enum HabitSheet: Identifiable, Hashable {
    /// `part` = the Day column its "+" was in.
    case new(part: String?)
    case edit(String)
    /// Straight to "Remind me".
    case remind(String)

    static let new = HabitSheet.new(part: nil)

    var id: String {
        switch self {
        case .new: "new"
        case .edit(let id): "edit:\(id)"
        case .remind(let id): "remind:\(id)"
        }
    }

    var habitId: String? {
        switch self {
        case .new: nil
        case .edit(let id), .remind(let id): id
        }
    }
}

/// How the Habits area is drawn; remembered on this Mac.
enum HabitView: String, CaseIterable {
    case list, day, gallery
    static let storageKey = "habits.view"
}

/// State of the Habits and Rewards areas: every habit with its stats, the Day board, coins and the store (built off the
/// main thread by the shared core, refreshed when any record changes), the selection and the month shown in the detail.
@MainActor
@Observable
final class HabitsModel {
    let core: ZenTaskCore
    let calendar: Calendar

    private(set) var rows: [HabitRow] = []
    private(set) var today: Int32 = 0
    private(set) var board: HabitDayBoard?
    private(set) var coins: Int32 = 0
    private(set) var rewards: RewardsBoard?
    /// Place and habit names by id, for rules in words.
    private(set) var names: [String: String] = [:]
    /// Habit id → its last weeks' `DayState`s, oldest first, ending today.
    private(set) var heat: [String: [Int32]] = [:]
    /// Folded group keys, remembered on this Mac.
    private(set) var folded: Set<String> = Set(UserDefaults.standard.stringArray(forKey: "habits.folded") ?? [])
    var selection: String? { didSet { UserDefaults.standard.set(selection, forKey: Self.selectionKey) } }
    var sheet: HabitSheet?
    var confirmDelete: Habit?
    var showArchived = false
    /// The week or month review is open over the views.
    var reviewing = false
    /// Any day in the month the detail's map shows.
    var month: Date = .now
    /// The Day board as just dropped, until the reload with the stored one.
    var arranged: [String: [StackSlot]]?
    /// Habit id → when its "Wait" is over.
    private(set) var waits: [String: Date] = HabitsModel.storedWaits()

    private static let selectionKey = "habits.selected"
    private static let waitsKey = "habits.waits"

    private var started = false
    private var pending: _Concurrency.Task<Void, Never>?
    /// How many screens showing this model are on screen.
    @ObservationIgnored private var visible = 0
    @ObservationIgnored private var stale = false

    func setVisible(_ on: Bool) {
        visible = max(0, visible + (on ? 1 : -1))
        if visible > 0 && stale {
            stale = false
            _Concurrency.Task { await reload() }
        }
    }

    init(core: ZenTaskCore, calendar: Calendar = CalendarModel.mondayFirst()) {
        self.core = core
        self.calendar = calendar
        selection = UserDefaults.standard.string(forKey: Self.selectionKey)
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
                guard visible > 0 else { stale = true; continue }
                pending?.cancel()
                pending = _Concurrency.Task {
                    try? await _Concurrency.Task.sleep(for: .milliseconds(80))
                    guard !_Concurrency.Task.isCancelled else { return }
                    await reload()
                }
            }
        }
    }

    private struct Loaded {
        let rows: [HabitRow]
        let today: Int32
        let board: HabitDayBoard
        let coins: Int32
        let rewards: RewardsBoard
        let names: [String: String]
        let heat: [String: [Int32]]
    }

    func reload() async {
        let core = self.core
        let heatDays = Int32((Theme.Habits.heatWeeks - 1) * 7 + weekdayIndex(.now) + 1)
        let loaded = await _Concurrency.Task.detached(priority: .userInitiated) {
            let habits = core.habits
            // Whole stacks and shields follow from the check-ins; a second pass finds nothing left to write.
            _ = habits.settle()
            let rows = habits.rows()
            return Loaded(rows: rows, today: core.todayStamp(), board: habits.day(rows: rows), coins: habits.coins(), rewards: habits.rewards(),
                          names: habits.ruleNames(), heat: Dictionary(uniqueKeysWithValues: rows.map { ($0.habit.id, $0.lastDays(count: heatDays).map(\.int32Value)) }))
        }.value
        rows = loaded.rows
        today = loaded.today
        board = loaded.board
        coins = loaded.coins
        rewards = loaded.rewards
        names = loaded.names
        heat = loaded.heat
        arranged = nil
        if selection == nil || !rows.contains(where: { $0.habit.id == selection }) {
            selection = groups.first?.rows.first?.habit.id
        }
    }

    var active: [HabitRow] { rows.filter { !$0.archived } }
    var archived: [HabitRow] { rows.filter(\.archived) }
    var selected: HabitRow? { rows.first { $0.habit.id == selection } }
    func row(_ id: String) -> HabitRow? { rows.first { $0.habit.id == id } }

    struct Group {
        let kind: HabitKind
        let rows: [HabitRow]
        var key: String { "kind:" + kind.rawValue }
    }

    /// Active habits by kind, in the list's order.
    var groups: [Group] { Self.groups(active) }

    static func groups(_ rows: [HabitRow]) -> [Group] {
        HabitKind.groups.compactMap { kind in
            let mine = rows.filter { $0.kind == kind }
            return mine.isEmpty ? nil : Group(kind: kind, rows: mine)
        }
    }

    func isFolded(_ key: String) -> Bool { folded.contains(key) }

    func toggleFold(_ key: String) {
        if folded.contains(key) { folded.remove(key) } else { folded.insert(key) }
        UserDefaults.standard.set(Array(folded).sorted(), forKey: "habits.folded")
    }

    /// The next or previous habit of the ones shown.
    func moveSelection(_ by: Int, in ids: [String]) {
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

    /// 0 = the first day of the week.
    func weekdayIndex(_ date: Date) -> Int { (calendar.component(.weekday, from: date) - calendar.firstWeekday + 7) % 7 }

    /// The last [count] days ending today, oldest first.
    func lastDays(_ count: Int = 7) -> [Date] {
        let end = date(today == 0 ? stamp(.now) : today)
        return (0..<count).reversed().compactMap { calendar.date(byAdding: .day, value: -$0, to: end) }
    }

    /// The month holding [day] as weeks of 7 cells (nil = padding before the 1st / after the last day).
    func monthGrid(_ day: Date? = nil) -> [[Date?]] {
        guard let interval = calendar.dateInterval(of: .month, for: day ?? month) else { return [] }
        let first = interval.start
        let days = calendar.range(of: .day, in: .month, for: first)?.count ?? 30
        var cells: [Date?] = Array(repeating: nil, count: weekdayIndex(first))
        cells += (0..<days).map { calendar.date(byAdding: .day, value: $0, to: first) }
        while cells.count % 7 != 0 { cells.append(nil) }
        return stride(from: 0, to: cells.count, by: 7).map { Array(cells[$0..<$0 + 7]) }
    }

    /// "M", "T", … from the first day of the week.
    var weekdayInitials: [String] {
        let s = calendar.veryShortStandaloneWeekdaySymbols
        let first = calendar.firstWeekday - 1
        return Array(s[first...] + s[..<first])
    }

    func value(_ row: HabitRow, _ stamp: Int32) -> Double { row.values[KotlinInt(value: stamp)]?.doubleValue ?? 0 }

    // MARK: Check-ins

    /// One click on a day: yes/no toggles it, a number adds the habit's step, a quit habit slips (or takes the slip back).
    func tap(_ row: HabitRow, stamp: Int32) {
        guard stamp <= today, !row.asksAmount else { return }
        let id = row.habit.id
        if row.kind == .quit {
            if row.slipStamps.contains(KotlinInt(value: stamp)) { clear(row, stamp: stamp) } else { core.habits.slip(habitId: id, stamp: stamp) }
            return
        }
        CheckIns.change(core, habitId: id, stamp: stamp) { core.habitCheckIn(habitId: id, stamp: stamp) }
    }

    func add(_ row: HabitRow, amount: Double, stamp: Int32) {
        guard stamp <= today, amount > 0 else { return }
        CheckIns.change(core, habitId: row.habit.id, stamp: stamp) { core.habitAdd(habitId: row.habit.id, stamp: stamp, amount: amount) }
    }

    func clear(_ row: HabitRow, stamp: Int32) { core.habitClear(habitId: row.habit.id, stamp: stamp) }

    func skip(_ row: HabitRow, stamp: Int32) { core.habits.skip(habitId: row.habit.id, stamp: stamp) }

    func toggleSkipToday(_ row: HabitRow) {
        if row.skippedToday { clear(row, stamp: row.todayStamp) } else { skip(row, stamp: row.todayStamp) }
    }

    /// The version for a hard day.
    func tiny(_ row: HabitRow) {
        let id = row.habit.id, stamp = row.todayStamp
        CheckIns.change(core, habitId: id, stamp: stamp) { core.habits.tiny(habitId: id, stamp: stamp) }
    }

    // MARK: Waiting out an urge

    func startWait(_ row: HabitRow, minutes: Int32) {
        let until = Date.now.addingTimeInterval(Double(minutes) * 60)
        setWait(row.habit.id, until)
        Usage.opened("habit_wait")
        ReminderRunner.shared.waitOver(row.habit, at: until, minutes: minutes)
    }

    /// "Wait 5 min" on the widget: the habit's own time, or the timer that runs already.
    func wait(_ id: String) async {
        if row(id) == nil { await reload() }
        guard let row = row(id), row.kind == .quit, waits[id] == nil else { return }
        startWait(row, minutes: row.habit.waitMinutes?.int32Value ?? HabitKinds.shared.DEFAULT_WAIT)
    }

    /// Waited it out: coins, and the timer goes.
    func wonWait(_ row: HabitRow) {
        endWait(row)
        _ = core.habits.urgeWon(habitId: row.habit.id)
    }

    func endWait(_ row: HabitRow) {
        forgetWait(row.habit.id)
        ReminderRunner.shared.cancelWait(row.habit.id)
    }

    /// The timer only (its notification was answered).
    func forgetWait(_ id: String) { setWait(id, nil) }

    private func setWait(_ id: String, _ until: Date?) {
        waits[id] = until
        UserDefaults.standard.set(waits.mapValues(\.timeIntervalSince1970), forKey: Self.waitsKey)
    }

    /// Timers survive a restart; ones from another day are forgotten.
    private static func storedWaits() -> [String: Date] {
        (UserDefaults.standard.dictionary(forKey: waitsKey) as? [String: Double] ?? [:]).mapValues(Date.init(timeIntervalSince1970:))
            .filter { Calendar.current.isDateInToday($0.value) }
    }

    // MARK: Stacks

    func slots(_ part: String) -> [StackSlot] {
        arranged?[part] ?? board?.columns.first { $0.part == part }?.items.map { StackSlot(id: $0.id, linked: $0.linked) } ?? []
    }

    /// Drops [id] into [part] at [index] (counted without it); [preview] is shown until the stored order is read back.
    func drop(_ id: String, part: String, index: Int, preview: [String: [StackSlot]]) {
        arranged = preview
        core.habits.move(id: id, part: part, index: Int32(index))
        _Concurrency.Task { await reload() }
    }

    func toggleLink(_ id: String) { core.habits.toggleLink(id: id) }

    // MARK: Habits

    /// [original] = the habit as the editor opened it (nil = new): only what the editor changed is written.
    @discardableResult
    func save(_ draft: HabitDraft, original: Habit?) -> String {
        let a = core.habitActions
        let habit = original ?? a.create(name: draft.name, icon: nil, color: nil, type: draft.type, goal: draft.goal, step: draft.step,
                                         unit: draft.unit, repeatRule: draft.repeatRule)
        let edited = draft.apply(to: habit)
        a.edit(original: habit, edited: edited)
        if draft.after != habit.after { core.habits.link(id: habit.id, after: draft.after) }
        if draft.ruleChanged { core.habits.setHabitRule(id: habit.id, rule: draft.rule) }
        // A command typed on this Mac is approved by typing it; one that came with sync still asks before its first run.
        if let script = draft.script { ScriptRunner.shared.approveEdited(habit.id, script, was: HabitScript.companion.parse(json: original?.script)) }
        if original == nil { selection = habit.id }
        return habit.id
    }

    func setRule(_ rule: ReminderRule, habitId: String) { core.habits.setHabitRule(id: habitId, rule: rule) }

    func archive(_ habit: Habit) {
        if habit.archivedAt == nil { core.habitActions.archive(id: habit.id) } else { core.habitActions.unarchive(id: habit.id) }
    }

    func delete(_ habit: Habit) {
        core.habitActions.delete(id: habit.id)
        if selection == habit.id { selection = nil }
    }
}

/// Every check-in made on this Mac goes through here, so finishing a habit can start what follows it (the next one in its
/// stack, rules that wait for it, the coins of a whole stack). Changes that arrive by sync start nothing.
@MainActor
enum CheckIns {
    static func change(_ core: ZenTaskCore, habitId: String, stamp: Int32, _ write: () -> Void) {
        let today = stamp == core.todayStamp()
        let before = today && isDone(core, habitId, stamp)
        write()
        guard today, !before, isDone(core, habitId, stamp) else { return }
        ReminderRunner.shared.finished(habitId)
    }

    static func toggle(_ core: ZenTaskCore, habitId: String, stamp: Int32) {
        change(core, habitId: habitId, stamp: stamp) { core.habitCheckIn(habitId: habitId, stamp: stamp) }
    }

    static func isDone(_ core: ZenTaskCore, _ habitId: String, _ stamp: Int32) -> Bool {
        let day = Kotlinx_datetimeLocalDate(year: stamp / 10_000, month: stamp / 100 % 100, day: stamp % 100)
        return core.habitActions.checkins(habitId: habitId, date: day).contains { $0.status == HabitCheckin.companion.DONE }
    }
}
