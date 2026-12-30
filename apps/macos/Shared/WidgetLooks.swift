import AppIntents
import SwiftUI
import WidgetKit

/*
 * How the widgets look: colours and the parts they share. The canvas is https://claude.ai/artifact/PYMasEnQxBYt2E65WAsc8W, row
 * "macOS". A widget has a fixed size in points and no Dynamic Type, so sizes are numbers here, in `WidgetSize`.
 */

enum WidgetSize {
    static let radius: CGFloat = 28
    static let add: CGFloat = 28
    static let addRadius: CGFloat = 8
    static let ring: CGFloat = 18
    static let ringLine: CGFloat = 2
    /// The column of circles, so a finger's width can be hit.
    static let lead: CGFloat = 28
    static let title: CGFloat = 13
    static let side: CGFloat = 11
    static let caption: CGFloat = 12
    static let hour: CGFloat = 44
    static let hourInk: CGFloat = 40
    static let hourLeft: CGFloat = 48
    static let blockRadius: CGFloat = 6
    static let blockLeast: CGFloat = 26
    static let now: CGFloat = 8
}

extension Color {
    init(widgetHex hex: String) {
        let v = UInt32(hex.drop { $0 == "#" }, radix: 16) ?? 0x808080
        self.init(red: Double((v >> 16) & 0xFF) / 255, green: Double((v >> 8) & 0xFF) / 255, blue: Double(v & 0xFF) / 255)
    }

    /// The colour's hue at another strength, like the app's `Tone`: greys stay grey.
    static func widgetTone(_ hex: String?, saturation k: Double, most: Double, brightness: Double) -> Color {
        let v = UInt32((hex ?? "#6B7280").drop { $0 == "#" }, radix: 16) ?? 0x6B7280
        let r = Double((v >> 16) & 0xFF) / 255, g = Double((v >> 8) & 0xFF) / 255, b = Double(v & 0xFF) / 255
        let high = max(r, g, b), low = min(r, g, b), d = high - low
        guard high > 0, d > 0 else { return Color(hue: 0, saturation: 0, brightness: brightness) }
        let h = high == r ? (g - b) / d : high == g ? (b - r) / d + 2 : (r - g) / d + 4
        return Color(hue: (h / 6).truncatingRemainder(dividingBy: 1) + (h < 0 ? 1 : 0), saturation: min(d / high * k, most), brightness: brightness)
    }
}

/// The colours of a widget: the look chosen in ZenTask, light or dark; or see-through white when the system draws it in one colour
/// (dimmed behind another app, Clear, Tinted). There fills are faint, rings and bars solid, and words say what colour said.
struct WidgetInks {
    let mono: Bool
    let dark: Bool
    let card, window, text, secondary, track, line, accent, onAccent, add, soft, softInk: Color
    let high, medium, low, none, done, overdue, now, good, goodInk, neutral: Color

    init(_ snapshot: WidgetSnapshot, scheme: ColorScheme, mode: WidgetRenderingMode) {
        mono = mode != .fullColor
        dark = scheme == .dark
        if mono {
            func white(_ a: Double) -> Color { .white.opacity(a) }
            (card, window, text, secondary, track, line) = (.clear, white(0.07), .white, white(0.76), white(0.2), white(0.2))
            (accent, onAccent, add, soft, softInk) = (.white, .white, white(0.24), white(0.2), .white)
            (high, medium, low, none, done, overdue) = (.white, .white, .white, .white, .white, .white)
            (now, good, goodInk, neutral) = (.white, white(0.24), .white, white(0.16))
        } else {
            let c = scheme == .dark ? snapshot.dark : snapshot.light
            func hex(_ s: String) -> Color { Color(widgetHex: s) }
            (card, window, text, secondary, track, line) = (hex(c.card), hex(c.window), hex(c.text), hex(c.secondary), hex(c.track), hex(c.line))
            (accent, onAccent, add, soft, softInk) = (hex(c.accent), hex(c.onAccent), hex(c.accent), hex(c.soft), hex(c.softInk))
            (high, medium, low, none, done, overdue) = (hex(c.high), hex(c.medium), hex(c.low), hex(c.none), hex(c.done), hex(c.overdue))
            now = hex(c.high)
            good = scheme == .dark ? hex("#2F5743") : hex("#BFE3CF")
            goodInk = scheme == .dark ? hex("#D8F2E4") : hex("#14452F")
            neutral = hex(c.track)
        }
    }

    func priority(_ p: Int) -> Color { switch p { case 5: high; case 3: medium; case 1: low; default: none } }

    /// A block of the hours: fill, bar, ink.
    func block(_ hex: String?) -> (fill: Color, bar: Color, ink: Color) {
        if mono { return (.white.opacity(0.18), .white.opacity(0.75), .white) }
        return dark
            ? (.widgetTone(hex, saturation: 0.6, most: 0.45, brightness: 0.32), .widgetTone(hex, saturation: 0.75, most: 0.5, brightness: 0.75), .widgetTone(hex, saturation: 0.25, most: 0.25, brightness: 0.95))
            : (.widgetTone(hex, saturation: 0.15, most: 0.14, brightness: 0.97), .widgetTone(hex, saturation: 0.75, most: 0.5, brightness: 0.85), .widgetTone(hex, saturation: 1, most: 0.7, brightness: 0.43))
    }

    /// The Now card: fill, ink.
    func big(_ hex: String?) -> (fill: Color, ink: Color) {
        if mono { return (.white.opacity(0.24), .white) }
        return dark
            ? (.widgetTone(hex, saturation: 0.5, most: 0.42, brightness: 0.34), .widgetTone(hex, saturation: 0.35, most: 0.3, brightness: 0.96))
            : (.widgetTone(hex, saturation: 0.5, most: 0.45, brightness: 0.91), .widgetTone(hex, saturation: 1, most: 0.75, brightness: 0.32))
    }
}

private struct InksKey: EnvironmentKey {
    static let defaultValue = WidgetInks(WidgetSnapshot(day: 0), scheme: .light, mode: .fullColor)
}

extension EnvironmentValues {
    var widgetInks: WidgetInks {
        get { self[InksKey.self] }
        set { self[InksKey.self] = newValue }
    }
}

/// Every widget's outside: its colours, its size, its background.
struct WidgetShell<Content: View>: View {
    @Environment(\.colorScheme) private var scheme
    @Environment(\.widgetRenderingMode) private var mode
    let snapshot: WidgetSnapshot
    /// Nothing = the card colour.
    var background: ((WidgetInks) -> Color)?
    /// The pictures of the design check, where there is no widget host to say it.
    var pretend: WidgetRenderingMode?
    @ViewBuilder let content: (WidgetInks) -> Content

    var body: some View {
        let inks = WidgetInks(snapshot, scheme: scheme, mode: pretend ?? mode)
        content(inks)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .foregroundStyle(inks.text)
            .environment(\.widgetInks, inks)
            .background(pretend == nil ? .clear : background?(inks) ?? inks.card)
            .containerBackground(for: .widget) { background?(inks) ?? inks.card }
    }
}

// MARK: - Words

/// Times and days in the Mac's own way of writing them.
struct WidgetWords {
    var calendar = Calendar.current
    var locale = Locale.current

    private func date(_ ms: Int64) -> Date { Date(timeIntervalSince1970: Double(ms) / 1000) }
    private var clock: Date.FormatStyle { Date.FormatStyle(date: .omitted, time: .shortened, locale: locale, calendar: calendar, timeZone: calendar.timeZone) }

    func at(_ ms: Int64) -> String { date(ms).formatted(clock) }

    func span(_ l: WidgetSnapshot.Line) -> String {
        guard let start = l.start else { return "" }
        guard let end = l.end, end > start else { return at(start) }
        return "\(at(start)) – \(at(end))"
    }

    /// A full hour, 24 being the end of the day.
    func hour(_ h: Int) -> String {
        let day = calendar.startOfDay(for: Date(timeIntervalSince1970: 1_700_000_000))
        return (calendar.date(byAdding: .hour, value: h % 24, to: day) ?? day).formatted(clock)
    }

    private func day(_ stamp: Int, _ style: Date.FormatStyle) -> String {
        var s = style
        (s.locale, s.calendar, s.timeZone) = (locale, calendar, calendar.timeZone)
        return DayStamp.date(stamp, calendar).formatted(s)
    }

    /// "Wed 30 Dec"
    func long(_ stamp: Int) -> String { "\(day(stamp, .dateTime.weekday(.abbreviated))) \(short(stamp))" }
    /// "28 Dec"
    func short(_ stamp: Int) -> String { day(stamp, .dateTime.day().month(.abbreviated)) }
    /// "Thu 31"
    func weekday(_ stamp: Int) -> String { "\(day(stamp, .dateTime.weekday(.abbreviated))) \(stamp % 100)" }

    /// What stands at the end of a task's row.
    func side(_ l: WidgetSnapshot.Line, on stamp: Int) -> String {
        if let d = l.day { return DayStamp.distance(d, stamp, calendar) == 1 ? "Yesterday" : short(d) }
        return l.start.map(at) ?? ""
    }
}

extension View {
    /// Text of a size and weight, on one line.
    func ink(_ size: CGFloat, _ weight: Font.Weight = .regular, _ color: Color? = nil, lines: Int = 1) -> some View {
        font(.system(size: size, weight: weight)).lineLimit(lines).multilineTextAlignment(.leading).foregroundStyle(color.map(AnyShapeStyle.init) ?? AnyShapeStyle(.foreground))
    }
}

// MARK: - Marks

/// An open circle.
struct WidgetRing: View {
    let color: Color
    var size = WidgetSize.ring
    var line = WidgetSize.ringLine
    var body: some View { Circle().strokeBorder(color, lineWidth: line).frame(width: size, height: size) }
}

/// A ticked circle; in one colour the check is cut out of it.
struct WidgetCheck: View {
    @Environment(\.widgetInks) private var inks
    var size = WidgetSize.ring

    private struct Mark: Shape {
        var cut: Bool
        func path(in r: CGRect) -> Path {
            let k = r.width / 20
            var p = Path()
            p.move(to: CGPoint(x: 6 * k, y: 10.4 * k))
            p.addLine(to: CGPoint(x: 8.8 * k, y: 13.2 * k))
            p.addLine(to: CGPoint(x: 14 * k, y: 7.4 * k))
            let mark = p.strokedPath(StrokeStyle(lineWidth: 2.2 * k, lineCap: .round, lineJoin: .round))
            return cut ? Path(ellipseIn: r).subtracting(mark) : mark
        }
    }

    var body: some View {
        ZStack {
            if inks.mono {
                Mark(cut: true).fill(inks.done)
            } else {
                Circle().fill(inks.done)
                Mark(cut: false).fill(inks.dark ? Color(widgetHex: "#17181D") : .white)
            }
        }
        .frame(width: size, height: size)
    }
}

/// Part of an amount.
struct WidgetArc: View {
    @Environment(\.widgetInks) private var inks
    let share: Double
    var size = WidgetSize.ring
    var line: CGFloat = 3

    var body: some View {
        ZStack {
            Circle().stroke(inks.track, lineWidth: line)
            if share > 0 {
                Circle().trim(from: 0, to: min(1, share)).stroke(inks.done, style: StrokeStyle(lineWidth: line, lineCap: .round)).rotationEffect(.degrees(-90))
            }
        }
        .padding(line / 2)
        .frame(width: size, height: size)
    }
}

/// A line drawing on a square grid.
struct WidgetGlyph: Shape {
    enum Kind { case calendar, moveToDay, timer, plus }
    let kind: Kind

    func path(in r: CGRect) -> Path {
        let grid: CGFloat = kind == .moveToDay ? 20 : 16
        var p = Path(), solid = Path()
        func line(_ points: [(CGFloat, CGFloat)]) { p.addLines(points.map { CGPoint(x: $0.0, y: $0.1) }) }
        var width: CGFloat = 1.5
        switch kind {
        case .plus:
            line([(8, 2.5), (8, 13.5)]); line([(2.5, 8), (13.5, 8)])
            width = 2
        case .calendar:
            p.addRoundedRect(in: CGRect(x: 2, y: 3, width: 12, height: 11), cornerSize: CGSize(width: 2.5, height: 2.5))
            line([(2.5, 6.5), (13.5, 6.5)]); line([(5.2, 1.6), (5.2, 4)]); line([(10.8, 1.6), (10.8, 4)])
            solid.addRoundedRect(in: CGRect(x: 8.4, y: 8.6, width: 3.2, height: 3.2), cornerSize: CGSize(width: 0.8, height: 0.8))
        case .timer:
            p.addEllipse(in: CGRect(x: 2.6, y: 3.6, width: 10.8, height: 10.8))
            line([(8, 9), (8, 6)]); line([(6.4, 1.6), (9.6, 1.6)]); line([(12.4, 3.8), (13.4, 4.8)])
            width = 1.6
        case .moveToDay:
            p.move(to: CGPoint(x: 9, y: 16.5))
            p.addLine(to: CGPoint(x: 5, y: 16.5))
            p.addArc(tangent1End: CGPoint(x: 2.5, y: 16.5), tangent2End: CGPoint(x: 2.5, y: 14), radius: 2.5)
            p.addLine(to: CGPoint(x: 2.5, y: 6))
            p.addArc(tangent1End: CGPoint(x: 2.5, y: 3.5), tangent2End: CGPoint(x: 5, y: 3.5), radius: 2.5)
            p.addLine(to: CGPoint(x: 14, y: 3.5))
            p.addArc(tangent1End: CGPoint(x: 16.5, y: 3.5), tangent2End: CGPoint(x: 16.5, y: 6), radius: 2.5)
            p.addLine(to: CGPoint(x: 16.5, y: 8))
            line([(2.8, 7.5), (16.2, 7.5)]); line([(6.4, 1.8), (6.4, 4.6)]); line([(12.6, 1.8), (12.6, 4.6)])
            p.addEllipse(in: CGRect(x: 10.5, y: 10.5, width: 8, height: 8))
            line([(14.5, 12.4), (14.5, 14.7), (16.2, 14.7)])
            width = 1.6
        }
        var out = p.strokedPath(StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round))
        out.addPath(solid)
        return out.applying(CGAffineTransform(translationX: r.minX, y: r.minY).scaledBy(x: r.width / grid, y: r.height / grid))
    }
}

struct WidgetIconGlyph: View {
    let kind: WidgetGlyph.Kind
    let size: CGFloat
    let color: Color
    var body: some View { WidgetGlyph(kind: kind).fill(color).frame(width: size, height: size) }
}

// MARK: - Presses

/// A circle that ticks: it changes at once, then the widget is drawn again.
struct WidgetTick: View {
    @Environment(\.widgetInks) private var inks
    let line: WidgetSnapshot.Line
    /// nil = its priority's.
    var color: Color?
    var size = WidgetSize.ring
    var width = WidgetSize.lead
    var height: CGFloat = 28

    private struct Style: ToggleStyle {
        let color: Color
        let size: CGFloat
        func makeBody(configuration c: Configuration) -> some View {
            if c.isOn { WidgetCheck(size: size) } else { WidgetRing(color: color, size: size) }
        }
    }

    var body: some View {
        Toggle(isOn: line.ticked, intent: WidgetTickIntent(task: line)) { Text(line.title) }
            .toggleStyle(Style(color: color ?? inks.priority(line.priority), size: size))
            .frame(width: width, height: height)
            .contentShape(Rectangle())
            .accessibilityLabel(line.title)
            // The check drawn at the press belongs to this task, not to the place: without it the task that moves up shows ticked.
            .id(line.id)
    }
}

struct WidgetAddButton: View {
    @Environment(\.widgetInks) private var inks
    var link: WidgetLink = .add(day: nil, minute: nil)
    var size = WidgetSize.add
    var label = "Add a task"

    var body: some View {
        Link(destination: link.url) {
            RoundedRectangle(cornerRadius: WidgetSize.addRadius, style: .continuous).fill(inks.add)
                .overlay { WidgetIconGlyph(kind: .plus, size: 15, color: inks.onAccent) }
                .frame(width: size, height: size)
        }
        .accessibilityLabel(label)
    }
}

// MARK: - Rows

/// Title, date, add button.
struct WidgetHeader<Trailing: View>: View {
    @Environment(\.widgetInks) private var inks
    let title: String
    var sub = ""
    var subColor: Color?
    var subWeight = Font.Weight.regular
    var size: CGFloat = 20
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: 0) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(title).ink(size, .bold, inks.text).layoutPriority(1)
                if !sub.isEmpty { Text(sub).ink(12, subWeight, subColor ?? inks.secondary) }
            }
            Spacer(minLength: 4)
            trailing
        }
        .padding(.leading, 5)
        .frame(height: 28)
    }
}

/// A task or an event: circle or calendar mark, title, time.
struct WidgetLineRow: View {
    @Environment(\.widgetInks) private var inks
    let line: WidgetSnapshot.Line
    var side = ""
    var late = false
    var height: CGFloat = 28

    var body: some View {
        HStack(spacing: 0) {
            if line.isTask {
                WidgetTick(line: line, height: height)
            } else {
                WidgetIconGlyph(kind: .calendar, size: 16, color: inks.block(line.color).bar).frame(width: WidgetSize.lead, height: height)
            }
            Link(destination: line.link.url) {
                HStack(spacing: 0) {
                    Text(line.title).ink(WidgetSize.title, .regular, line.ticked ? inks.secondary : inks.text).strikethrough(line.ticked)
                        .padding(.leading, 3)
                    Spacer(minLength: 8)
                    if !side.isEmpty { Text(side).ink(WidgetSize.side, .regular, late ? inks.overdue : inks.secondary).monospacedDigit().fixedSize() }
                }
                .frame(height: height)
                .contentShape(Rectangle())
            }
        }
        .frame(height: height)
    }
}

extension WidgetSnapshot.Line {
    var link: WidgetLink { isTask ? .task(id) : .area("calendar") }
}

/// The rows `WidgetDay` makes, one below the other.
struct WidgetRows: View {
    @Environment(\.widgetInks) private var inks
    let rows: [WidgetRow]
    let day: WidgetDay
    var row: CGFloat = 28
    /// Above every caption but the first.
    var gap: CGFloat = 4
    var words = WidgetWords()

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(rows.enumerated()), id: \.offset) { i, r in
                switch r {
                case .caption(let c, let count):
                    caption(c, count).padding(.top, i == 0 ? 0 : gap)
                case .clear:
                    HStack(spacing: 9) {
                        WidgetCheck()
                        Text("Nothing left for today").ink(WidgetSize.title, .semibold, inks.text)
                    }
                    .padding(.leading, 5).frame(height: row).padding(.bottom, gap)
                case .line(let l, let look):
                    WidgetLineRow(line: l, side: words.side(l, on: day.stamp), late: look == .late, height: row)
                case .more(let n, let late):
                    Link(destination: WidgetLink.area("today").url) {
                        Text(late ? "\(n) more overdue" : "\(n) more").ink(WidgetSize.title, .regular, late ? inks.overdue : inks.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading).padding(.leading, WidgetSize.lead + 3).frame(height: row).contentShape(Rectangle())
                    }
                }
            }
        }
    }

    private func caption(_ c: WidgetRow.Caption, _ count: Int?) -> some View {
        let late = c == .overdue || c == .earlier
        let name = switch c {
        case .overdue: "Overdue"
        case .earlier: "Earlier"
        case .anyTime: "Any time"
        case .allDay: "All day"
        case .today: "Today"
        case .tomorrow: "Tomorrow"
        }
        return HStack(spacing: 0) {
            Text(count.map { "\(name) · \($0)" } ?? name).ink(WidgetSize.caption, .semibold, late ? inks.overdue : inks.secondary)
            Spacer(minLength: 4)
            if c == .overdue {
                Button(intent: WidgetMoveIntent(day.toMove, day: day.stamp)) {
                    WidgetIconGlyph(kind: .moveToDay, size: 17, color: inks.accent).frame(width: WidgetSize.lead, height: 22).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Move all to today")
            }
        }
        .padding(.leading, 5)
        .frame(height: 22)
    }
}

/// Before the app has written anything.
struct WidgetOpenApp: View {
    @Environment(\.widgetInks) private var inks
    var body: some View {
        VStack(spacing: 6) {
            WidgetCheck(size: 28)
            Text("Open ZenTask").ink(WidgetSize.title, .semibold, inks.text)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
