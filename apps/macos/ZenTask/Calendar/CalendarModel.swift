import Foundation
import Observation
@preconcurrency import ZenTaskShared

/// State of the Calendar area: view mode, the shown range, and its days (computed off the main thread
/// from the shared core, refreshed when any record changes).
@MainActor
@Observable
final class CalendarModel {
    enum Mode: String, CaseIterable, Identifiable {
        case day = "Day", week = "Week", month = "Month", year = "Year", agenda = "Agenda", multiDay = "Multi-Day", multiWeek = "Multi-Week"
        var id: String { rawValue }

        /// Single-key shortcuts (letter and number), as in the menu.
        var keys: (letter: Character, number: Character)? {
            switch self {
            case .day: ("d", "1")
            case .week: ("w", "2")
            case .month: ("m", "3")
            case .year: ("y", "4")
            case .agenda: ("a", "5")
            default: nil
            }
        }

        var detail: String? {
            switch self {
            case .multiDay: "5 days"
            case .multiWeek: "2 weeks"
            default: nil
            }
        }

        /// Hour-grid modes (the others are day cells or lists).
        var isGrid: Bool { self == .day || self == .week || self == .multiDay }
    }

    let core: ZenTaskCore
    var calendar: Calendar

    var mode: Mode = .week { didSet { _Concurrency.Task { await reload() } } }
    var anchor: Date = .now { didSet { _Concurrency.Task { await reload() } } }
    /// How many days Multi-Day shows, and weeks Multi-Week shows (remembered on this Mac).
    var multiDays: Int = UserDefaults.standard.object(forKey: "calendar.multiDays") as? Int ?? 5 {
        didSet { UserDefaults.standard.set(multiDays, forKey: "calendar.multiDays"); if mode == .multiDay { _Concurrency.Task { await reload() } } }
    }
    var multiWeeks: Int = UserDefaults.standard.object(forKey: "calendar.multiWeeks") as? Int ?? 2 {
        didSet { UserDefaults.standard.set(multiWeeks, forKey: "calendar.multiWeeks"); if mode == .multiWeek { _Concurrency.Task { await reload() } } }
    }
    private(set) var days: [CalendarDay] = []
    private var started = false
    private var generation = 0
    private var pending: _Concurrency.Task<Void, Never>?
    /// Whether the screen showing this model is on screen (set by the view).
    /// How many of its views are on screen: while one fades into another, the new one appears before the old one is gone.
    @ObservationIgnored private var visible = 0
    @ObservationIgnored private var stale = false

    func setVisible(_ on: Bool) {
        visible = max(0, visible + (on ? 1 : -1))
        if visible > 0 && stale {
            stale = false
            _Concurrency.Task { await reload() }
        }
    }

    /// Height of one hour in the grid; pinch or ⌘-scroll to zoom.
    var hourHeight: CGFloat = Theme.Calendar.hourHeight
    /// ⌥ held: task blocks show their checkbox.
    var optionDown = false

    /// Hour height that fits [hours] into [height] points (within the zoom limits).
    func fitHours(_ hours: Int, into height: CGFloat) {
        hourHeight = min(Theme.Calendar.maxHourHeight, max(Theme.Calendar.minHourHeight, (height / CGFloat(max(hours, 1))).rounded(.down)))
    }

    func zoom(by factor: CGFloat) {
        hourHeight = min(Theme.Calendar.maxHourHeight, max(Theme.Calendar.minHourHeight, hourHeight * factor))
    }

    /// Where a task being dragged over the grid would land (placeholder), by day column.
    struct DropHover: Equatable { let dayStart: Int64; let minute: Int; var length: Int = Theme.Calendar.taskMinutes }
    /// A time range being dragged out on empty grid space (then the new-task card for it).
    struct NewRange: Equatable { let dayStart: Int64; let start: Int; let end: Int }

    var dropHover: DropHover?
    var newRange: NewRange?
    var composingRange = false
    /// Esc pressed during a range drag: ignore the rest of that gesture.
    @ObservationIgnored var rangeCancelled = false

    /// The block being dragged off the grid: its length and where in it the pointer grabbed (minutes), so the
    /// placeholder has its size. Cleared by the next ordinary mouse event.
    @ObservationIgnored var dragged: (length: Int, grab: Int)?

    /// A task's edge being dragged; kept after the release until the reloaded days show the new time.
    struct Resize: Equatable { let id: String; let dayStart: Int64; let original: MinuteSpan; var span: MinuteSpan; var released = false }
    var resize: Resize?

    /// Esc (or the drag ending somewhere else): drop placeholders and an unfinished range.
    func cancelDrags() {
        dropHover = nil
        if !composingRange, newRange != nil {
            newRange = nil
            rangeCancelled = true
        }
    }

    /// What to show and how to colour it (synced Preference `calendar.view`).
    private(set) var viewOptions: CalendarViewOptions

    init(core: ZenTaskCore, calendar: Calendar = CalendarModel.mondayFirst()) {
        self.core = core
        self.calendar = calendar
        viewOptions = core.calendarView()
    }

    func setViewOptions(_ o: CalendarViewOptions) {
        core.setCalendarView(options: o)
        viewOptions = o
        _Concurrency.Task { await reload() }
    }

    /// The Vietnamese lunar date for a day ("30", "1/10"), when lunar dates are on.
    func lunar(_ date: Date) -> String? {
        guard viewOptions.showLunar else { return nil }
        let day = Int64(calendar.startOfDay(for: date).timeIntervalSince1970 * 1000)
        if let hit = lunarCache[day] { return hit }
        let label = core.lunarLabel(dayMillis: day)
        lunarCache[day] = label
        return label
    }

    /// Lunar labels per local midnight (pure maths, but called for every cell on every render).
    @ObservationIgnored private var lunarCache: [Int64: String] = [:]

    /// Weeks start on Monday by default (Vietnamese convention; spec P5 ruling), or the day chosen in
    /// Settings → Date & Time (`calendar.weekStart`: 1 Sunday, 2 Monday, 7 Saturday).
    static func mondayFirst() -> Calendar {
        var c = Calendar(identifier: .gregorian)
        let chosen = UserDefaults.standard.integer(forKey: "calendar.weekStart")
        c.firstWeekday = [1, 2, 7].contains(chosen) ? chosen : 2
        c.timeZone = .autoupdatingCurrent
        return c
    }

    func start() {
        guard !started else { return }
        started = true
        _Concurrency.Task { await reload() }
        _Concurrency.Task {
            for await _ in core.recordChanges {
                // Coalesce bursts (a sync page) into one reload.
                // Hidden screens only note that they're stale and reload when shown.
                guard visible > 0 else { stale = true; continue }
                pending?.cancel()
                pending = _Concurrency.Task {
                    try? await _Concurrency.Task.sleep(for: .milliseconds(120))
                    guard !_Concurrency.Task.isCancelled else { return }
                    await reload()
                }
            }
        }
    }

    /// First day shown and the number of days for the current mode.
    var range: (first: Date, count: Int) {
        let day = calendar.startOfDay(for: anchor)
        switch mode {
        case .day:
            return (day, 1)
        case .week:
            let start = calendar.dateInterval(of: .weekOfYear, for: day)?.start ?? day
            return (start, 7)
        case .month:
            let monthStart = calendar.dateInterval(of: .month, for: day)?.start ?? day
            let gridStart = calendar.dateInterval(of: .weekOfYear, for: monthStart)?.start ?? monthStart
            return (gridStart, 42) // always 6 weeks
        case .multiDay:
            return (day, multiDays)
        case .multiWeek:
            return (calendar.dateInterval(of: .weekOfYear, for: day)?.start ?? day, 7 * multiWeeks)
        case .year:
            let start = calendar.dateInterval(of: .year, for: day)?.start ?? day
            let days = calendar.range(of: .day, in: .year, for: day)?.count ?? 365
            return (start, days)
        case .agenda:
            return (day, 30)
        }
    }

    private var latest: _Concurrency.Task<Void, Never>?

    /// Recomputes the shown days. A newer request (mode/date change) wins; every caller returns only
    /// once the newest result is in.
    func reload() async {
        viewOptions = core.calendarView()
        generation += 1
        let mine = generation
        let (first, count) = range
        let core = self.core
        let millis = Int64(first.timeIntervalSince1970 * 1000)
        let task = _Concurrency.Task {
            let result = await _Concurrency.Task.detached(priority: .userInitiated) { core.calendarDays(firstDayMillis: millis, count: Int32(count)) }.value
            if mine == self.generation {
                self.days = result
                if self.resize?.released == true { self.resize = nil }
            }
        }
        latest = task
        await task.value
        while let newest = latest, mine != generation {
            await newest.value
            if newest == latest { break }
        }
    }

    func next() { anchor = step(1) }
    func previous() { anchor = step(-1) }
    func today() { anchor = .now }

    private func step(_ n: Int) -> Date {
        switch mode {
        case .day: calendar.date(byAdding: .day, value: n, to: anchor) ?? anchor
        case .multiDay: calendar.date(byAdding: .day, value: multiDays * n, to: anchor) ?? anchor
        case .week, .agenda: calendar.date(byAdding: .weekOfYear, value: n, to: anchor) ?? anchor
        case .multiWeek: calendar.date(byAdding: .weekOfYear, value: multiWeeks * n, to: anchor) ?? anchor
        case .month: calendar.date(byAdding: .month, value: n, to: anchor) ?? anchor
        case .year: calendar.date(byAdding: .year, value: n, to: anchor) ?? anchor
        }
    }

    var title: String {
        let (first, count) = range
        switch mode {
        case .day: return first.formatted(.dateTime.weekday(.wide).day().month(.wide).year())
        case .month: return anchor.formatted(.dateTime.month(.wide).year())
        case .year: return anchor.formatted(.dateTime.year())
        case .week, .multiDay, .multiWeek, .agenda:
            // "21 – 27 December"; "28 Dec – 3 Jan"; the year only when it isn't this year.
            let last = calendar.date(byAdding: .day, value: count - 1, to: first) ?? first
            let thisYear = calendar.isDate(first, equalTo: .now, toGranularity: .year) && calendar.isDate(last, equalTo: .now, toGranularity: .year)
            if calendar.isDate(first, equalTo: last, toGranularity: .month) {
                let tail = thisYear ? last.formatted(.dateTime.day().month(.wide)) : last.formatted(.dateTime.day().month(.wide).year())
                return "\(calendar.component(.day, from: first)) – " + tail
            }
            let style = Date.FormatStyle.dateTime.day().month(.abbreviated)
            return first.formatted(style) + " – " + (thisYear ? last.formatted(style) : last.formatted(style.year()))
        }
    }

    func date(of day: CalendarDay) -> Date { Date(timeIntervalSince1970: Double(day.dayStart) / 1000) }

    /// Schedules a dropped task: [minute] since midnight on [day], snapped to 15 minutes; nil = all day.
    /// Ids that name a live task (drops of events or foreign text are ignored).
    func liveTaskIds(_ ids: [String]) -> [String] {
        ids.filter { id in core.task(id: id).map { !$0.deleted && $0.trashedAt == nil } ?? false }
    }

    /// Schedules a task dropped on a day column (by the day's local midnight); ignores ids that aren't live tasks.
    func schedule(taskId: String, dayStart: Int64, minute: Int) {
        guard !liveTaskIds([taskId]).isEmpty, let day = days.first(where: { $0.dayStart == dayStart }) else { return }
        schedule(taskId: taskId, on: day, minute: minute)
    }

    /// Called with a task as it was before a drop moved it (the Calendar offers Undo).
    @ObservationIgnored var moved: ((ZenTaskShared.Task) -> Void)?

    func schedule(taskId: String, on day: CalendarDay, minute: Int?) {
        let start = date(of: day)
        let before = core.task(id: taskId)
        defer { if let before { moved?(before) } }
        if let minute {
            let snapped = max(0, min(24 * 60 - Theme.Calendar.snapMinutes, (minute / Theme.Calendar.snapMinutes) * Theme.Calendar.snapMinutes))
            let when = Int64(start.addingTimeInterval(Double(snapped) * 60).timeIntervalSince1970 * 1000)
            // A timed range keeps its length when moved (as TickTick does); anything else becomes a single time.
            if let t = core.task(id: taskId), !t.isAllDay, let s = t.startDate?.int64Value, let e = t.dueDate?.int64Value, e > s {
                core.actions.setSpan(id: taskId, start: when, end: when + (e - s))
            } else {
                core.actions.setDue(id: taskId, due: KotlinLong(value: when), allDay: false)
            }
        } else {
            core.actions.setDue(id: taskId, due: KotlinLong(value: Int64(start.timeIntervalSince1970 * 1000)), allDay: true)
        }
    }
}
