import SwiftUI
import WidgetKit

/// The drawings of `art/habits/habit-icons.json`, read once by the widget extension (the app has its own `DrawnArt`).
enum WidgetArt {
    struct Layer { let path: Path; let ink: Ink; let width: CGFloat? }
    enum Ink { case main, ink, light, cover }
    struct Tone: Decodable {
        struct Steps: Decodable { let tile, main, ink, light: String }
        let light, dark: Steps
    }

    private struct File: Decodable {
        struct Icon: Decodable {
            struct Layers: Decodable { let k0, m, k, l, sm, sk, sl: String; let wm, wk, wl: CGFloat }
            let id: String
            let layers: Layers
        }
        let icons: [Icon]
        let tones: [String: Tone]
    }

    private static let art: (glyphs: [String: File.Icon.Layers], tones: [String: Tone]) = {
        guard let url = Bundle.main.url(forResource: "habit-icons", withExtension: "json"), let data = try? Data(contentsOf: url),
              let file = try? JSONDecoder().decode(File.self, from: data) else { return ([:], [:]) }
        return (Dictionary(file.icons.map { ($0.id, $0.layers) }, uniquingKeysWith: { a, _ in a }), file.tones)
    }()

    static func tone(_ name: String, dark: Bool) -> Tone.Steps? { (art.tones[name] ?? art.tones["blue"]).map { dark ? $0.dark : $0.light } }

    static func layers(_ id: String?) -> [Layer]? {
        guard let l = id.flatMap({ art.glyphs[$0] }) else { return nil }
        let all: [(String, Ink, CGFloat?)] = [(l.k0, .cover, nil), (l.m, .main, nil), (l.k, .ink, nil), (l.l, .light, nil), (l.sm, .main, l.wm), (l.sk, .ink, l.wk), (l.sl, .light, l.wl)]
        return all.filter { !$0.0.isEmpty }.map { Layer(path: path($0.0), ink: $0.1, width: $0.2) }
    }

    /// Absolute M L C Q Z, every token separated by one space.
    private static func path(_ d: String) -> Path {
        var out = Path(), i = 0
        let tokens = d.split(separator: " ")
        func point() -> CGPoint {
            defer { i += 2 }
            guard i + 1 < tokens.count, let x = Double(tokens[i]), let y = Double(tokens[i + 1]) else { return .zero }
            return CGPoint(x: x, y: y)
        }
        while i < tokens.count {
            let command = tokens[i]
            i += 1
            switch command {
            case "M": out.move(to: point())
            case "L": out.addLine(to: point())
            case "C": let a = point(), b = point(), end = point(); out.addCurve(to: end, control1: a, control2: b)
            case "Q": let c = point(), end = point(); out.addQuadCurve(to: end, control: c)
            case "Z": out.closeSubpath()
            default: break
            }
        }
        return out
    }
}

/// A habit's or a subscription's drawing on its tile.
struct WidgetTile: View {
    @Environment(\.widgetInks) private var inks
    let icon: String?
    var emoji: String?
    /// For a subscription without a drawing.
    var letter: String?
    let tone: String
    let size: CGFloat

    private struct Drawing: Shape {
        let layer: WidgetArt.Layer
        func path(in r: CGRect) -> Path {
            let p = layer.width.map { layer.path.strokedPath(StrokeStyle(lineWidth: $0, lineCap: .round, lineJoin: .round)) } ?? layer.path
            return p.applying(CGAffineTransform(scaleX: r.width / 48, y: r.height / 48))
        }
    }

    var body: some View {
        let t = WidgetArt.tone(tone, dark: inks.dark)
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.28, style: .continuous).fill(inks.mono ? .white.opacity(0.16) : Color(widgetHex: t?.tile ?? "#DEDEE5"))
            if let layers = WidgetArt.layers(icon) {
                ZStack {
                    ForEach(Array(layers.enumerated()), id: \.offset) { _, l in
                        Drawing(layer: l).fill(color(l.ink, t))
                    }
                }
                .frame(width: size * 0.74, height: size * 0.74)
            } else if let emoji {
                Text(emoji).font(.system(size: size * 0.5))
            } else if let letter {
                Text(letter).font(.system(size: size * (letter.count > 1 ? 0.36 : 0.46), weight: .bold)).foregroundStyle(color(.ink, t))
            }
        }
        .frame(width: size, height: size)
    }

    private func color(_ ink: WidgetArt.Ink, _ t: WidgetArt.Tone.Steps?) -> Color {
        if inks.mono {
            switch ink {
            case .main: return .white.opacity(0.55)
            case .ink: return .white
            case .light: return .clear
            case .cover: return .white.opacity(0.35)
            }
        }
        guard let t else { return inks.accent }
        switch ink {
        case .main: return Color(widgetHex: t.main)
        case .ink, .cover: return Color(widgetHex: t.ink)
        case .light: return Color(widgetHex: t.light)
        }
    }
}

/// Done, part of an amount, or open.
struct WidgetHabitMark: View {
    @Environment(\.widgetInks) private var inks
    let done: Bool
    let share: Double?
    var size: CGFloat = 16

    var body: some View {
        if done { WidgetCheck(size: size) }
        else if let share, share > 0 { WidgetArc(share: share, size: size, line: 3) }
        else { WidgetRing(color: inks.accent, size: size) }
    }
}

/// A habit that checks in when clicked. One with an amount opens in the app instead: a widget can't ask how much.
struct WidgetHabitButton<Label: View>: View {
    let cell: WidgetHabitCell
    let day: WidgetDay
    @ViewBuilder let label: (Bool) -> Label

    private struct Style: ToggleStyle {
        let label: (Bool) -> Label
        func makeBody(configuration c: Configuration) -> some View { label(c.isOn).contentShape(Rectangle()) }
    }

    var body: some View {
        if cell.share != nil {
            Link(destination: WidgetLink.habit(cell.id).url) { label(cell.done).contentShape(Rectangle()) }
                .accessibilityLabel(cell.habit.name)
        } else {
            Toggle(isOn: cell.done, intent: WidgetTickIntent(habit: cell, day: day.stamp)) { Text(cell.habit.name) }
                .toggleStyle(Style(label: label))
                .accessibilityLabel(cell.habit.name)
        }
    }
}

/// A tile with its mark on the corner.
private struct BadgedTile: View {
    @Environment(\.widgetInks) private var inks
    let cell: WidgetHabitCell
    let done: Bool
    let size: CGFloat

    var body: some View {
        WidgetTile(icon: cell.habit.icon, emoji: cell.habit.emoji, tone: cell.habit.tone, size: size)
            .overlay(alignment: .bottomTrailing) {
                // The card cuts the mark out of the tile; in one colour it stands clear of it instead.
                WidgetHabitMark(done: done, share: cell.share).frame(width: 20, height: 20)
                    .background { if !inks.mono { Circle().fill(inks.card) } }
                    .offset(x: inks.mono ? 12 : 9, y: inks.mono ? 6 : 5)
            }
    }
}

/// How many habits fit, the ones still to do first when not all do, in the owner's order.
func pickHabits(_ cells: [WidgetHabitCell], _ room: Int) -> [WidgetHabitCell] {
    guard cells.count > room else { return cells }
    let keep = Set((cells.filter { !$0.done } + cells.filter(\.done)).prefix(room).map(\.id))
    return cells.filter { keep.contains($0.id) }
}

/// The row of habits below Today's list.
struct HabitStrip: View {
    @Environment(\.widgetInks) private var inks
    let day: WidgetDay
    private static let room = 6

    var body: some View {
        let cells = pickHabits(day.habits, Self.room)
        VStack(alignment: .leading, spacing: 2) {
            Link(destination: WidgetLink.area("habits").url) {
                Text("Habits · " + (day.habitsLeft == 0 ? "all done" : "\(day.habitsLeft) left")).ink(WidgetSize.caption, .semibold, inks.secondary)
                    .padding(.leading, 5).frame(height: 22).contentShape(Rectangle())
            }
            HStack(spacing: 0) {
                ForEach(Array(cells.enumerated()), id: \.element.id) { i, c in
                    if i > 0 { Spacer(minLength: 0) }
                    WidgetHabitButton(cell: c, day: day) { done in BadgedTile(cell: c, done: done, size: 34).frame(width: 46, height: 42) }
                }
                // Few habits keep their distance from the left instead of spreading out.
                if cells.count < Self.room { ForEach(cells.count..<Self.room, id: \.self) { _ in Spacer(minLength: 0); Color.clear.frame(width: 46, height: 42) } }
            }
        }
    }
}

/// Habits with their names, below the day's bar.
struct NamedHabits: View {
    @Environment(\.widgetInks) private var inks
    let day: WidgetDay

    var body: some View {
        HStack(spacing: 0) {
            let cells = pickHabits(day.habits, 6)
            ForEach(Array(cells.enumerated()), id: \.element.id) { i, c in
                if i > 0 { Spacer(minLength: 0) }
                WidgetHabitButton(cell: c, day: day) { done in
                    VStack(spacing: 5) {
                        HStack(spacing: 9) {
                            WidgetTile(icon: c.habit.icon, emoji: c.habit.emoji, tone: c.habit.tone, size: 36)
                            WidgetHabitMark(done: done, share: c.share, size: 22)
                        }
                        Text(c.habit.name).ink(WidgetSize.side, .medium, inks.text).frame(height: 14)
                    }
                    .frame(width: 108, height: 58)
                }
            }
        }
        .frame(maxWidth: .infinity)
    }
}

/// Today's habits: medium, large.
struct HabitsWidgetView: View {
    let snapshot: WidgetSnapshot
    let day: WidgetDay
    let family: WidgetFamily
    var pretend: WidgetRenderingMode?

    var body: some View {
        WidgetShell(snapshot: snapshot, pretend: pretend) { inks in
            let all = day.habits
            let large = family == .systemLarge
            VStack(alignment: .leading, spacing: 0) {
                WidgetHeader(title: "Habits", sub: all.isEmpty ? "" : "\(all.count - day.habitsLeft) of \(all.count)", subColor: inks.done, subWeight: .semibold, size: large ? 20 : 17) {
                    WidgetAddButton(link: .newHabit, label: "New habit")
                }
                if all.isEmpty {
                    Spacer(minLength: 0)
                    Text("No habits today").ink(WidgetSize.title, .regular, inks.secondary).frame(maxWidth: .infinity)
                    Spacer(minLength: 0)
                } else if large {
                    Spacer(minLength: 0)
                    ForEach(pickHabits(all, 6)) { row($0, inks) }
                    if all.count < 6 { Spacer(minLength: 0) }
                } else {
                    Spacer(minLength: 0)
                    LazyVGrid(columns: Array(repeating: GridItem(.fixed(106), spacing: 0), count: 3), alignment: .leading, spacing: 6) {
                        ForEach(pickHabits(all, 6)) { cell($0, inks) }
                    }
                }
            }
            .padding(large ? EdgeInsets(top: 14, leading: 14, bottom: 14, trailing: 14) : EdgeInsets(top: 12, leading: 14, bottom: 14, trailing: 12))
        }
        .widgetURL(WidgetLink.area("habits").url)
    }

    private func row(_ c: WidgetHabitCell, _ inks: WidgetInks) -> some View {
        HStack(spacing: 0) {
            Link(destination: WidgetLink.habit(c.id).url) {
                HStack(spacing: 10) {
                    WidgetTile(icon: c.habit.icon, emoji: c.habit.emoji, tone: c.habit.tone, size: 34)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(c.habit.name).ink(WidgetSize.title, .medium, inks.text)
                        if !c.line.isEmpty { Text(c.line).ink(WidgetSize.side, .regular, inks.secondary) }
                    }
                    Spacer(minLength: 8)
                }
                .contentShape(Rectangle())
            }
            WidgetHabitButton(cell: c, day: day) { done in WidgetHabitMark(done: done, share: c.share, size: 22).frame(width: 28, height: 40) }
        }
        .padding(.leading, 5)
        .frame(height: 45)
    }

    private func cell(_ c: WidgetHabitCell, _ inks: WidgetInks) -> some View {
        WidgetHabitButton(cell: c, day: day) { done in
            HStack(spacing: 11) {
                BadgedTile(cell: c, done: done, size: 36).padding(.leading, 2)
                Text(c.habit.name).ink(WidgetSize.side, .medium, inks.text, lines: 2).minimumScaleFactor(0.85)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(width: 106, height: 48)
        }
    }
}

/// How much of today's habits is done, and what is left.
struct HabitRingWidgetView: View {
    let snapshot: WidgetSnapshot
    let day: WidgetDay
    var pretend: WidgetRenderingMode?

    var body: some View {
        WidgetShell(snapshot: snapshot, pretend: pretend) { inks in
            let all = day.habits.count, done = all - day.habitsLeft
            VStack(spacing: 0) {
                WidgetArc(share: all == 0 ? 0 : Double(done) / Double(all), size: 92, line: 10)
                    .overlay { Text("\(done)/\(all)").ink(24, .bold, inks.text).monospacedDigit().minimumScaleFactor(0.7).frame(width: 66) }
                Spacer(minLength: 0)
                let left = day.habits.filter { !$0.done }
                HStack(spacing: 6) {
                    ForEach(left.prefix(4)) { WidgetTile(icon: $0.habit.icon, emoji: $0.habit.emoji, tone: $0.habit.tone, size: 30) }
                    if left.isEmpty { Text(all == 0 ? "No habits today" : "All done").ink(WidgetSize.title, .semibold, inks.text).frame(height: 30) }
                }
            }
            .frame(maxWidth: .infinity)
            .padding(EdgeInsets(top: 14, leading: 13, bottom: 13, trailing: 13))
        }
        .widgetURL(WidgetLink.area("habits").url)
    }
}

/// A habit to stay away from: clean days, and a way to sit out an urge.
struct QuitWidgetView: View {
    let snapshot: WidgetSnapshot
    let day: WidgetDay
    /// The one chosen in the Edit panel; nil = the first.
    let chosen: String?
    var pretend: WidgetRenderingMode?

    private var quit: WidgetSnapshot.Quit? { snapshot.quits.first { $0.id == chosen } ?? snapshot.quits.first }

    var body: some View {
        WidgetShell(snapshot: snapshot, pretend: pretend) { inks in
            if let q = quit {
                // A clean day more for each day the app has been closed.
                let days = q.count + max(0, DayStamp.distance(snapshot.day, day.stamp, day.calendar))
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 9) {
                        WidgetTile(icon: q.icon, emoji: q.emoji, tone: q.tone, size: 34)
                        Text(q.name).ink(12, .medium, inks.text, lines: 2)
                    }
                    .frame(height: 34)
                    Spacer(minLength: 0)
                    HStack(alignment: .firstTextBaseline, spacing: 5) {
                        Text("\(days)").ink(36, .bold, inks.text).tracking(-0.7)
                        Text(days == 1 ? "day" : "days").ink(13, .regular, inks.secondary)
                    }
                    .padding(.leading, 2)
                    Spacer(minLength: 0)
                    Link(destination: WidgetLink.wait(q.id).url) {
                        HStack(spacing: 6) {
                            WidgetIconGlyph(kind: .timer, size: 15, color: inks.softInk)
                            Text("Wait \(q.wait) min").ink(12, .semibold, inks.softInk)
                        }
                        .frame(maxWidth: .infinity).frame(height: 30)
                        .background(inks.soft, in: Capsule())
                    }
                }
                .padding(14)
            } else {
                Text("No habits to quit").ink(WidgetSize.title, .regular, inks.secondary).frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .widgetURL((quit.map { .habit($0.id) } ?? WidgetLink.area("habits")).url)
    }
}

/// Days to the next events.
struct CountdownWidgetView: View {
    let snapshot: WidgetSnapshot
    let day: WidgetDay
    let family: WidgetFamily
    /// The one chosen in the Edit panel; nil = the next.
    let chosen: String?
    var words = WidgetWords()
    var pretend: WidgetRenderingMode?

    private var ahead: [WidgetSnapshot.Countdown] { snapshot.countdowns.filter { $0.stamp >= day.stamp } }

    var body: some View {
        WidgetShell(snapshot: snapshot, pretend: pretend) { inks in
            if let first = ahead.first(where: { $0.id == chosen }) ?? ahead.first {
                HStack(spacing: 16) {
                    big(first, inks).frame(maxWidth: family == .systemMedium ? 140 : .infinity, alignment: .leading)
                    if family == .systemMedium {
                        Rectangle().fill(inks.line).frame(width: 1)
                        VStack(spacing: 6) {
                            let rest = ahead.filter { $0.id != first.id }.prefix(2)
                            ForEach(rest) { row($0, inks) }
                            if rest.isEmpty { Text("Nothing after it").ink(WidgetSize.title, .regular, inks.secondary) }
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
                .padding(16)
            } else {
                Text("No countdowns").ink(WidgetSize.title, .regular, inks.secondary).frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .widgetURL(WidgetLink.area("countdown").url)
    }

    private func left(_ c: WidgetSnapshot.Countdown) -> Int { DayStamp.distance(day.stamp, c.stamp, day.calendar) }

    private func big(_ c: WidgetSnapshot.Countdown, _ inks: WidgetInks) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(c.name).ink(WidgetSize.title, .semibold, inks.text, lines: 2)
            Spacer(minLength: 0)
            HStack(alignment: .firstTextBaseline, spacing: 5) {
                if left(c) == 0 {
                    Text("Today").ink(32, .bold, inks.accent).tracking(-0.6)
                } else {
                    Text("\(left(c))").ink(44, .bold, inks.accent).tracking(-0.9)
                    Text(left(c) == 1 ? "day" : "days").ink(13, .regular, inks.secondary)
                }
            }
            Text(words.long(c.stamp)).ink(12, .regular, inks.secondary).padding(.top, 2)
        }
    }

    private func row(_ c: WidgetSnapshot.Countdown, _ inks: WidgetInks) -> some View {
        HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 0) {
                Text(c.name).ink(WidgetSize.title, .regular, inks.text)
                Text(words.long(c.stamp)).ink(WidgetSize.side, .regular, inks.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Text(left(c) == 0 ? "Today" : "\(left(c))").ink(left(c) == 0 ? 13 : 20, .bold, inks.text).monospacedDigit().fixedSize()
        }
        .frame(height: 44)
    }
}
