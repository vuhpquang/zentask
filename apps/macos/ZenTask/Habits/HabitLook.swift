import SwiftUI
@preconcurrency import ZenTaskShared

/// What "done" means for a habit (the shared core's `Habit.KIND_*`).
enum HabitKind: String, CaseIterable, Identifiable {
    case build, quit, limit, chore, goal, track

    var id: String { rawValue }

    var title: String {
        switch self {
        case .build: "Build"
        case .quit: "Quit"
        case .limit: "Limit"
        case .chore: "Chore"
        case .goal: "Goal"
        case .track: "Track"
        }
    }

    /// The list's group captions.
    var group: String {
        switch self {
        case .chore: "Chores"
        case .goal: "Goals"
        default: title
        }
    }

    var glyph: LineIcon.Glyph {
        switch self {
        case .build: .symbol("checkmark.circle")
        case .quit: .symbol("shield")
        case .limit: .symbol("gauge.with.needle")
        case .chore: .broom
        case .goal: .symbol("target")
        case .track: .symbol("waveform.path.ecg")
        }
    }

    /// Good until something is logged: never due, never open work.
    var isAvoid: Bool { self == .quit || self == .limit }

    /// The order of the list's groups.
    static let groups: [HabitKind] = [.build, .chore, .quit, .limit, .goal, .track]
}

/// A small line icon: an SF Symbol, or one of the two drawn here because SF Symbols has none.
struct LineIcon: View {
    enum Glyph: Hashable { case symbol(String), broom, feather }

    let glyph: Glyph
    let size: CGFloat

    var body: some View {
        switch glyph {
        case .symbol(let name): Image(systemName: name).font(.system(size: size))
        case .broom: drawn(Self.broomPath)
        case .feather: drawn(Self.featherPath)
        }
    }

    private func drawn(_ path: Path) -> some View {
        Line(path: path)
            .stroke(style: StrokeStyle(lineWidth: size * Theme.Drawn.lineWidth, lineCap: .round, lineJoin: .round))
            .frame(width: size * Theme.Drawn.lineBox, height: size * Theme.Drawn.lineBox)
    }

    private struct Line: Shape {
        let path: Path
        func path(in rect: CGRect) -> Path { path.applying(CGAffineTransform(scaleX: rect.width / 24, y: rect.height / 24)) }
    }

    private static let broomPath = DrawnArt.path("M 19.5 4.5 L 13 11 M 9.5 9.5 L 14.5 14.5 M 8.5 10.5 C 6.5 13.5 5 14.5 3 15 L 9 21 C 9.5 19 10.5 17.5 13.5 15.5 Z")
    private static let featherPath = DrawnArt.path("M 20 4 C 12 4 7 9 7 17 M 7 17 L 13 17 C 18 17 20 11 20 4 M 4 20.5 L 7 17 M 10 13 L 16 13")
}

extension HabitRow {
    var kind: HabitKind { HabitKind(rawValue: habit.kind) ?? .build }
    var isNumber: Bool { habit.type == Habit.companion.TYPE_REAL }
    var script: HabitScript? { habit.script == nil ? nil : HabitScript.companion.parse(json: habit.script) }
    /// Checked in with a value typed in, not with one click.
    var asksAmount: Bool { kind == .goal || kind == .track }
    /// Part of today's amount.
    var share: Double { isNumber && habit.goal > 0 ? min(1, todayValue / habit.goal) : 0 }
    var isLate: Bool { missedBefore && !doneToday && !skippedToday }
    var isOver: Bool { kind == .limit && used > habit.goal }
}

/// A habit's drawn icon on its tile (the emoji of an older one when there is no drawing for it).
struct HabitIcon: View {
    let habit: Habit
    let size: CGFloat
    var round = false

    var body: some View {
        IconTile(iconId: HabitIcons.shared.idFor(h: habit), emoji: HabitLook.emoji(habit.icon), tone: HabitIcons.shared.toneFor(h: habit), size: size, round: round)
    }
}

enum HabitLook {
    /// The icon when it is an emoji (TickTick's own icon names are not shown as text).
    static func emoji(_ icon: String?) -> String? {
        guard let icon, !icon.isEmpty, icon.count <= 2, icon.unicodeScalars.contains(where: { $0.properties.isEmojiPresentation || $0.value > 0x2000 }) else { return nil }
        return icon
    }

    /// 3, 2.5, 0.25 — no trailing zeros.
    static func amount(_ v: Double) -> String {
        v.formatted(.number.precision(.fractionLength(0...2)))
    }
}

/// The lines under a habit's name.
enum HabitText {
    enum Mood { case plain, good, bad }

    struct Line { let text: String; let mood: Mood }

    static func count(_ n: Int32, _ unit: String) -> String { "\(n) " + unitWord(n, unit) }

    /// "days" → "day" for one.
    static func unitWord(_ n: Int32, _ unit: String) -> String { n == 1 && unit.hasSuffix("s") ? String(unit.dropLast()) : unit }

    /// What one click adds: "1 cup", "15 min". Counting "times" reads better as just "1".
    static func step(_ habit: Habit) -> String {
        let unit = habit.unit == "times" ? "" : habit.step == 1 ? unitWord(1, habit.unit) : habit.unit
        return "\(HabitLook.amount(habit.step)) \(unit)".trimmingCharacters(in: .whitespaces)
    }

    static func run(_ row: HabitRow) -> String {
        row.stats.unit == "times" ? "\(row.stats.currentStreak) times on time" : count(row.stats.currentStreak, row.stats.unit) + " in a row"
    }

    /// "5 of 8 cups".
    static func amount(_ row: HabitRow) -> String {
        "\(HabitLook.amount(row.todayValue)) of \(HabitLook.amount(row.habit.goal)) \(row.habit.unit)".trimmingCharacters(in: .whitespaces)
    }

    /// What the number of a quit or limit habit counts: "days clean", "of 30 min", "of 2 cans this week".
    static func avoidUnit(_ row: HabitRow) -> String {
        if row.kind == .quit { return row.stats.currentStreak == 1 ? "day clean" : "days clean" }
        let week = row.habit.limitPeriod == HabitKinds.shared.WEEK ? " this week" : ""
        return "of \(HabitLook.amount(row.habit.goal)) \(row.habit.unit)".trimmingCharacters(in: .whitespaces) + week
    }

    static func avoidNumber(_ row: HabitRow) -> String {
        row.kind == .quit ? "\(row.stats.currentStreak)" : HabitLook.amount(row.used)
    }

    /// The list's line: the run, today's amount, or what went wrong.
    static func line(_ row: HabitRow) -> Line {
        switch row.kind {
        case .quit:
            return row.slippedToday ? Line(text: "Slipped today", mood: .bad) : Line(text: avoidUnit(row), mood: .plain)
        case .limit:
            return Line(text: avoidUnit(row), mood: row.isOver ? .bad : .plain)
        case .goal:
            return Line(text: "\(HabitLook.amount(row.total)) of \(HabitLook.amount(row.habit.goal)) \(row.habit.unit)", mood: row.total >= row.habit.goal ? .good : .plain)
        case .track:
            return Line(text: row.total > 0 ? "\(HabitLook.amount(row.total)) \(row.habit.unit)" : row.schedule, mood: row.doneToday ? .good : .plain)
        case .build, .chore:
            if row.skippedToday { return Line(text: "Skipped today", mood: .plain) }
            if row.isNumber, !row.doneToday, row.todayValue > 0 { return Line(text: amount(row), mood: .plain) }
            if row.isLate { return Line(text: missed(row), mood: .bad) }
            let mood: Mood = row.doneToday ? .good : .plain
            if row.stats.currentStreak > 1 { return Line(text: run(row), mood: mood) }
            if row.isNumber, !row.doneToday { return Line(text: amount(row), mood: mood) }
            if row.stats.totalDays > 0 { return Line(text: count(row.stats.totalDays, "times") + " done", mood: mood) }
            return Line(text: row.schedule, mood: mood)
        }
    }

    private static func missed(_ row: HabitRow) -> String {
        row.lastDays(count: 2).first?.int32Value == DayState.shared.MISSED ? "Missed yesterday" : "Missed last time"
    }

    /// The Day view's line: when it was done, what it follows, or when it reminds.
    static func dayLine(_ row: HabitRow, names: [String: String]) -> Line {
        if row.doneToday {
            guard let at = row.doneAt?.int64Value else { return Line(text: "Done", mood: .good) }
            return Line(text: Date(timeIntervalSince1970: Double(at) / 1000).formatted(date: .omitted, time: .shortened), mood: .good)
        }
        if row.skippedToday { return Line(text: "Skipped today", mood: .plain) }
        if row.isNumber, row.todayValue > 0 { return Line(text: amount(row), mood: .plain) }
        let mood: Mood = row.isLate ? .bad : .plain
        if let after = after(row.habit, names) { return Line(text: "After " + after, mood: mood) }
        if row.isLate { return Line(text: missed(row), mood: .bad) }
        let rule = ReminderRule.companion.of(h: row.habit)
        if !rule.cards.isEmpty { return Line(text: RuleText.shared.short(rule: rule, names: names), mood: mood) }
        return line(row)
    }

    /// The name of what a habit follows.
    static func after(_ habit: Habit, _ names: [String: String]) -> String? {
        guard let after = habit.after else { return nil }
        return HabitStacks.shared.moment(after: after)?.name ?? names[after]
    }

    /// "Today", "Tomorrow", "Thu", "4 Jan"; late ones say how late.
    @MainActor static func due(_ due: ChoreDue, model: HabitsModel) -> String {
        switch due.daysLeft {
        case ..<(-1): "\(-due.daysLeft) days late"
        case -1: "1 day late"
        case 0: "Today"
        case 1: "Tomorrow"
        case 2...6: model.date(due.stamp).formatted(.dateTime.weekday(.abbreviated))
        default: model.date(due.stamp).formatted(.dateTime.day().month(.abbreviated))
        }
    }

    /// A schedule inside a sentence: "every day", but "Thu" stays a name.
    static func inline(_ schedule: String) -> String {
        schedule.hasPrefix("Every") || schedule.hasPrefix("Once") ? schedule.prefix(1).lowercased() + schedule.dropFirst() : schedule
    }

    /// One plain sentence for places that only show today's habits (Today, the calendar's side bar).
    static func plain(_ row: HabitRow) -> String { line(row).text }
}

extension HabitText.Mood {
    var color: Color {
        switch self {
        case .plain: Palette.secondaryText
        case .good: Palette.goodInk
        case .bad: Palette.slipInk
        }
    }
}

extension Text {
    /// A habit's line in its mood: secondary, good (green) or bad (orange and heavier).
    @MainActor
    func mood(_ mood: HabitText.Mood) -> some View {
        fontWeight(mood == .bad ? .semibold : nil).foregroundStyle(mood.color)
    }
}

// MARK: Controls

/// Today's check: a ring, a filled disc when done, green progress with a + for amounts, orange when the last one was missed,
/// a gift for the treat at the end of a stack.
struct HabitCheck: View {
    let row: HabitRow
    let size: CGFloat
    let action: () -> Void
    @State private var asking = false

    var body: some View {
        Button {
            if row.asksAmount { asking = true } else { action() }
        } label: { face }
            .buttonStyle(.plain)
            .help(help)
            .accessibilityLabel("\(row.habit.name): \(help)")
            .popover(isPresented: $asking, arrowEdge: .bottom) { AmountPopover(row: row, stamp: row.todayStamp) { asking = false } }
    }

    private var face: some View {
        ZStack {
            if row.doneToday && !row.asksAmount {
                Circle().fill(Palette.doneFill)
                Image(systemName: "checkmark").font(.system(size: size * Theme.Habits.checkGlyph, weight: .bold)).foregroundStyle(Palette.onAccent)
            } else if row.asksAmount || (row.isNumber && !row.isLate) || row.share > 0 {
                Circle().stroke(Palette.track, lineWidth: Theme.Habits.progressRing).padding(Theme.Habits.progressRing / 2)
                Circle().trim(from: 0, to: row.asksAmount ? 0 : row.share)
                    .stroke(Palette.doneFill, style: StrokeStyle(lineWidth: Theme.Habits.progressRing, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .padding(Theme.Habits.progressRing / 2)
                Image(systemName: "plus").font(.system(size: size * Theme.Habits.plusGlyph, weight: .semibold)).foregroundStyle(Palette.goodInk)
            } else if row.habit.treat {
                Circle().fill(DrawnArt.tone("gold").tile)
                Image(systemName: "gift").font(.system(size: size * Theme.Habits.checkGlyph)).foregroundStyle(DrawnArt.tone("gold").ink)
            } else if row.skippedToday {
                Circle().strokeBorder(Palette.border, lineWidth: Theme.Habits.ringStrong)
                Image(systemName: "forward.end").font(.system(size: size * Theme.Habits.plusGlyph)).foregroundStyle(Palette.secondaryText)
            } else {
                Circle().strokeBorder(row.isLate ? AnyShapeStyle(Palette.slip) : AnyShapeStyle(.tint),
                                      lineWidth: row.isLate ? Theme.Habits.ringMissed : Theme.Habits.ringStrong)
            }
        }
        .frame(width: size, height: size)
        .contentShape(Circle())
        .animation(Motion.pop, value: row.doneToday)
        .animation(Motion.pop, value: row.share)
    }

    private var help: String {
        if row.asksAmount { return "Add an amount" }
        if row.doneToday { return "Undo today's check-in" }
        return row.isNumber ? "Add \(HabitLook.amount(row.habit.step)) \(row.habit.unit)" : "Check in"
    }
}

/// Type an amount for a day: added to a build, limit or goal habit, set as the day's value for one that only records.
struct AmountPopover: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    let stamp: Int32
    let close: () -> Void
    @State private var text = ""
    @State private var invalid = false
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            HStack(spacing: Theme.Space.s) {
                TextField("Amount", text: $text)
                    .textFieldStyle(.roundedBorder)
                    .frame(width: Theme.Habits.amountField)
                    .focused($focused)
                    .onSubmit(save)
                    .onChange(of: text) { _, _ in invalid = false }
                if !row.habit.unit.isEmpty { Text(row.habit.unit).foregroundStyle(Palette.secondaryText) }
                Button(row.kind == .track ? "Save" : "Add", action: save).keyboardShortcut(.defaultAction)
            }
            if invalid { Text("Enter a number above 0").font(.caption).foregroundStyle(Palette.high) }
        }
        .padding(Theme.Space.m)
        .onAppear {
            // Tracking: the last value is usually close; adding: the habit's own step.
            text = HabitLook.amount(row.kind == .track ? (row.total > 0 ? row.total : 0) : row.habit.step)
            if text == "0" { text = "" }
            focused = true
        }
    }

    private func save() {
        guard let value = Self.number(text), value > 0 else { invalid = true; return }
        habits.add(row, amount: value, stamp: stamp)
        close()
    }

    /// Reads "2.5" and "2,5".
    static func number(_ text: String) -> Double? { Double(text.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")) }
}

/// One day as a dot: round for habits to do, a rounded square for quit and limit.
struct DayMark: View {
    let state: Int32
    let square: Bool
    var today = false
    var size = Theme.Habits.dot

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: square ? Theme.Habits.dotRadius : size / 2, style: square ? .continuous : .circular)
        let ring = square ? Theme.Habits.ringStrong : Theme.Habits.ring
        ZStack {
            switch state {
            case DayState.shared.DONE: shape.fill(Palette.doneFill)
            case DayState.shared.CLEAN: shape.fill(Palette.goodSoft)
            case DayState.shared.SLIPPED: shape.fill(Palette.slip)
            case DayState.shared.PARTIAL:
                shape.fill(Palette.goodSoft)
                shape.strokeBorder(Palette.doneFill, lineWidth: ring)
            case DayState.shared.MISSED: shape.strokeBorder(Palette.missedRing, lineWidth: ring)
            case DayState.shared.EXCUSED:
                shape.strokeBorder(Palette.border, lineWidth: ring)
                Capsule().fill(Palette.secondaryText).frame(width: size * Theme.Habits.dashShare, height: Theme.Habits.ringStrong)
            case DayState.shared.OFF, DayState.shared.OPEN: shape.strokeBorder(Palette.border, lineWidth: ring)
            default: Color.clear
            }
            if today && state != DayState.shared.DONE { shape.strokeBorder(.tint, lineWidth: Theme.Habits.ringStrong) }
        }
        .frame(width: size, height: size)
        .contentShape(shape)
    }
}

/// The round icon in its level ring, with the level on a small gold tag.
struct LevelRing: View {
    let row: HabitRow
    let size: CGFloat
    @Environment(\.themeColors) private var themeColors

    var body: some View {
        let gold = DrawnArt.tone("gold")
        ZStack {
            Circle().stroke(Palette.track, lineWidth: Theme.Habits.levelWidth).padding(Theme.Habits.levelWidth / 2)
            Circle().trim(from: 0, to: row.level.progress)
                .stroke(gold.main, style: StrokeStyle(lineWidth: Theme.Habits.levelWidth, lineCap: .round))
                .rotationEffect(.degrees(-90))
                .padding(Theme.Habits.levelWidth / 2)
            HabitIcon(habit: row.habit, size: size - Theme.Habits.levelInset * 2, round: true)
        }
        .frame(width: size, height: size)
        .overlay(alignment: .bottomTrailing) {
            Text("\(row.level.level)")
                .font(.caption.weight(.bold).monospacedDigit())
                .foregroundStyle(gold.ink)
                .padding(.horizontal, Theme.Space.xs)
                .frame(minWidth: Theme.Habits.levelTag, minHeight: Theme.Habits.levelTag)
                .background(gold.tile, in: Capsule(style: .circular))
                .overlay(Capsule(style: .circular).strokeBorder(gold.main, lineWidth: Theme.Habits.ring))
                .offset(x: Theme.Habits.levelTagX, y: Theme.Habits.levelTagY)
        }
        .help("Level \(row.level.level)")
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Level \(row.level.level)")
    }
}

/// "+20" on the day after a missed one.
struct ComebackPill: View {
    let row: HabitRow
    var body: some View {
        if row.isLate && !row.habit.treat { CoinPill(text: "+20", small: true).help("Double coins today") }
    }
}

/// Runs a habit's script; counts up while it runs, and stops it then.
struct RunButton: View {
    let row: HabitRow
    var prominent = false
    private var runner: ScriptRunner { .shared }

    var body: some View {
        let run = runner.running[row.habit.id]
        Button {
            if run == nil { runner.run(row.habit, asked: true) } else { runner.stop(row.habit.id) }
        } label: {
            HStack(spacing: Theme.Space.s - Theme.Space.xxs) {
                Image(systemName: run == nil ? "play.fill" : "stop.fill").font(.caption)
                if let run {
                    TimelineView(.periodic(from: run.started, by: 1)) { t in Text(Self.clock(t.date.timeIntervalSince(run.started))).monospacedDigit() }
                } else {
                    Text("Run")
                }
            }
        }
        .buttonStyle(HabitButtonStyle(role: prominent ? .primary : .soft))
        .help(run == nil ? "Run the script" : "Stop the script")
    }

    static func clock(_ seconds: TimeInterval) -> String {
        let s = max(0, Int(seconds.rounded(.down)))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }
}

/// The three button weights of the habit screens: accent, accent tint, quiet grey.
struct HabitButtonStyle: ButtonStyle {
    enum Role { case primary, soft, quiet }
    var role: Role = .quiet
    var height: CGFloat = Theme.Habits.buttonHeight
    @Environment(\.isEnabled) private var enabled

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Habits.buttonRadius, style: .continuous)
        configuration.label
            .font(.callout.weight(.semibold))
            .lineLimit(1)
            .fixedSize()
            .foregroundStyle(ink)
            .padding(.horizontal, Theme.Space.m)
            .frame(height: height)
            .background(fill, in: shape)
            .contentShape(shape)
            .opacity(!enabled ? Theme.Opacity.card : configuration.isPressed ? Theme.Opacity.archived : 1)
    }

    private var ink: AnyShapeStyle {
        switch role {
        case .primary: AnyShapeStyle(Palette.onAccent)
        case .soft: AnyShapeStyle(Palette.railSelectedInk)
        case .quiet: AnyShapeStyle(.primary)
        }
    }

    private var fill: AnyShapeStyle {
        switch role {
        case .primary: AnyShapeStyle(.tint)
        case .soft: AnyShapeStyle(Palette.railSelected)
        case .quiet: AnyShapeStyle(Palette.track)
        }
    }
}

/// A row of two or more choices with icons ("List | Day | Gallery"): macOS's own segmented control can't show both.
struct SegmentBar<Value: Hashable>: View {
    struct Item { let value: Value; let title: String; var symbol: String? = nil }
    let items: [Item]
    @Binding var selection: Value
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        HStack(spacing: 0) {
            ForEach(items, id: \.value) { item in
                let on = item.value == selection
                let shape = RoundedRectangle(cornerRadius: Theme.Habits.segmentRadius, style: .continuous)
                Button { withMotion { selection = item.value } } label: {
                    HStack(spacing: Theme.Habits.coinGap) {
                        if let symbol = item.symbol { Image(systemName: symbol).font(.system(size: Theme.Habits.segmentIcon)) }
                        Text(item.title)
                    }
                    .font(.callout.weight(on ? .semibold : .regular))
                    .foregroundStyle(on ? AnyShapeStyle(.primary) : AnyShapeStyle(Palette.secondaryText))
                    .padding(.horizontal, Theme.Space.m)
                    .frame(height: Theme.Habits.segmentHeight)
                    .background { if on { shape.fill(.background) } }
                    .contentShape(shape)
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .padding(Theme.Space.xxs)
        .background(Palette.track, in: RoundedRectangle(cornerRadius: Theme.Habits.segmentRadius + Theme.Space.xxs, style: .continuous))
        .fixedSize()
    }
}
