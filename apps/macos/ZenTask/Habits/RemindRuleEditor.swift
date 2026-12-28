import SwiftUI
@preconcurrency import ZenTaskShared

/// "Remind me": cards joined by "or", the lines of a card by "and", and the whole rule as one sentence below.
/// Used for habits and tasks.
struct RemindRuleEditor: View {
    enum Subject { case habit(id: String?), task(day: Bool, time: Bool) }

    struct Line: Identifiable, Equatable {
        let id = UUID()
        var k: String
        var v: [String]
    }

    struct Card: Identifiable, Equatable {
        let id = UUID()
        var lines: [Line]
    }

    @Environment(\.dismiss) private var dismiss
    let subtitle: String
    let subject: Subject
    let places: [Place]
    /// Other habits, for "… is done".
    let habits: [Habit]
    let save: (ReminderRule) -> Void
    @State private var cards: [Card]
    @State private var then: String

    init(rule: ReminderRule, subtitle: String, subject: Subject, core: ZenTaskCore, save: @escaping (ReminderRule) -> Void) {
        self.subtitle = subtitle
        self.subject = subject
        self.save = save
        places = core.placeActions.list()
        var own: String?
        if case .habit(let id) = subject { own = id }
        habits = core.habits.rows().map(\.habit).filter { $0.archivedAt == nil && $0.id != own && !(HabitKind(rawValue: $0.kind) ?? .build).isAvoid }
        _cards = State(initialValue: rule.cards.map { Card(lines: $0.map { Line(k: $0.k, v: $0.v) }) })
        _then = State(initialValue: rule.then)
    }

    private var names: [String: String] {
        Dictionary(places.map { ($0.id, $0.name) } + habits.map { ($0.id, $0.name) }, uniquingKeysWith: { a, _ in a })
    }

    private var rule: ReminderRule {
        ReminderRule(cards: cards.map { $0.lines.map { RuleLine(k: $0.k, v: $0.v) } }.filter { !$0.isEmpty }, then: then)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                Text("Remind me").font(.title2.weight(.bold))
                Text(subtitle).font(.callout).foregroundStyle(Palette.secondaryText).lineLimit(1)
            }
            ScrollView {
                VStack(spacing: Theme.Space.m) {
                    ForEach(Array(cards.enumerated()), id: \.element.id) { i, card in
                        if i > 0 { orLine }
                        cardView(card)
                    }
                    addCard
                    if !cards.isEmpty {
                        RuleCard {
                            HStack(spacing: Theme.Space.s) {
                                Image(systemName: then == ReminderRule.companion.LOUD ? "bell.and.waves.left.and.right" : "bell").foregroundStyle(Palette.secondaryText).frame(width: Theme.Habits.factIconBox)
                                Text("Then notify me")
                                TokenMenu(text: Self.thenText(then)) {
                                    ForEach([ReminderRule.companion.ONCE, ReminderRule.companion.NAG, ReminderRule.companion.LOUD], id: \.self) { t in
                                        Button(Self.thenText(t)) { then = t }
                                    }
                                }
                            }
                            .frame(minHeight: Theme.Habits.settingHeight)
                        }
                    }
                }
            }
            if !cards.isEmpty { RuleCard { RuleSentence(rule: rule, names: names).padding(.vertical, Theme.Space.s) } }
            HStack {
                Button("Cancel", role: .cancel) { dismiss() }.keyboardShortcut(.cancelAction)
                Spacer()
                Button("Save") { save(rule); Usage.opened("reminder_rule"); dismiss() }
                    .keyboardShortcut(.defaultAction)
                    .buttonStyle(.borderedProminent)
            }
            .controlSize(.large)
        }
        .padding(Theme.Space.xl)
        .frame(width: Theme.Habits.ruleWidth, height: Theme.Habits.ruleHeight)
    }

    static func thenText(_ then: String) -> String {
        switch then {
        case ReminderRule.companion.NAG: "every 30 min until it is done"
        case ReminderRule.companion.LOUD: "loudly, like an alarm"
        default: "once"
        }
    }

    private var orLine: some View {
        HStack(spacing: Theme.Space.s) {
            Rectangle().fill(Palette.border).frame(height: 1)
            Text("or").font(.callout.weight(.bold)).foregroundStyle(Palette.railSelectedInk)
            Rectangle().fill(Palette.border).frame(height: 1)
        }
    }

    // MARK: Cards

    private func cardView(_ card: Card) -> some View {
        RuleCard {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(card.lines.enumerated()), id: \.element.id) { i, line in
                    HStack(spacing: Theme.Space.s) {
                        Text(i == 0 ? "when" : "and").font(.callout).foregroundStyle(Palette.secondaryText).frame(width: Theme.Habits.ruleWord, alignment: .leading)
                        Image(systemName: Self.symbol(line.k)).foregroundStyle(Palette.secondaryText).frame(width: Theme.Habits.factIconBox)
                        RuleLineEditor(line: binding(card.id, line.id), places: places, habits: habits)
                        Spacer(minLength: 0)
                        if let device = Self.device(line.k) { Text(device).font(.caption).foregroundStyle(Palette.secondaryText) }
                        Button { remove(card.id, line.id) } label: {
                            Image(systemName: "xmark").font(.caption).foregroundStyle(Palette.secondaryText)
                                .frame(width: Theme.IconButton.size, height: Theme.IconButton.size).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .help("Remove")
                        .accessibilityLabel("Remove")
                    }
                    .frame(minHeight: Theme.Habits.settingHeight)
                }
                let more = kinds(beside: card.lines)
                if !more.isEmpty {
                    Menu { menu(more) { add($0, to: card.id) } } label: {
                        Label("And…", systemImage: "plus").font(.callout.weight(.semibold)).foregroundStyle(.tint)
                    }
                    .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
                    .fixedSize()
                    .frame(height: Theme.Habits.factHeight)
                    .padding(.leading, Theme.Habits.ruleWord + Theme.Space.s)
                }
            }
        }
    }

    private var addCard: some View {
        Menu { menu(kinds(beside: [])) { k in withAnimation(Motion.rows) { cards.append(Card(lines: starting(k))) } } } label: {
            Label(cards.isEmpty ? "When…" : "Or when…", systemImage: "plus")
                .font(.callout.weight(.semibold))
                .foregroundStyle(.tint)
                .frame(maxWidth: .infinity)
                .frame(height: Theme.Habits.settingHeight)
                .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(.tint.opacity(Theme.Opacity.field), style: StrokeStyle(lineWidth: Theme.Card.border, dash: Theme.Habits.dash)))
                .contentShape(Rectangle())
        }
        .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
    }

    private func binding(_ card: UUID, _ line: UUID) -> Binding<Line> {
        Binding {
            cards.first { $0.id == card }?.lines.first { $0.id == line } ?? Line(k: RuleKind.shared.UNDONE, v: [])
        } set: { new in
            guard let c = cards.firstIndex(where: { $0.id == card }), let l = cards[c].lines.firstIndex(where: { $0.id == line }) else { return }
            cards[c].lines[l].v = new.v
        }
    }

    private func remove(_ card: UUID, _ line: UUID) {
        withAnimation(Motion.rows) {
            guard let c = cards.firstIndex(where: { $0.id == card }) else { return }
            cards[c].lines.removeAll { $0.id == line }
            if cards[c].lines.isEmpty { cards.remove(at: c) }
        }
    }

    private func add(_ k: String, to card: UUID) {
        guard let c = cards.firstIndex(where: { $0.id == card }) else { return }
        withAnimation(Motion.rows) { cards[c].lines.append(first(k)) }
    }

    // MARK: What can be added

    /// Kinds that make sense next to [lines]: one event per card, nothing twice, and a task's own start only with "still not done".
    private func kinds(beside lines: [Line]) -> [String] {
        let k = RuleKind.shared
        let own: Set<String> = [k.BEFORE, k.LEAD]
        let used = Set(lines.map(\.k))
        var all = [k.TIME, k.EVERY, k.SPAN, k.DAYS, k.PLACE, k.AT, k.MAC, k.POWER, k.UNDONE, k.AFTER]
        if case .task(let day, let time) = subject, day { all.insert(time ? k.BEFORE : k.LEAD, at: 0) }
        // "Still not done" says nothing by itself.
        if lines.isEmpty { return all.filter { $0 != k.UNDONE && $0 != k.SPAN && $0 != k.DAYS } }
        let hasEvent = used.contains { k.EVENTS.contains($0) }
        return all.filter { x in
            if used.contains(x) { return false }
            if !used.isDisjoint(with: own) { return x == k.UNDONE }
            if own.contains(x) { return used == [k.UNDONE] }
            if hasEvent { return !k.EVENTS.contains(x) && x != k.EVERY && x != k.TIME && !(x == k.AT && used.contains(k.PLACE)) }
            if used.contains(k.TIME) { return x != k.EVERY && x != k.SPAN && !k.EVENTS.contains(x) }
            if used.contains(k.EVERY) { return x != k.TIME && !k.EVENTS.contains(x) }
            return true
        }
    }

    private func starting(_ k: String) -> [Line] {
        // A plain time only needs to nag what is still open.
        k == RuleKind.shared.TIME ? [first(k), Line(k: RuleKind.shared.UNDONE, v: [])] : [first(k)]
    }

    private func first(_ kind: String) -> Line {
        let k = RuleKind.shared
        let home = (places.first { $0.kind == "home" } ?? places.first)?.id ?? ""
        let v: [String] = switch kind {
        case k.TIME: ["21:00"]
        case k.EVERY: ["2"]
        case k.SPAN: ["18:00", ""]
        case k.DAYS: ["1", "2", "3", "4", "5"]
        case k.BEFORE: ["30"]
        case k.LEAD: ["0", "09:00"]
        case k.PLACE: [Place.companion.ARRIVE, home]
        case k.AT: [home]
        case k.MAC: [k.MAC_FIRST]
        case k.POWER: [k.POWER_CHARGING]
        case k.AFTER: [habits.first?.id ?? ""]
        default: []
        }
        return Line(k: kind, v: v)
    }

    @ViewBuilder private func menu(_ kinds: [String], pick: @escaping (String) -> Void) -> some View {
        let k = RuleKind.shared
        let groups: [(String, [String])] = [
            ("Time", [k.BEFORE, k.LEAD, k.TIME, k.EVERY, k.SPAN, k.DAYS]), ("Place", [k.PLACE, k.AT]), ("Devices", [k.MAC, k.POWER]), ("ZenTask", [k.UNDONE, k.AFTER]),
        ]
        ForEach(groups, id: \.0) { title, members in
            let shown = members.filter(kinds.contains)
            if !shown.isEmpty {
                Section(title) {
                    ForEach(shown, id: \.self) { kind in
                        Button(Self.title(kind), systemImage: Self.symbol(kind)) { pick(kind) }
                            .disabled((kind == k.PLACE || kind == k.AT) && places.isEmpty || kind == k.AFTER && habits.isEmpty)
                    }
                }
            }
        }
    }

    static func title(_ kind: String) -> String {
        let k = RuleKind.shared
        return switch kind {
        case k.TIME: "At a time"
        case k.EVERY: "Every few hours"
        case k.SPAN: "Before, after, between"
        case k.DAYS: "Days of the week"
        case k.BEFORE: "Before it starts"
        case k.LEAD: "Days before"
        case k.PLACE: "Arrive or leave"
        case k.AT: "While I am there"
        case k.MAC: "I open the Mac"
        case k.POWER: "Phone charging"
        case k.UNDONE: "Still not done"
        case k.AFTER: "Another habit is done"
        default: "Something newer"
        }
    }

    static func symbol(_ kind: String) -> String {
        let k = RuleKind.shared
        return switch kind {
        case k.TIME, k.SPAN: "clock"
        case k.EVERY: "repeat"
        case k.DAYS, k.LEAD: "calendar"
        case k.BEFORE: "timer"
        case k.PLACE: "mappin.and.ellipse"
        case k.AT: "house"
        case k.MAC: "macbook"
        case k.POWER: "bolt"
        case k.UNDONE: "checkmark.circle"
        case k.AFTER: "link"
        default: "questionmark.circle"
        }
    }

    private static func device(_ kind: String) -> String? {
        kind == RuleKind.shared.MAC ? "Mac" : kind == RuleKind.shared.POWER ? "Phone" : nil
    }
}

private struct RuleCard<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        content
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, Theme.Card.rowPadding)
            .padding(.trailing, Theme.Space.s)
            .padding(.vertical, Theme.Space.xs)
            .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }
}

/// One condition: its words with the values as tokens.
private struct RuleLineEditor: View {
    @Binding var line: RemindRuleEditor.Line
    let places: [Place]
    let habits: [Habit]
    private let k = RuleKind.shared

    var body: some View {
        HStack(spacing: Theme.Space.s) {
            switch line.k {
            case k.TIME:
                Text("It is")
                TimeToken(time: value(0))
            case k.EVERY:
                Text("It has been")
                TokenMenu(text: hours(line.v.first)) {
                    ForEach([1, 2, 3, 4, 6, 8, 12], id: \.self) { h in Button(hours("\(h)")) { line.v = ["\(h)"] } }
                }
            case k.SPAN:
                Text("The time is")
                TokenPopover(text: ReminderRule.companion.spanText(v: line.v)) { SpanEditor(v: $line.v) }
            case k.DAYS:
                Text("The day is")
                TokenPopover(text: line.v.isEmpty ? "any day" : ReminderRule.companion.daysText(v: line.v)) {
                    WeekdayChips(days: Binding(get: { Set(line.v.compactMap { Int($0) }) }, set: { if !$0.isEmpty { line.v = $0.sorted().map(String.init) } }))
                        .padding(Theme.Space.l)
                }
            case k.BEFORE:
                Text("It is")
                TokenMenu(text: lead(line.v.first)) {
                    ForEach([0, 5, 10, 15, 30, 60, 120, 1440], id: \.self) { m in Button(lead("\(m)")) { line.v = ["\(m)"] } }
                }
                if line.v.first != "0" { Text("before it starts") }
            case k.LEAD:
                Text("It is")
                TokenMenu(text: RuleText.shared.leadDay(days: line.v.first ?? "0")) {
                    ForEach([0, 1, 2, 3, 7], id: \.self) { d in Button(RuleText.shared.leadDay(days: "\(d)")) { value(0).wrappedValue = "\(d)" } }
                }
                Text("at")
                TimeToken(time: value(1))
            case k.PLACE:
                Text("I")
                TokenMenu(text: line.v.first == Place.companion.LEAVE ? "leave" : "arrive at") {
                    Button("arrive at") { value(0).wrappedValue = Place.companion.ARRIVE }
                    Button("leave") { value(0).wrappedValue = Place.companion.LEAVE }
                }
                placeMenu(1)
            case k.AT:
                Text("I am at")
                placeMenu(0)
            case k.MAC:
                Text("I open the Mac")
                TokenMenu(text: line.v.first == k.MAC_ANY ? "at any time" : "for the first time today") {
                    Button("for the first time today") { line.v = [k.MAC_FIRST] }
                    Button("at any time") { line.v = [k.MAC_ANY] }
                }
            case k.POWER:
                Text("My phone")
                TokenMenu(text: line.v.first == k.POWER_LOW ? "drops below 20%" : "starts charging") {
                    Button("starts charging") { line.v = [k.POWER_CHARGING] }
                    Button("drops below 20%") { line.v = [k.POWER_LOW] }
                }
            case k.UNDONE:
                Text("It is still not done")
            case k.AFTER:
                TokenMenu(text: habits.first { $0.id == line.v.first }?.name ?? "a habit") {
                    ForEach(habits, id: \.id) { h in Button(h.name) { line.v = [h.id] } }
                }
                Text("is done")
            default:
                Text("Something newer than this version")
            }
        }
    }

    private func placeMenu(_ i: Int) -> some View {
        TokenMenu(text: places.first { $0.id == (line.v.count > i ? line.v[i] : "") }?.name ?? "a place") {
            ForEach(places, id: \.id) { p in Button(p.name) { value(i).wrappedValue = p.id } }
        }
    }

    private func value(_ i: Int) -> Binding<String> {
        Binding { line.v.count > i ? line.v[i] : "" } set: { new in
            var v = line.v
            while v.count <= i { v.append("") }
            v[i] = new
            line.v = v
        }
    }

    private func hours(_ v: String?) -> String { v == "1" ? "1 hour" : "\(v ?? "2") hours" }

    private func lead(_ v: String?) -> String { ReminderRule.companion.leadText(minutes: Int32(v ?? "0") ?? 0) }
}

/// Before, after or between two times.
private struct SpanEditor: View {
    @Binding var v: [String]

    private enum Mode: String, CaseIterable { case after = "After", before = "Before", between = "Between" }

    private var from: String { v.first ?? "" }
    private var to: String { v.count > 1 ? v[1] : "" }
    private var mode: Mode { from.isEmpty ? .before : to.isEmpty ? .after : .between }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            Picker("Time", selection: Binding(get: { mode }, set: set)) {
                ForEach(Mode.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            HStack(spacing: Theme.Space.s) {
                if mode != .before { TimeField(time: Binding(get: { from }, set: { v = [$0, to] })) }
                if mode == .between { Text("to") }
                if mode != .after { TimeField(time: Binding(get: { to }, set: { v = [from, $0] })) }
            }
            // From is after to: such a time never comes.
            if mode == .between, from >= to { Text("The end has to be later than the start").font(.caption).foregroundStyle(Palette.high) }
        }
        .padding(Theme.Space.l)
        .frame(width: Theme.Habits.spanWidth, alignment: .leading)
    }

    private func set(_ m: Mode) {
        let a = from.isEmpty ? (to.isEmpty ? "18:00" : "09:00") : from
        let b = to.isEmpty ? "22:00" : to
        switch m {
        case .after: v = [a, ""]
        case .before: v = ["", b]
        case .between: v = a < b ? [a, b] : ["18:00", "22:00"]
        }
    }
}

/// The rule in words: "when I arrive at [Home] and it is after [18:00]", one line per card, what matters highlighted.
struct RuleSentence: View {
    let rule: ReminderRule
    let names: [String: String]

    private struct Word: Identifiable { let id: Int; let text: String; let tone: String }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            ForEach(Array(rule.cards.enumerated()), id: \.offset) { i, card in
                HStack(alignment: .top, spacing: Theme.Space.s) {
                    Text(i == 0 ? "when" : "or").font(.callout.weight(.bold)).foregroundStyle(Palette.railSelectedInk)
                        .frame(width: Theme.Habits.ruleWord, height: Theme.Habits.wordHeight, alignment: .leading)
                    FlowLayout(spacing: Theme.Space.xs) {
                        ForEach(words(card)) { word in
                            if word.tone.isEmpty {
                                Text(word.text).frame(height: Theme.Habits.wordHeight)
                            } else {
                                let tone = DrawnArt.tone(Self.tone(word.tone))
                                Text(word.text).fontWeight(.bold).foregroundStyle(tone.ink)
                                    .padding(.horizontal, Theme.Space.s)
                                    .frame(height: Theme.Habits.wordHeight)
                                    .background(tone.tile, in: RoundedRectangle(cornerRadius: Theme.Habits.segmentRadius, style: .continuous))
                            }
                        }
                    }
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(RuleText.shared.short(rule: rule, names: names))
    }

    /// Plain parts word by word, so the line breaks like text.
    private func words(_ card: [RuleLine]) -> [Word] {
        var out: [Word] = []
        for part in RuleText.shared.parts(card: card, names: names) {
            if part.tone.isEmpty {
                for w in part.text.split(separator: " ") { out.append(Word(id: out.count, text: String(w), tone: "")) }
            } else {
                out.append(Word(id: out.count, text: part.text, tone: part.tone))
            }
        }
        return out
    }

    private static func tone(_ name: String) -> String {
        switch name {
        case "time": "violet"
        case "place": "green"
        case "state": "amber"
        default: "blue"
        }
    }
}
