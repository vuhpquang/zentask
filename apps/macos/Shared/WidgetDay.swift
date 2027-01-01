import Foundation

/*
 * What the widgets show at one moment, worked out from the snapshot and the presses the app hasn't seen yet. Pure, unit tested
 * (`WidgetDayTests`). The same rules as the tablet's widgets (`DayWidgetModel.kt`). Lengths are points, minutes count from midnight.
 */

typealias WidgetLine = WidgetSnapshot.Line

/// A row of a list: something to do, the words above some of them, or how many there is no room for.
enum WidgetRow: Equatable {
    enum Caption: Equatable { case overdue, earlier, anyTime, allDay, today, tomorrow }
    enum Look: Equatable { case plain, late }

    /// `count` nil = no number.
    case caption(Caption, Int?)
    /// "Nothing left for today".
    case clear
    case line(WidgetLine, Look)
    case more(Int, late: Bool)
}

/// The card of "Now and next".
enum WidgetNow: Equatable {
    case on(WidgetLine)
    /// Nothing on: until the next thing, or nil = for the rest of the day, with `left` tasks that have no hour or missed it.
    case free(until: Int64?, left: Int)
    case clear(done: Int)
}

struct WidgetHabitCell: Equatable, Identifiable {
    var habit: WidgetSnapshot.Habit
    var done: Bool
    /// nil = yes / no.
    var share: Double?
    var line: String
    var id: String { habit.id }
}

struct WidgetDay {
    let date: Date
    let calendar: Calendar
    /// yyyyMMdd
    let stamp: Int
    /// Minutes after midnight.
    let minute: Int
    var overdue: [WidgetLine]
    var allDay: [WidgetLine] = []
    var timed: [WidgetLine] = []
    var anyTime: [WidgetLine] = []
    var tomorrow: [WidgetLine] = []
    /// Today's tasks and the six days after it, days without tasks left out.
    var week: [(stamp: Int, lines: [WidgetLine])] = []
    var habits: [WidgetHabitCell] = []
    var done = 0
    /// False when ZenTask has been closed for more than a week: an empty list would say "nothing left" about a day nobody knows.
    let isKnown: Bool

    private var now: Int64 { Int64(date.timeIntervalSince1970 * 1000) }

    init(_ snapshot: WidgetSnapshot, at date: Date, pending: [WidgetPress] = [], calendar: Calendar = .current) {
        let s = snapshot.applying(pending, at: date, calendar)
        self.date = date
        self.calendar = calendar
        let stamp = DayStamp.of(date, calendar)
        self.stamp = stamp
        let c = calendar.dateComponents([.hour, .minute], from: date)
        minute = (c.hour ?? 0) * 60 + (c.minute ?? 0)

        // The app is closed and the day has changed: what was open is overdue now.
        let gone = s.days.filter { $0.stamp < stamp }
        isKnown = s.days.contains { $0.stamp == stamp }
        overdue = s.overdue + gone.flatMap { d in
            (d.timed + d.anyTime).filter(\.isTask).map { var l = $0; l.day = d.stamp; return l }
        }
        if let today = s.days.first(where: { $0.stamp == stamp }) {
            allDay = today.allDay
            timed = today.timed
            anyTime = today.anyTime
        }
        let ahead = s.days.filter { $0.stamp > stamp }
        if let next = ahead.first, DayStamp.distance(stamp, next.stamp, calendar) == 1 { tomorrow = next.allDay + next.timed + next.anyTime }
        let days = [(stamp, timed.filter(\.isTask) + anyTime)] + ahead.prefix(6).map { ($0.stamp, $0.timed.filter(\.isTask) + $0.anyTime) }
        week = days.filter { !$0.1.isEmpty }.map { (stamp: $0.0, lines: $0.1) }
        let same = s.day == stamp
        habits = s.habits.filter { $0.days.contains(stamp) }.map { h in
            WidgetHabitCell(habit: h, done: same && h.done, share: h.share.map { same ? $0 : 0 }, line: same || h.share == nil ? h.line : "")
        }
        done = same ? s.doneToday : 0
    }

    var habitsLeft: Int { habits.filter { !$0.done }.count }

    /// Every task of today is ticked and every event is over (an all-day one doesn't count).
    var nothingLeft: Bool { overdue.isEmpty && anyTime.isEmpty && !timed.contains { $0.isTask || $0.over > now } }

    private func isLate(_ l: WidgetLine) -> Bool { l.start != nil && l.over <= now }

    /// Today's tasks in one list: overdue, by the clock, any time.
    var tasks: [WidgetRow] {
        overdue.map { .line($0, .late) } + timed.filter(\.isTask).map { .line($0, isLate($0) ? .late : .plain) } + anyTime.map { .line($0, .plain) }
    }

    /// The tasks a press on "Move all to today" is about.
    var toMove: [WidgetLine] { overdue }

    // MARK: Lists

    private static func tasks(_ lines: [WidgetLine]) -> Int { lines.filter(\.isTask).count }

    /// The list beside the hours, which start at `firstHour`: what isn't in them. Tomorrow when that is nothing.
    func sideList(firstHour: Int, height: CGFloat, fit: WidgetFit) -> [WidgetRow] {
        // Nobody can scroll up to a task whose hour has gone by.
        let earlier = timed.filter { $0.isTask && minutes($0).upperBound <= firstHour * 60 }
        let rest = allDay + anyTime
        return nothingLeft || overdue.isEmpty && earlier.isEmpty && rest.isEmpty
            ? (allDay.map { .line($0, .plain) }) + free(height: height - fit.row * CGFloat(allDay.count), fit: fit)
            : fit.rows([(.overdue, overdue, .late), (.earlier, earlier, .late), (anyTime.isEmpty ? .allDay : .anyTime, rest, .plain)], height: height)
    }

    /// Everything in one list under "Overdue" and "Today".
    func longList(height: CGFloat, fit: WidgetFit) -> [WidgetRow] {
        if nothingLeft { return free(height: height, fit: fit) }
        let late = timed.filter { $0.isTask && isLate($0) }.map(\.id)
        let today = timed.filter(\.isTask) + anyTime
        return fit.rows([(.overdue, overdue, .late), (.today, today, .plain)], height: height).map { row in
            if case .line(let l, .plain) = row, late.contains(l.id) { return .line(l, .late) }
            return row
        }
    }

    /// Nothing left: tomorrow, as much of it as fits. Without "nothing left" when something of today is still in the hours.
    func free(height: CGFloat, fit: WidgetFit) -> [WidgetRow] {
        let head: [WidgetRow] = nothingLeft ? [.clear] : []
        let room = height - (nothingLeft ? fit.row + fit.gap : 0)
        guard !tomorrow.isEmpty, room >= fit.caption + fit.row else { return head }
        let rows = fit.rows([(.tomorrow, tomorrow, .plain)], height: room)
        return head + rows.map { if case .caption(let c, _) = $0 { .caption(c, nil) } else { $0 } }
    }

    // MARK: Now

    func next() -> [WidgetLine] { timed.filter { ($0.start ?? 0) > now } }

    /// Of several things at once the one that began last says best what is going on.
    private var on: [WidgetLine] {
        timed.filter { ($0.start ?? 0) <= now && now < $0.over }.sorted { ($0.start ?? 0, $1.over) > ($1.start ?? 0, $0.over) }
    }

    /// What is on besides the card, then what comes.
    var coming: [WidgetLine] { Array(on.dropFirst()) + next() }

    var card: WidgetNow {
        if let first = on.first { return .on(first) }
        if nothingLeft { return .clear(done: done) }
        return .free(until: next().first?.start, left: overdue.count + anyTime.count + timed.filter { $0.isTask && isLate($0) }.count)
    }

    // MARK: Hours

    /// The line's part of this day in minutes after midnight.
    func minutes(_ l: WidgetLine) -> ClosedRange<Int> {
        func minute(_ ms: Int64) -> Int {
            let d = Date(timeIntervalSince1970: Double(ms) / 1000)
            let s = DayStamp.of(d, calendar)
            if s != stamp { return s < stamp ? 0 : 24 * 60 }
            let c = calendar.dateComponents([.hour, .minute], from: d)
            return (c.hour ?? 0) * 60 + (c.minute ?? 0)
        }
        let a = minute(l.start ?? 0)
        return a...max(a, minute(l.over))
    }
}

/// What of a list fits. Nothing scrolls on a widget, so the rest is one line with a count.
struct WidgetFit {
    var row: CGFloat
    var caption: CGFloat = 22
    /// Above every caption but the first.
    var gap: CGFloat = 4
    /// Overdue tasks when not everything fits: with more, today itself would be out of sight.
    var late = 2

    func rows(_ sections: [(WidgetRow.Caption, [WidgetLine], WidgetRow.Look)], height: CGFloat) -> [WidgetRow] {
        let shown = sections.filter { !$0.1.isEmpty }
        guard !shown.isEmpty else { return [] }
        var left = max(0, Int((height - caption * CGFloat(shown.count) - gap * CGFloat(shown.count - 1)) / row))
        let all = shown.reduce(0) { $0 + $1.1.count } <= left
        var out: [WidgetRow] = []
        for (i, (kind, lines, look)) in shown.enumerated() {
            out.append(.caption(kind, lines.contains(where: \.isTask) ? lines.filter(\.isTask).count : lines.count))
            // Each section after this one keeps a row for itself.
            let room = max(0, left - (shown.count - 1 - i))
            var take = lines.count
            if !all {
                let limit = look == .late && i < shown.count - 1 ? min(late, room) : room
                take = lines.count <= limit ? lines.count : max(0, min(limit, room - 1))
            }
            out += lines.prefix(take).map { .line($0, look) }
            left -= take
            if take < lines.count, room > take {
                out.append(.more(lines.count - take, late: look == .late))
                left -= 1
            }
        }
        return out
    }
}

/// A block of the hours: `line`, or nil = `more` things that don't fit beside the others. `top` counts from the first hour's line.
struct WidgetBlock: Equatable {
    var line: WidgetLine?
    var top: CGFloat
    var height: CGFloat
    var column: Int
    var columns: Int
    var more = 0
}

/// Things that overlap, each with the first column that is free.
private struct Cluster {
    var lines: [(line: WidgetLine, from: Int, to: Int, column: Int)] = []
    var columns: Int { (lines.map(\.column).max() ?? 0) + 1 }

    static func of(_ spans: [(line: WidgetLine, from: Int, to: Int)]) -> [Cluster] {
        var out: [Cluster] = [], end = -1, ends: [Int] = []
        for s in spans.sorted(by: { ($0.from, $1.to) < ($1.from, $0.to) }) {
            if s.from >= end { out.append(Cluster()); ends = [] }
            let column: Int
            if let free = ends.firstIndex(where: { $0 <= s.from }) { column = free; ends[free] = s.to } else { column = ends.count; ends.append(s.to) }
            out[out.count - 1].lines.append((s.line, s.from, s.to, column))
            end = max(end, s.to)
        }
        return out
    }
}

enum WidgetHours {
    /// The first hour shown: one before now, or earlier when the rest of the day wouldn't fill the `shown` hours there is room for.
    static func first(minute: Int, shown: CGFloat) -> Int { min(23, max(0, min(minute / 60 - 1, Int(floor(24 - shown))))) }

    /// Where the things of the day go below the line of `firstHour`, one hour being `hour` high and no block lower than `least`.
    static func blocks(_ day: WidgetDay, firstHour: Int, hour: CGFloat, least: CGFloat, maxColumns: Int) -> [WidgetBlock] {
        let from = firstHour * 60
        let lowest = Int(ceil((least + 1) / hour * 60))
        func y(_ m: Int) -> CGFloat { CGFloat(m - from) * hour / 60 }
        let spans: [(line: WidgetLine, from: Int, to: Int)] = day.timed.compactMap { l in
            let part = day.minutes(l)
            guard part.upperBound > from else { return nil }
            let start = min(max(part.lowerBound, from), 24 * 60 - lowest)
            return (l, start, max(part.upperBound, start + lowest))
        }
        return Cluster.of(spans).flatMap { c -> [WidgetBlock] in
            let columns = min(c.columns, maxColumns)
            let fit = c.lines.filter { c.columns <= maxColumns || $0.column < columns - 1 }
            let rest = c.lines.filter { c.columns > maxColumns && $0.column >= columns - 1 }
            var out = fit.map { WidgetBlock(line: $0.line, top: y($0.from) + 1, height: y($0.to) - y($0.from) - 1, column: $0.column, columns: columns) }
            if let top = rest.map(\.from).min(), let bottom = rest.map(\.to).max() {
                out.append(WidgetBlock(line: nil, top: y(top) + 1, height: y(bottom) - y(top) - 1, column: columns - 1, columns: columns, more: rest.count))
            }
            return out
        }
    }
}

/// The whole day as one bar: 8 to 22, or longer when something is on (or it is) earlier or later.
struct WidgetRibbon {
    struct Piece { var line: WidgetLine; var from: Int; var to: Int; var lane: Int; var lanes: Int }

    let from: Int
    let to: Int
    let pieces: [Piece]
    let now: Int

    init(_ day: WidgetDay) {
        let spans: [(line: WidgetLine, from: Int, to: Int)] = day.timed.map { l in let m = day.minutes(l); return (l, m.lowerBound, m.upperBound) }.filter { $0.to > $0.from }
        let hour = day.minute / 60
        from = min(8, hour, (spans.map(\.from).min() ?? 24 * 60) / 60)
        to = max(22, hour + 1, Int(ceil(Double(spans.map(\.to).max() ?? 0) / 60)))
        now = day.minute
        pieces = Cluster.of(spans).flatMap { c in c.lines.map { Piece(line: $0.line, from: $0.from, to: $0.to, lane: $0.column, lanes: c.columns) } }
    }

    /// The hours written under the bar when it is `width` wide and a label needs `label` of it.
    func ticks(width: CGFloat, label: CGFloat) -> [Int] {
        let hour = width / CGFloat(to - from)
        let step = [2, 4, 6].first { CGFloat($0) * hour >= label * 1.5 + 4 } ?? 12
        return Array(stride(from: from, through: to, by: step))
    }
}

// MARK: - Presses the app hasn't applied

extension WidgetSnapshot {
    /// The snapshot as it will be once the app has applied `pending`.
    func applying(_ pending: [WidgetPress], at date: Date, _ calendar: Calendar = .current) -> WidgetSnapshot {
        guard !pending.isEmpty else { return self }
        var s = self
        let now = Int64(date.timeIntervalSince1970 * 1000)
        for p in pending.latest {
            switch p.kind {
            case .task:
                guard p.done, let item = p.items.first else { continue }
                let lingers = now < p.at + WidgetPress.linger
                var hit = false
                s.eachList { lines in
                    lines = lines.compactMap { l in
                        guard l.isTask, l.id == item.id, l.was == item.was else { return l }
                        hit = true
                        var t = l
                        t.ticked = true
                        return lingers ? t : nil
                    }
                }
                if hit, !lingers { s.doneToday += 1 }
            case .habit:
                guard p.day == s.day, let item = p.items.first, let i = s.habits.firstIndex(where: { $0.id == item.id }) else { continue }
                s.habits[i].done = p.done
            case .subscription:
                guard p.done, let item = p.items.first else { continue }
                s.pay(item.id, due: p.day, lingers: now < p.at + WidgetPress.linger)
            case .today:
                guard let i = s.days.firstIndex(where: { $0.stamp == p.day }) else { continue }
                let dates = Dictionary(p.items.map { ($0.id, $0.was) }, uniquingKeysWith: { a, _ in a })
                let moved = s.overdue.filter { l in dates[l.id].map { $0 == l.was } ?? false }
                s.overdue.removeAll { l in moved.contains { $0.id == l.id } }
                for var l in moved {
                    l.day = nil
                    if let start = l.start {
                        // The hour stays, the day changes.
                        let shift = Int64(DayStamp.date(p.day, calendar).timeIntervalSince(calendar.startOfDay(for: Date(timeIntervalSince1970: Double(start) / 1000))) * 1000)
                        l.start = start + shift
                        l.end = l.end.map { $0 + shift }
                        s.days[i].timed.append(l)
                    } else {
                        s.days[i].anyTime.append(l)
                    }
                }
                s.days[i].timed.sort { ($0.start ?? 0) < ($1.start ?? 0) }
            }
        }
        return s
    }

    /// The row stays a moment with its check, then it is gone: when it is due next only the app knows.
    private mutating func pay(_ id: String, due: Int, lingers: Bool) {
        for i in (subs ?? []).indices {
            guard var day = subs?[i] else { continue }
            func isIt(_ l: Sub) -> Bool { l.id == id && l.due == due }
            if lingers {
                day.rows = day.rows.map { var l = $0; if isIt(l) { l.paid = true }; return l }
            } else {
                if day.rows.contains(where: { isIt($0) && $0.late }) { day.needs = max(0, day.needs - 1) }
                day.rows.removeAll(where: isIt)
                if let next = day.next, isIt(next) { day.next = day.rows.first { !$0.late } }
            }
            subs?[i] = day
        }
    }

    private mutating func eachList(_ change: (inout [Line]) -> Void) {
        change(&overdue)
        for i in days.indices { change(&days[i].timed); change(&days[i].anyTime) }
        for i in lists.indices { change(&lists[i].lines) }
    }
}

// MARK: - When to draw again

/// The moments a widget changes by itself and when to ask for the next ones.
struct WidgetClock {
    /// macOS draws every moment of a timeline at once and refuses the whole of it when the result is too big ("too large timeline
    /// archive": 70 moments of the widest widget, 12 MB); the widget then never leaves its placeholder. A moment takes about 0.2 MB.
    static let most = 16
    /// Right after a press. macOS ignores another press until the new timeline is drawn, so this one has to be short.
    static let mostAfterPress = 3

    /// In order, the moment asked for first.
    let moments: [Date]
    let next: Date

    /// `hours` = it has a now line or a Now card, which move every 5 minutes for an hour, then every 30 in case the next timeline comes late.
    init(_ snapshot: WidgetSnapshot, pending: [WidgetPress], from date: Date, hours: Bool, calendar: Calendar = .current) {
        var out: Set<Date> = [date]
        let last = date.addingTimeInterval(hours ? 4 * 3600 : 12 * 3600)
        let leaving = pending.map { Date(timeIntervalSince1970: Double($0.at + WidgetPress.linger) / 1000 + 0.05) }.filter { $0 > date }
        out.formUnion(leaving)
        for d in snapshot.days.prefix(3) {
            out.insert(DayStamp.date(d.stamp, calendar))
            // A task turns late when its time is over.
            for l in d.timed { out.insert(Date(timeIntervalSince1970: Double(l.over) / 1000)) }
        }
        if hours {
            for d in snapshot.days.prefix(2) { for l in d.timed { if let s = l.start { out.insert(Date(timeIntervalSince1970: Double(s) / 1000)) } } }
            let minute = calendar.component(.minute, from: date)
            var t = calendar.dateInterval(of: .hour, for: date)!.start.addingTimeInterval(Double((minute / 5 + 1) * 5) * 60)
            while t <= last {
                out.insert(t)
                t += t < date.addingTimeInterval(3600) || calendar.component(.minute, from: t) % 30 != 0 ? 300 : 1800
            }
        }
        let all = out.filter { $0 >= date && $0 <= last }.sorted()
        let count = leaving.isEmpty ? Self.most : leaving.count + Self.mostAfterPress - 1
        moments = Array(all.prefix(count))
        let full = date.addingTimeInterval(hours ? 3600 : 12 * 3600)
        next = all.count <= count ? full : min(full, max(moments[moments.count - 1], date.addingTimeInterval(leaving.isEmpty ? 15 * 60 : 60)))
    }
}
