import Foundation
@preconcurrency import ZenTaskShared

/*
 * What the menu bar panel shows at one moment. `MenuBarDay` and `MenuBarWords` are pure (epoch millis, no clock, no store) and
 * unit tested (`MenuBarTests`); the shared `TodayBoard` decides what belongs to today.
 */

/// A task or a calendar event of today.
struct MenuBarLine: Identifiable, Equatable {
    var id: String
    var title: String
    /// nil = no hour.
    var start: Int64?
    /// When it is over: its own end, or the length a task gets on the timeline.
    var end: Int64?
    var isTask = true
    var done = false
    var priority: Int32 = 0
    /// `#RRGGBB` of its list or calendar.
    var color: String?
}

struct MenuBarDay: Equatable {
    enum Group: Equatable { case overdue, today, anyTime }

    struct Section: Equatable {
        let group: Group
        let lines: [MenuBarLine]
    }

    /// One row of the day's line.
    enum Piece: Equatable, Identifiable {
        /// `over` = its hour has gone by.
        case line(MenuBarLine, over: Bool)
        case now
        /// Free minutes up to the next line (its id).
        case free(minutes: Int, before: String)

        var id: String {
            switch self {
            case .line(let l, _): l.id
            case .now: "now"
            case .free(_, let id): "free:" + id
            }
        }
    }

    var overdue: [MenuBarLine] = []
    /// Today's open tasks with an hour, in order.
    var timed: [MenuBarLine] = []
    var anyTime: [MenuBarLine] = []
    var events: [MenuBarLine] = []
    /// Finished today and planned at an hour of today.
    var finished: [MenuBarLine] = []
    /// Everything finished today.
    var done = 0

    var left: Int { overdue.count + timed.count + anyTime.count }
    var total: Int { left + done }
    var share: Double { total == 0 ? 0 : Double(done) / Double(total) }
    var isClear: Bool { left == 0 }

    /// Rows that show without scrolling, and the overdue ones kept when there are more: today itself must stay in sight.
    static let rowsInSight = 8
    static let overdueInSight = 3

    /// The list: `folded` = overdue tasks behind "12 more", `rest` = what is past `max` rows.
    func list(max: Int, allOverdue: Bool = false) -> (sections: [Section], folded: Int, rest: Int) {
        let fold = !allOverdue && left > Self.rowsInSight && overdue.count > Self.overdueInSight + 1
        let late = fold ? Array(overdue.prefix(Self.overdueInSight)) : overdue
        var room = max
        let all: [(Group, [MenuBarLine])] = [(.overdue, late), (.today, timed), (.anyTime, anyTime)]
        let out = all.compactMap { group, lines -> Section? in
            let shown = Array(lines.prefix(room))
            room -= shown.count
            return shown.isEmpty ? nil : Section(group: group, lines: shown)
        }
        let folded = overdue.count - late.count
        return (out, folded, left - folded - (max - room))
    }

    /// The next thing to come: a task, or with `events` whatever is first.
    func next(at now: Int64, events: Bool = false) -> MenuBarLine? {
        (timed + (events ? self.events : [])).filter { ($0.start ?? 0) > now }.min { ($0.start ?? 0) < ($1.start ?? 0) }
    }

    func isLate(_ line: MenuBarLine, at now: Int64) -> Bool { line.start != nil && (line.end ?? 0) <= now }

    /// Shortest stretch worth calling free.
    static let freeMinutes = 60
    /// Things that are over and done kept above the now line.
    static let pastShown = 2

    /// The day as a line: what was, now, what comes, with the free hours between. Empty when nothing on it is still ahead or open.
    func pieces(at now: Int64) -> [Piece] {
        let open = (events + timed).filter { $0.isTask || ($0.end ?? 0) > now }
        guard !open.isEmpty else { return [] }
        // Finished before its hour: it no longer takes any time.
        let settled = (finished + events.filter { ($0.end ?? 0) <= now }).filter { ($0.start ?? 0) <= now }.sorted(by: Self.earlier).suffix(Self.pastShown)
        let lines = (settled + open).sorted(by: Self.earlier)

        var out: [Piece] = []
        var busyUntil = now
        for line in lines where (line.start ?? 0) <= now {
            out.append(.line(line, over: (line.end ?? 0) <= now))
            if !line.done { busyUntil = Swift.max(busyUntil, line.end ?? 0) }
        }
        out.append(.now)
        for line in lines where (line.start ?? 0) > now {
            let start = line.start ?? 0
            let free = Int((start - busyUntil) / 60_000)
            if free >= Self.freeMinutes { out.append(.free(minutes: free, before: line.id)) }
            out.append(.line(line, over: false))
            busyUntil = Swift.max(busyUntil, line.end ?? start)
        }
        return out
    }

    private static func earlier(_ a: MenuBarLine, _ b: MenuBarLine) -> Bool {
        let (x, y) = (a.start ?? 0, b.start ?? 0)
        if x != y { return x < y }
        if a.isTask != b.isTask { return !a.isTask }
        return a.title < b.title
    }
}

enum MenuBarWords {
    /// "45 min", "3 h", "3 h 55 min".
    static func length(_ minutes: Int) -> String {
        let (h, m) = (minutes / 60, minutes % 60)
        if h == 0 { return "\(m) min" }
        return m == 0 ? "\(h) h" : "\(h) h \(m) min"
    }

    /// Minutes from the clock's minute to `start`.
    static func minutes(from now: Int64, to start: Int64) -> Int { Int((start - now / 60_000 * 60_000) / 60_000) }

    /// "in 25 min".
    static func until(_ start: Int64, now: Int64) -> String {
        let m = minutes(from: now, to: start)
        return m < 1 ? "now" : "in " + length(m)
    }

    /// The next task's pill in the list: how long until it within the hour, its time before that.
    static func pill(_ start: Int64, now: Int64, time: (Int64) -> String) -> String {
        minutes(from: now, to: start) < 60 ? until(start, now: now) : time(start)
    }

    static func free(_ minutes: Int) -> String { length(minutes) + " free" }
}

extension MenuBarDay {
    /// `length` = minutes a task without its own takes (Settings → Timeline).
    init(_ board: TodayBoard, length: Int, calendar: Calendar = .current, today: Date = .now) {
        func line(_ item: ScheduleItem) -> MenuBarLine {
            let end = item.end > item.start || !item.isTask ? item.end : item.start + Int64(length) * 60_000
            return MenuBarLine(id: item.id, title: item.title, start: item.start, end: end, isTask: item.isTask, priority: item.row?.task.priority ?? 0, color: item.color)
        }
        func line(_ task: ZTask) -> MenuBarLine { MenuBarLine(id: task.id, title: task.title, priority: task.priority) }
        overdue = board.overdue.map { line($0.task) }
        timed = board.schedule.filter(\.isTask).map(line)
        events = board.schedule.filter { !$0.isTask }.map(line)
        anyTime = board.anyTime.map { line($0.task) }
        finished = board.doneToday.compactMap { task in
            guard !task.isAllDay, let start = (task.startDate ?? task.dueDate)?.int64Value,
                  calendar.isDate(Date(timeIntervalSince1970: Double(start) / 1000), inSameDayAs: today) else { return nil }
            var l = line(task)
            l.start = start
            l.end = start
            l.done = true
            return l
        }
        done = board.doneToday.count
    }
}
