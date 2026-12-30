import SwiftUI
import WidgetKit

/// What the Today widget lists (its Edit panel).
enum WidgetList: Equatable {
    case today, week
    /// A list of the owner's.
    case list(String)

    init(id: String?) {
        switch id {
        case nil, "today": self = .today
        case "week": self = .week
        case let id?: self = .list(id)
        }
    }
}

/// Today: small, medium, large, and extra large with the day's hours.
struct TodayWidgetView: View {
    let snapshot: WidgetSnapshot
    let day: WidgetDay
    let family: WidgetFamily
    let list: WidgetList
    let words: WidgetWords
    let pretend: WidgetRenderingMode?
    private let chosen: WidgetSnapshot.List?

    init(snapshot: WidgetSnapshot, day: WidgetDay, family: WidgetFamily, list: WidgetList = .today, words: WidgetWords = WidgetWords(), pretend: WidgetRenderingMode? = nil) {
        (self.snapshot, self.day, self.family, self.words, self.pretend) = (snapshot, day, family, words, pretend)
        if case .list(let id) = list {
            // A list that is gone: Today again.
            chosen = snapshot.lists.first { $0.id == id }
            self.list = chosen == nil ? .today : list
        } else {
            chosen = nil
            self.list = list
        }
    }

    var body: some View {
        WidgetShell(snapshot: snapshot, pretend: pretend) { inks in
            switch (family, self.list) {
            case (.systemExtraLarge, _): DayWithHours(day: day, list: list, title: title, lines: lines, words: words)
            case (.systemLarge, .week): WeekView(day: day, words: words)
            case (.systemLarge, _): large(inks)
            case (.systemMedium, _): medium(inks)
            default: small(inks)
            }
        }
        .widgetURL(link.url)
    }

    private var title: String {
        switch list {
        case .today: "Today"
        case .week: "Next 7 days"
        case .list: chosen?.name ?? "List"
        }
    }

    private var link: WidgetLink { list == .week ? .week : .area("today") }

    /// The rows of a list that isn't Today.
    private var lines: [WidgetRow]? {
        switch list {
        case .today: nil
        case .week: day.week.flatMap { d in d.lines.map { l in .line(labelled(l, d.stamp), .plain) } }
        case .list: (chosen?.lines ?? []).map { l in .line(l, l.day.map { $0 < day.stamp } ?? false ? .late : .plain) }
        }
    }

    /// A task of a later day says which day instead of its hour.
    private func labelled(_ l: WidgetLine, _ stamp: Int) -> WidgetLine {
        guard stamp != day.stamp else { return l }
        var l = l
        l.day = stamp
        return l
    }

    private func side(_ l: WidgetLine) -> String { list == .today ? words.side(l, on: day.stamp) : WeekView.side(l, day, words) }

    // MARK: Sizes

    private func small(_ inks: WidgetInks) -> some View {
        let rows = lines ?? day.tasks
        return VStack(alignment: .leading, spacing: 0) {
            WidgetHeader(title: title, size: 15) {
                if !rows.isEmpty { Text("\(rows.count)").ink(13, .semibold, inks.secondary).monospacedDigit() }
            }
            if rows.isEmpty {
                clear(inks)
            } else {
                Spacer(minLength: 0)
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(Array(rows.prefix(2).enumerated()), id: \.offset) { _, r in if case .line(let l, let look) = r { twoLines(l, look == .late, inks) } }
                }
                if rows.count == 1 { Spacer(minLength: 0) }
            }
        }
        .padding(EdgeInsets(top: 12, leading: 10, bottom: 12, trailing: 14))
    }

    private func twoLines(_ l: WidgetLine, _ late: Bool, _ inks: WidgetInks) -> some View {
        HStack(alignment: .top, spacing: 3) {
            WidgetTick(line: l, height: 18)
            VStack(alignment: .leading, spacing: 0) {
                Text(l.title).ink(WidgetSize.title, .regular, l.ticked ? inks.secondary : inks.text, lines: 2).strikethrough(l.ticked).fixedSize(horizontal: false, vertical: true)
                let s = side(l)
                if !s.isEmpty { Text(s).ink(WidgetSize.side, .regular, late ? inks.overdue : inks.secondary).monospacedDigit() }
            }
        }
    }

    /// Small, nothing to do: that, and the first thing of tomorrow.
    private func clear(_ inks: WidgetInks) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .top, spacing: 7) {
                WidgetCheck()
                Text(list == .today ? "Nothing left for today" : "Nothing left").ink(WidgetSize.title, .semibold, inks.text, lines: 2)
            }
            .padding(.top, 8)
            Spacer(minLength: 0)
            if list == .today, let next = day.tomorrow.first {
                Text("Tomorrow").ink(WidgetSize.caption, .semibold, inks.secondary)
                Text(next.title).ink(WidgetSize.title, .regular, inks.text)
                if let start = next.start { Text(words.at(start)).ink(WidgetSize.side, .regular, inks.secondary).monospacedDigit() }
            }
        }
        .padding(.leading, 5)
    }

    private func medium(_ inks: WidgetInks) -> some View {
        let rows = lines ?? day.tasks
        let sub = [list == .today ? words.long(day.stamp) : "", rows.isEmpty ? "" : "\(rows.count)"].filter { !$0.isEmpty }.joined(separator: " · ")
        return VStack(alignment: .leading, spacing: 0) {
            WidgetHeader(title: title, sub: sub, size: 17) { WidgetAddButton() }
            Spacer(minLength: 0).frame(maxHeight: 6)
            if rows.isEmpty {
                WidgetRows(rows: list == .today ? day.free(height: 112, fit: WidgetFit(row: 28, gap: 0)) : [.clear], day: day, gap: 0, words: words)
            } else {
                ForEach(Array(rows.prefix(3).enumerated()), id: \.offset) { _, r in
                    if case .line(let l, let look) = r { WidgetLineRow(line: l, side: side(l), late: look == .late, height: 32) }
                }
            }
        }
        .padding(EdgeInsets(top: 12, leading: 14, bottom: 0, trailing: 14))
    }

    private func large(_ inks: WidgetInks) -> some View {
        let fit = WidgetFit(row: 30, gap: 6)
        let height: CGFloat = 280
        return VStack(alignment: .leading, spacing: 0) {
            WidgetHeader(title: title, sub: list == .today ? words.long(day.stamp) : "") { WidgetAddButton() }.padding(.bottom, 8)
            if let lines {
                ListRows(rows: lines, room: Int(height / 30), row: 30, side: side)
            } else {
                WidgetRows(rows: day.longList(height: height, fit: fit), day: day, row: 30, gap: 6, words: words)
            }
        }
        .padding(14)
    }
}

/// Rows without captions, the last one a count when there are more.
private struct ListRows: View {
    @Environment(\.widgetInks) private var inks
    let rows: [WidgetRow]
    let room: Int
    let row: CGFloat
    let side: (WidgetLine) -> String

    var body: some View {
        let shown = rows.count <= room ? rows : Array(rows.prefix(room - 1))
        VStack(alignment: .leading, spacing: 0) {
            if rows.isEmpty {
                HStack(spacing: 9) { WidgetCheck(); Text("Nothing left").ink(WidgetSize.title, .semibold, inks.text) }.padding(.leading, 5).frame(height: row)
            }
            ForEach(Array(shown.enumerated()), id: \.offset) { _, r in
                if case .line(let l, let look) = r { WidgetLineRow(line: l, side: side(l), late: look == .late, height: row) }
            }
            if rows.count > shown.count {
                Text("\(rows.count - shown.count) more").ink(WidgetSize.title, .regular, inks.secondary).padding(.leading, WidgetSize.lead + 3).frame(height: row)
            }
        }
    }
}

// MARK: - Next 7 days

/// The week, a day's name beside its tasks.
struct WeekView: View {
    @Environment(\.widgetInks) private var inks
    let day: WidgetDay
    var words = WidgetWords()
    var height: CGFloat = 282
    var header = true

    /// The hour, or the day of a task that isn't for today.
    static func side(_ l: WidgetLine, _ day: WidgetDay, _ words: WidgetWords) -> String {
        guard let d = l.day, d != day.stamp else { return l.start.map(words.at) ?? "" }
        if d < day.stamp { return words.side(l, on: day.stamp) }
        return DayStamp.distance(day.stamp, d, day.calendar) < 7 ? words.weekday(d) : words.short(d)
    }

    private static let row: CGFloat = 27
    private static let gap: CGFloat = 4
    private static let nameWidth: CGFloat = 46

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if header { WidgetHeader(title: "Next 7 days") { WidgetAddButton() }.padding(.bottom, 6) }
            let shown = Self.fit(day.week.map(\.lines.count), rows: Int((height - Self.gap * CGFloat(max(0, day.week.count - 1))) / Self.row))
            if day.week.isEmpty {
                HStack(spacing: 9) { WidgetCheck(); Text("Nothing in the next 7 days").ink(WidgetSize.title, .semibold, inks.text) }.padding(.leading, 5).frame(height: 28)
            }
            VStack(alignment: .leading, spacing: Self.gap) {
                ForEach(Array(zip(day.week, shown).enumerated()), id: \.offset) { _, pair in
                    let (d, count) = pair
                    if count > 0 {
                        HStack(alignment: .top, spacing: 0) {
                            Text(d.stamp == day.stamp ? "Today" : words.weekday(d.stamp)).ink(12, .semibold, d.stamp == day.stamp ? inks.accent : inks.secondary)
                                .fixedSize().padding(.leading, 5).padding(.top, 6).frame(width: Self.nameWidth, alignment: .leading)
                            VStack(alignment: .leading, spacing: 0) {
                                let all = d.lines.count <= count
                                ForEach(d.lines.prefix(all ? count : count - 1)) { l in
                                    WidgetLineRow(line: l, side: l.start.map(words.at) ?? "", late: d.stamp == day.stamp && l.start != nil && l.over <= Int64(day.date.timeIntervalSince1970 * 1000), height: Self.row)
                                }
                                if !all {
                                    Link(destination: WidgetLink.week.url) {
                                        Text("\(d.lines.count - count + 1) more").ink(WidgetSize.title, .regular, inks.secondary)
                                            .frame(maxWidth: .infinity, alignment: .leading).padding(.leading, WidgetSize.lead + 3).frame(height: Self.row).contentShape(Rectangle())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        .padding(header ? 14 : 0)
    }

    /// Rows for each day, a "3 more" line counted in: every day keeps one or two before a busy one gets a third.
    static func fit(_ counts: [Int], rows: Int) -> [Int] {
        var out = counts.map { _ in 0 }
        var left = rows
        // Two rounds of one row each for every day in turn, then the rest from today on.
        for limit in [1, 2] { for i in counts.indices where left > 0 && out[i] < min(limit, counts[i]) { out[i] += 1; left -= 1 } }
        for i in counts.indices { let more = min(left, counts[i] - out[i]); out[i] += more; left -= more }
        return out
    }
}

// MARK: - The day with its hours

private struct DayWithHours: View {
    @Environment(\.widgetInks) private var inks
    let day: WidgetDay
    let list: WidgetList
    let title: String
    let lines: [WidgetRow]?
    let words: WidgetWords

    /// What the list has between the header and the habits, with and without them.
    private var room: CGFloat { day.habits.isEmpty ? 284 : 214 }

    var body: some View {
        GeometryReader { g in
            let first = WidgetHours.first(minute: day.minute, shown: (g.size.height - HoursView.top) / WidgetSize.hour)
            HStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 0) {
                    WidgetHeader(title: title, sub: words.long(day.stamp)) { WidgetAddButton() }.padding(.bottom, 6)
                    if list == .week {
                        WeekView(day: day, words: words, height: room, header: false)
                    } else if let lines {
                        ListRows(rows: lines, room: Int(room / 28), row: 28) { WeekView.side($0, day, words) }
                    } else {
                        WidgetRows(rows: day.sideList(firstHour: first, height: room, fit: WidgetFit(row: 28)), day: day, words: words)
                    }
                    Spacer(minLength: 0)
                    if !day.habits.isEmpty { HabitStrip(day: day) }
                }
                .padding(EdgeInsets(top: 14, leading: 14, bottom: 12, trailing: 14))
                .frame(maxWidth: .infinity)
                HoursView(day: day, first: first, words: words)
                    .padding(.trailing, 14)
                    .frame(width: 304)
                    .background(inks.window)
            }
        }
    }
}

/// The hours from `first` on: lines, blocks, now. An empty hour adds a task there.
struct HoursView: View {
    @Environment(\.widgetInks) private var inks
    let day: WidgetDay
    let first: Int
    var words = WidgetWords()
    /// The first hour's line.
    static let top: CGFloat = 14

    var body: some View {
        GeometryReader { g in
            let hour = WidgetSize.hour, left = WidgetSize.hourLeft, height = g.size.height, width = g.size.width - left
            let blocks = WidgetHours.blocks(day, firstHour: first, hour: hour, least: WidgetSize.blockLeast, maxColumns: 2)
            let shownHours = (first...24).filter { y($0 * 60) <= height - 2 }
            ZStack(alignment: .topLeading) {
                ForEach(shownHours, id: \.self) { h in
                    let at = y(h * 60)
                    if at + 7 <= height {
                        Text(words.hour(h)).ink(WidgetSize.side, .regular, inks.secondary).monospacedDigit().minimumScaleFactor(0.8)
                            .frame(width: WidgetSize.hourInk, height: 14, alignment: .trailing).offset(y: at - 7)
                    }
                    line(at, blocks, inks.line, height: 1, from: 0, to: width, of: width)
                    if h < 24 {
                        Link(destination: WidgetLink.add(day: day.stamp, minute: h * 60).url) {
                            // Nearly nothing, but a click needs something to land on.
                            Rectangle().fill(.white.opacity(0.004)).frame(width: width, height: hour - 1)
                        }
                        .accessibilityLabel("Add a task at \(words.hour(h))")
                        .offset(x: left, y: at + 1)
                    }
                }
                let now = y(day.minute)
                let seen = now > 0 && now < height
                if seen { line(now, blocks, inks.now, height: 2, from: -4, to: width, of: width).offset(y: -1) }
                ForEach(Array(blocks.enumerated()), id: \.offset) { _, b in block(b, width: width, height: height) }
                if seen { Circle().fill(inks.now).frame(width: WidgetSize.now, height: WidgetSize.now).offset(x: left - 7, y: now - WidgetSize.now / 2) }
            }
        }
        .clipped()
    }

    private func y(_ minute: Int) -> CGFloat { Self.top + CGFloat(minute - first * 60) * WidgetSize.hour / 60 }

    /// A line across the hours that stops at the blocks: they are see-through in one colour.
    private func line(_ y: CGFloat, _ blocks: [WidgetBlock], _ color: Color, height: CGFloat, from: CGFloat, to: CGFloat, of width: CGFloat) -> some View {
        var free: [(CGFloat, CGFloat)] = []
        var x = from
        for b in blocks.filter({ $0.top + Self.top < y && y < $0.top + Self.top + $0.height }).sorted(by: { $0.column < $1.column }) {
            let a = width / CGFloat(b.columns) * CGFloat(b.column)
            // The gap between two blocks isn't worth a line.
            if a - x > 4 { free.append((x, a)) }
            x = max(x, a + width / CGFloat(b.columns))
        }
        if to - x > 4 { free.append((x, to)) }
        return ForEach(Array(free.enumerated()), id: \.offset) { _, part in
            Rectangle().fill(color).frame(width: part.1 - part.0, height: height).offset(x: WidgetSize.hourLeft + part.0, y: y)
        }
    }

    @ViewBuilder private func block(_ b: WidgetBlock, width: CGFloat, height: CGFloat) -> some View {
        let top = b.top + Self.top
        if top < height {
            let c = inks.block(b.line == nil ? "#6B7280" : b.line?.color)
            let gap: CGFloat = b.column > 0 ? 2 : 0
            let w = width / CGFloat(b.columns) - gap
            let shown = min(height - top, b.height)
            ZStack(alignment: .topLeading) {
                c.fill
                Rectangle().fill(c.bar).frame(width: 3)
                if shown >= 24 { words(b, shown, c.ink, narrow: b.columns > 1).padding(EdgeInsets(top: b.height <= 30 ? 4 : 5, leading: 11, bottom: 0, trailing: 8)) }
            }
            .frame(width: w, height: b.height)
            .clipShape(RoundedRectangle(cornerRadius: WidgetSize.blockRadius, style: .continuous))
            .offset(x: WidgetSize.hourLeft + width / CGFloat(b.columns) * CGFloat(b.column) + gap, y: top)
        }
    }

    @ViewBuilder private func words(_ b: WidgetBlock, _ shown: CGFloat, _ ink: Color, narrow: Bool) -> some View {
        if let l = b.line {
            let two = shown >= 38, tall = shown >= 56
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: tall ? .top : .center, spacing: 0) {
                    if l.isTask { WidgetTick(line: l, color: ink, size: 14, width: 20, height: 18).padding(.leading, -3).padding(.trailing, 4) }
                    else { WidgetIconGlyph(kind: .calendar, size: 14, color: ink).frame(width: 14, height: 18).padding(.trailing, 7) }
                    Link(destination: l.link.url) {
                        HStack(spacing: 0) {
                            Text(l.title).ink(12, .semibold, ink, lines: tall ? 2 : 1).strikethrough(l.ticked).padding(.top, tall ? 1 : 0)
                            Spacer(minLength: two || narrow ? 0 : 8)
                            if !two, !narrow, let s = l.start { Text(words.at(s)).ink(WidgetSize.side, .regular, ink).monospacedDigit().fixedSize() }
                        }
                        .contentShape(Rectangle())
                    }
                }
                .frame(minHeight: 18)
                if two { Text(words.span(l)).ink(WidgetSize.side, .regular, ink).monospacedDigit().padding(.leading, 21) }
            }
        } else {
            Link(destination: WidgetLink.area("calendar").url) { Text("\(b.more) more").ink(12, .semibold, ink) }
        }
    }
}
