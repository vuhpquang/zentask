import SwiftUI
import WidgetKit
@preconcurrency import ZenTaskShared

/// Writes `widget.json`, one job at a time, off the main thread. The core and the index can be read from any thread.
private actor WidgetFeedWriter {
    private var last: WidgetSnapshot?

    func write(core: ZenTaskCore, index: TaskIndex) {
        let snapshot = WidgetFeed.make(core: core, index: index)
        guard snapshot != last else { return }
        let folder = WidgetSnapshot.folder(dev: WidgetSnapshot.isDev)
        do {
            // The widgets may write into the inbox, not make it.
            try FileManager.default.createDirectory(at: WidgetSnapshot.inbox(dev: WidgetSnapshot.isDev), withIntermediateDirectories: true)
            try JSONEncoder().encode(snapshot).write(to: folder.appendingPathComponent(WidgetSnapshot.fileName), options: .atomic)
            last = snapshot
            WidgetCenter.shared.reloadAllTimelines()
        } catch {
            last = nil
        }
    }
}

/// Keeps the desktop widgets' data (`WidgetSnapshot`) up to date: after the tasks reload, or when another look is chosen.
/// WidgetKit is asked to redraw them only when something in it changed.
@MainActor
enum WidgetFeed {
    private static let writer = WidgetFeedWriter()
    private static var source: (core: ZenTaskCore, index: TaskIndex)?
    private static var pending: _Concurrency.Task<Void, Never>?
    private static var look: [String]?
    static let enabled: Bool = {
        let env = ProcessInfo.processInfo.environment
        return env["XCTestConfigurationFilePath"] == nil && env["ZENTASK_SNAPSHOT"] == nil
    }()

    static func update(core: ZenTaskCore, index: TaskIndex) {
        guard enabled else { return }
        source = (core, index)
        if look == nil {
            look = chosenLook
            NotificationCenter.default.addObserver(forName: UserDefaults.didChangeNotification, object: nil, queue: .main) { _ in
                MainActor.assumeIsolated {
                    guard look != chosenLook else { return }
                    look = chosenLook
                    schedule()
                }
            }
        }
        schedule()
    }

    /// Writes what is known now and waits for it.
    static func flush() async {
        pending?.cancel()
        guard let source else { return }
        await writer.write(core: source.core, index: source.index)
    }

    /// Several reloads in a row (a sync page, an import) become one write.
    private static func schedule() {
        pending?.cancel()
        pending = _Concurrency.Task {
            try? await _Concurrency.Task.sleep(for: .milliseconds(300))
            guard !_Concurrency.Task.isCancelled, let source else { return }
            await writer.write(core: source.core, index: source.index)
        }
    }

    private static var chosenLook: [String] { [AppTheme.lightKey, AppTheme.darkKey].map { UserDefaults.standard.string(forKey: $0) ?? "" } }

    // MARK: Content

    /// How much of it a widget could ever show; the rest would only make the file bigger.
    private nonisolated static let overdueLimit = 300, lineLimit = 60, listLimit = 12, daysAhead: Int32 = 7, subLimit: Int32 = 6

    nonisolated static func make(core: ZenTaskCore, index: TaskIndex) -> WidgetSnapshot {
        let today = core.todayStamp()
        let boards = core.boards(index: index, days: daysAhead)
        let colours = Dictionary(index.projects.compactMap { p in p.color.map { (p.id, $0) } }, uniquingKeysWith: { a, _ in a })
        var s = WidgetSnapshot(day: Int(today))
        s.doneToday = boards.first?.doneToday.count ?? 0
        s.overdue = (boards.first?.overdue ?? []).prefix(overdueLimit).map { r in
            var l = line(r.task, colours)
            l.day = date(r.task).map { Int(core.stampOf(millis: $0)) }
            return l
        }
        let stamps = (0...Int(daysAhead)).map { i in DayStamp.of(Calendar.current.date(byAdding: .day, value: i, to: DayStamp.date(Int(today))) ?? .now) }
        s.days = zip(stamps, boards).map { stamp, b in
            WidgetSnapshot.Day(
                stamp: stamp,
                allDay: b.allDay.filter { $0.kind == "event" }.prefix(lineLimit).map { .init(id: $0.id, title: title($0.title), isTask: false, color: $0.color) },
                timed: b.schedule.prefix(lineLimit).map { item in
                    if let task = item.row?.task { return line(task, colours) }
                    return .init(id: item.id, title: title(item.title), isTask: false, color: item.color, start: item.start, end: item.end > item.start ? item.end : nil)
                },
                anyTime: b.anyTime.prefix(lineLimit).map { line($0.task, colours) })
        }
        (s.habits, s.quits) = habits(core, stamps)
        s.countdowns = core.countdownCards().filter { $0.countdown.archivedAt == nil && !$0.countdown.deleted && $0.daysLeft >= 0 }
            .sorted { $0.daysLeft < $1.daysLeft }.prefix(30)
            .map { .init(id: $0.countdown.id, name: $0.countdown.name.isEmpty ? "Countdown" : $0.countdown.name, stamp: Int(core.stampOf(millis: $0.dateMillis))) }
        s.subs = core.subscriptions.widget(days: daysAhead, rows: subLimit).map { d in
            .init(stamp: Int(d.day), ready: d.ready, needs: Int(d.needsCount), next: d.next.map(sub), rows: d.rows.map(sub))
        }
        s.lists = lists(core, index, colours)
        s.light = palette(.light)
        s.dark = palette(.dark)
        return s
    }

    private nonisolated static func title(_ s: String) -> String { s.isEmpty ? "Untitled" : s }
    private nonisolated static func date(_ t: ZenTaskShared.Task) -> Int64? { (t.startDate ?? t.dueDate)?.int64Value }

    private nonisolated static func line(_ t: ZenTaskShared.Task, _ colours: [String: String]) -> WidgetSnapshot.Line {
        var l = WidgetSnapshot.Line(id: t.id, title: title(t.title), priority: Int(t.priority), color: colours[t.projectId], was: date(t))
        if !t.isAllDay, let start = date(t) {
            l.start = start
            if t.startDate != nil, let end = t.dueDate?.int64Value, end > start { l.end = end }
        }
        return l
    }

    private nonisolated static func sub(_ r: SubWidgetRow) -> WidgetSnapshot.Sub {
        .init(id: r.subId, name: r.name, icon: r.iconId, letter: r.letter, tone: r.tone, due: Int(r.due), byHand: r.sign == .ring, late: r.late,
              line: r.line, day: r.day, away: r.away)
    }

    private nonisolated static func habits(_ core: ZenTaskCore, _ stamps: [Int]) -> ([WidgetSnapshot.Habit], [WidgetSnapshot.Quit]) {
        let rows = core.habitRows().filter { !$0.archived }
        var due: [String: [Int]] = [:]
        for r in rows where r.dueToday || r.doneToday { due[r.habit.id] = stamps.prefix(1).map { $0 } }
        for stamp in stamps.dropFirst() {
            for r in core.habitRowsOn(stamp: Int32(stamp)) where !r.archived && r.dueToday { due[r.habit.id, default: []].append(stamp) }
        }
        let icon = { (r: HabitRow) -> (String?, String?) in (r.iconId, r.iconId == nil ? HabitLook.emoji(r.habit.icon) : nil) }
        let build = rows.filter { !$0.kind.isAvoid }.compactMap { r -> WidgetSnapshot.Habit? in
            guard let days = due[r.habit.id] else { return nil }
            return .init(id: r.habit.id, name: r.habit.name, icon: icon(r).0, emoji: icon(r).1, tone: r.tone, line: HabitText.line(r).text,
                         share: r.isNumber || r.asksAmount ? r.share : nil, days: days, done: r.doneToday)
        }
        let quits = rows.filter { $0.kind == .quit }.map { r in
            WidgetSnapshot.Quit(id: r.habit.id, name: r.habit.name, icon: icon(r).0, emoji: icon(r).1, tone: r.tone,
                                count: Int(r.stats.currentStreak), wait: Int(r.habit.waitMinutes?.int32Value ?? HabitKinds.shared.DEFAULT_WAIT))
        }
        return (build, quits)
    }

    /// Every list of tasks with its next ones: dated first, then by priority.
    private nonisolated static func lists(_ core: ZenTaskCore, _ index: TaskIndex, _ colours: [String: String]) -> [WidgetSnapshot.List] {
        let open = Dictionary(grouping: index.allTasks.filter { $0.isOpen && $0.trashedAt == nil && !$0.deleted }, by: \.projectId)
        return index.projects.filter { $0.trashedAt == nil && !$0.deleted && !$0.closed && $0.kind == Project.companion.KIND_TASK }.map { p in
            let tasks = (open[p.id] ?? []).map { (task: $0, date: date($0) ?? .max) }.sorted(by: isBefore)
            return .init(id: p.id, name: p.name, lines: tasks.prefix(listLimit).map { t in
                var l = line(t.task, colours)
                l.day = date(t.task).map { Int(core.stampOf(millis: $0)) }
                return l
            })
        }
    }

    private nonisolated static func isBefore(_ a: (task: ZenTaskShared.Task, date: Int64), _ b: (task: ZenTaskShared.Task, date: Int64)) -> Bool {
        if a.date != b.date { return a.date < b.date }
        if a.task.priority != b.task.priority { return a.task.priority > b.task.priority }
        return a.task.sortOrder < b.task.sortOrder
    }

    /// The colours of the look chosen for light or dark.
    private nonisolated static func palette(_ scheme: ColorScheme) -> WidgetSnapshot.Colours {
        let dark = scheme == .dark
        let look = AppTheme.active(scheme)
        func role(_ key: KeyPath<ThemePalette, String>) -> NSColor { ActivePalette.color(ActivePalette.roleName(key), dark: dark) }
        func hex(_ c: NSColor) -> String {
            guard let c = c.usingColorSpace(.sRGB) else { return "#808080" }
            let v = [c.redComponent, c.greenComponent, c.blueComponent].map { Int((min(max($0, 0), 1) * 255).rounded()) }
            return String(format: "#%02X%02X%02X", v[0], v[1], v[2])
        }
        return .init(card: hex(look.card(scheme).map { NSColor($0) } ?? role(\.card)), window: hex(look.background.map { NSColor($0) } ?? role(\.window)),
                     text: hex(look.text.map { NSColor($0) } ?? role(\.text)), secondary: hex(role(\.secondary)), track: hex(dark ? role(\.line) : role(\.chip)), // a dark chip hardly shows on its card
                     line: hex(role(\.line)),
                     accent: hex(NSColor(look.accent)), onAccent: hex(role(\.onAccent)), soft: hex(role(\.selected)), softInk: hex(role(\.accentInk)),
                     high: hex(role(\.high)), medium: hex(role(\.medium)), low: hex(role(\.low)), none: hex(role(\.faint)), done: hex(role(\.done)), overdue: hex(role(\.overdue)))
    }
}
