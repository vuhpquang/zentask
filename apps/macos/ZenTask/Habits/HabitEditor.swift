import SwiftUI
@preconcurrency import ZenTaskShared

/// New and Edit habit: what kind it is, ready-made examples, icon and name, then the few settings of that kind.
/// `.remind` shows "Remind me" alone.
struct HabitEditor: View {
    @Environment(HabitsModel.self) private var habits
    @Environment(\.dismiss) private var dismiss
    let editing: HabitSheet
    @State private var draft: HabitDraft
    @State private var preset: String?
    @State private var original: Habit?
    @State private var inner: Inner?
    @FocusState private var naming: Bool

    private enum Inner: String, Identifiable { case remind, script; var id: String { rawValue } }

    init(editing: HabitSheet) {
        self.editing = editing
        _draft = State(initialValue: HabitDraft())
    }

    /// For snapshots: open on a filled form.
    init(editing: HabitSheet, draft: HabitDraft, preset: String?) {
        self.editing = editing
        _draft = State(initialValue: draft)
        _preset = State(initialValue: preset)
    }

    private var isNew: Bool { editing.habitId == nil }

    var body: some View {
        Group {
            if case .remind(let id) = editing, let row = habits.row(id) {
                RemindRuleEditor(rule: ReminderRule.editable(row.habit), subtitle: "\(row.habit.name), \(HabitText.inline(row.schedule))", subject: .habit(id: id), core: habits.core) {
                    habits.setRule($0, habitId: id)
                }
            } else {
                form
            }
        }
        .onAppear(perform: load)
    }

    private var form: some View {
        VStack(alignment: .leading, spacing: Theme.Space.l) {
            KindPicker(kind: Binding(get: { draft.kind }, set: pick))
            if isNew { presets }
            HStack(spacing: Theme.Space.l) {
                IconPickerButton(iconId: $draft.iconId, tone: $draft.tone, emoji: HabitLook.emoji(original?.icon))
                TextField("Name", text: $draft.name)
                    .textFieldStyle(.plain)
                    .font(.title2.weight(.semibold))
                    .focused($naming)
                    .padding(.horizontal, Theme.Card.rowPadding)
                    .frame(height: Theme.Habits.nameHeight)
                    .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(naming ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.border), lineWidth: naming ? Theme.Card.selected : Theme.Card.border))
            }
            settings
            Spacer(minLength: 0)
            HStack {
                Button("Cancel", role: .cancel) { dismiss() }.keyboardShortcut(.cancelAction)
                Spacer()
                Button(isNew ? "Create" : "Save", action: save)
                    .keyboardShortcut(.defaultAction)
                    .buttonStyle(.borderedProminent)
                    .disabled(!draft.isValid)
            }
            .controlSize(.large)
        }
        .padding(Theme.Space.xl)
        .frame(width: Theme.Habits.sheetWidth)
        .frame(height: isNew ? Theme.Habits.sheetHeight : nil)
        .sheet(item: $inner) { sheet in
            switch sheet {
            case .remind:
                RemindRuleEditor(rule: draft.rule, subtitle: "\(draft.name.isEmpty ? "New habit" : draft.name), \(HabitText.inline(draft.frequencyText))", subject: .habit(id: original?.id), core: habits.core) { draft.rule = $0 }
            case .script:
                ScriptEditor(draft: $draft, names: habits.names, habitId: original?.id, core: habits.core)
            }
        }
    }

    private func load() {
        guard original == nil else { return }
        if let id = editing.habitId {
            guard let habit = habits.row(id)?.habit else { return }
            original = habit
            draft = HabitDraft(habit: habit)
        } else if preset == nil, draft.name.isEmpty {
            if case .new(let part) = editing { draft = HabitDraft.fresh(part: part) }
            naming = true
        }
    }

    private func save() {
        guard draft.isValid else { return }
        habits.save(draft, original: original)
        dismiss()
    }

    // MARK: Kind and examples

    private func pick(_ kind: HabitKind) {
        guard kind != draft.kind else { return }
        if isNew, draft.name.isEmpty || draft.name == preset, let first = HabitPreset.all(kind).first {
            // Still an example: show the new kind's first one.
            use(first, kind)
        } else {
            draft.change(to: kind)
        }
    }

    private func use(_ p: HabitPreset, _ kind: HabitKind) {
        preset = p.id
        let home = habits.core.placeActions.list().first { $0.kind == "home" }?.id
        draft = p.draft(kind, home: home, part: draft.dayPart)
    }

    private var presets: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Theme.Space.s), count: 3), spacing: Theme.Space.s) {
            ForEach(HabitPreset.all(draft.kind)) { p in
                PresetTile(selected: preset == p.id && draft.name == p.name, title: p.name, line: p.line) {
                    IconTile(iconId: p.iconId, tone: p.tone, size: Theme.Habits.cardIcon)
                } action: { use(p, draft.kind) }
            }
        }
    }

    // MARK: Settings of each kind

    private var settings: some View {
        VStack(spacing: 0) {
            switch draft.kind {
            case .build:
                repeats
                row(.symbol("flag"), "Goal") { AmountToken(draft: $draft, optional: true, text: draft.goalText) }
                after
                remind
                row(.feather, "Tiny version", info: "Counts on a hard day and keeps the run, for half the coins.") {
                    TextField("None", text: $draft.tiny).textFieldStyle(.roundedBorder).multilineTextAlignment(.trailing).frame(width: Theme.Habits.tinyField)
                }
            case .quit:
                instead
                wait
                ask
            case .limit:
                row(.symbol("gauge.with.needle"), "At most") { AmountToken(draft: $draft, optional: false, text: draft.limitText) }
                instead
                wait
                ask
            case .chore:
                repeats
                row(.symbol("arrow.counterclockwise"), "Count from") {
                    TokenMenu(text: draft.fromLast ? "Last time done" : "Fixed day") {
                        Button("Last time done") { draft.fromLast = true }
                        Button("Fixed day") { draft.fromLast = false }
                    }
                }
                remind
                script
            case .goal:
                row(.symbol("target"), "Reach") { AmountToken(draft: $draft, optional: false, text: draft.goalText) }
                row(.symbol("calendar"), "By") { EndDateToken(stamp: $draft.endDate, habits: habits) }
                remind
            case .track:
                row(.symbol("waveform.path.ecg"), "Record") {
                    TokenPopover(text: draft.unit.isEmpty ? "Number" : "Number, \(draft.unit)") {
                        TextField("Unit", text: $draft.unit).textFieldStyle(.roundedBorder).frame(width: Theme.Habits.amountField * 2).padding(Theme.Space.l)
                    }
                }
                repeats
                remind
            }
        }
        .padding(.horizontal, Theme.Card.rowPadding)
        .padding(.vertical, Theme.Space.s)
        .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }

    private func row<V: View>(_ glyph: LineIcon.Glyph, _ title: String, info: String? = nil, @ViewBuilder value: () -> V) -> some View {
        SettingRow(glyph: glyph, title: title, info: info, value: value)
    }

    private var repeats: some View {
        row(.symbol("repeat"), "Repeat") {
            TokenPopover(text: draft.frequencyText) { FrequencyEditor(frequency: $draft.frequency, chore: draft.kind == .chore) }
        }
    }

    private var remind: some View {
        row(.symbol("bell"), "Remind me") {
            TokenButton(text: draft.rule.isEmpty ? "Never" : RuleText.shared.short(rule: draft.rule, names: habits.names)) { inner = .remind }
        }
    }

    private var others: [HabitRow] { habits.active.filter { $0.habit.id != original?.id && !$0.kind.isAvoid } }

    private var after: some View {
        row(.symbol("link"), "After") {
            let moment = HabitStacks.shared.moment(after: draft.after)
            let habit = draft.after.flatMap { habits.row($0) }
            TokenPopover(text: moment?.name ?? habit?.habit.name ?? "Nothing", leading: afterIcon(moment, habit)) {
                AfterPicker(after: $draft.after, treat: $draft.treat, habits: others)
            }
        }
    }

    private func afterIcon(_ moment: HabitMoment?, _ habit: HabitRow?) -> AnyView? {
        if let moment { return AnyView(IconTile(iconId: moment.iconId, tone: moment.tone, size: Theme.Habits.tokenIcon)) }
        return habit.map { AnyView(HabitIcon(habit: $0.habit, size: Theme.Habits.tokenIcon)) }
    }

    private var instead: some View {
        row(.symbol("arrow.left.arrow.right"), "Do instead") {
            let habit = draft.insteadId.flatMap { habits.row($0) }
            TokenPopover(text: habit?.habit.name ?? "Nothing", leading: afterIcon(nil, habit)) {
                HabitChips(rows: others, selected: draft.insteadId) { draft.insteadId = $0 == draft.insteadId ? nil : $0 }
                    .padding(Theme.Space.l)
                    .frame(width: Theme.Habits.afterWidth, alignment: .leading)
            }
        }
    }

    private var wait: some View {
        row(.symbol("timer"), "Wait first") {
            TokenMenu(text: "\(draft.waitMinutes) min") {
                ForEach(HabitKinds.shared.WAITS, id: \.self) { m in Button("\(m) min") { draft.waitMinutes = m.int32Value } }
            }
        }
    }

    private var ask: some View {
        row(.symbol("questionmark.bubble"), "Ask me at") {
            if let at = draft.askAt { TimeToken(time: Binding(get: { at }, set: { draft.askAt = $0 })) }
            Toggle("Ask me", isOn: Binding(get: { draft.askAt != nil }, set: { draft.askAt = $0 ? "22:00" : nil })).labelsHidden().toggleStyle(.switch)
        }
    }

    private var script: some View {
        row(.symbol("apple.terminal"), "Script") {
            if let script = draft.script {
                TokenButton(text: script.cmd.isEmpty ? "Add a command" : ScriptEditor.title(script.mode)) { inner = .script }
            }
            Toggle("Script", isOn: Binding(get: { draft.script != nil }, set: { on in
                draft.script = on ? HabitScript(cmd: "", mode: HabitScript.companion.ASK, checkIn: true, tellFail: true, stopAfter: 10) : nil
                if on { inner = .script }
            })).labelsHidden().toggleStyle(.switch)
        }
    }
}

/// Icon, title, an (i) when the title can't say it all, and the value on the right.
struct SettingRow<Value: View>: View {
    let glyph: LineIcon.Glyph
    let title: String
    var info: String? = nil
    @ViewBuilder let value: Value

    var body: some View {
        HStack(spacing: Theme.Space.s) {
            LineIcon(glyph: glyph, size: Theme.Habits.factIcon).foregroundStyle(Palette.secondaryText).frame(width: Theme.Habits.editorIconBox)
            Text(title)
            if let info { InfoButton(text: info) }
            Spacer(minLength: Theme.Space.l)
            value
        }
        .frame(minHeight: Theme.Habits.settingHeight)
    }
}

/// The one place an explanation may live: a small (i), read on hover or a click.
struct InfoButton: View {
    let text: String
    @State private var open = false

    var body: some View {
        Button { open = true } label: { Image(systemName: "info.circle").font(.callout).foregroundStyle(Palette.secondaryText) }
            .buttonStyle(.plain)
            .help(text)
            .accessibilityLabel(text)
            .popover(isPresented: $open, arrowEdge: .bottom) {
                Text(text).font(.callout).fixedSize(horizontal: false, vertical: true).frame(width: Theme.Habits.spanWidth, alignment: .leading).padding(Theme.Space.m)
            }
    }
}

private struct KindPicker: View {
    @Binding var kind: HabitKind

    var body: some View {
        HStack(spacing: Theme.Space.s) {
            ForEach(HabitKind.allCases) { k in
                ChoiceTile(selected: k == kind, height: Theme.Habits.kindHeight) {
                    VStack(spacing: Theme.Space.s) {
                        LineIcon(glyph: k.glyph, size: Theme.Habits.kindIcon).frame(height: Theme.Habits.kindIcon + Theme.Space.xs)
                        Text(k.title).font(.body.weight(.semibold))
                    }
                } action: { kind = k }
            }
        }
    }
}

/// A selectable box: accent outline and tint when picked.
struct ChoiceTile<Content: View>: View {
    let selected: Bool
    let height: CGFloat
    @ViewBuilder let content: Content
    let action: () -> Void

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous)
        Button(action: action) {
            content
                .foregroundStyle(selected ? AnyShapeStyle(Palette.railSelectedInk) : AnyShapeStyle(.primary))
                .frame(maxWidth: .infinity)
                .frame(height: height)
                .background(selected ? AnyShapeStyle(Palette.railSelected) : AnyShapeStyle(.background), in: shape)
                .overlay(shape.strokeBorder(selected ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.border), lineWidth: selected ? Theme.Card.selected : Theme.Card.border))
                .contentShape(shape)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

struct PresetTile<Icon: View>: View {
    let selected: Bool
    let title: String
    let line: String
    @ViewBuilder let icon: Icon
    let action: () -> Void

    var body: some View {
        ChoiceTile(selected: selected, height: Theme.Habits.presetHeight) {
            HStack(spacing: Theme.Space.m) {
                icon
                VStack(alignment: .leading, spacing: 0) {
                    Text(title).font(.body.weight(.semibold)).lineLimit(1)
                    if !line.isEmpty { Text(line).font(.caption).foregroundStyle(Palette.secondaryText).lineLimit(1) }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, Theme.Space.s)
        } action: { action() }
    }
}

// MARK: Values

/// "20 pages": the amount, its unit, what one click adds, and for a limit whether it is for a day or a week.
private struct AmountToken: View {
    @Binding var draft: HabitDraft
    /// Build habits can be just done or not.
    let optional: Bool
    let text: String

    var body: some View {
        TokenPopover(text: text) {
            VStack(alignment: .leading, spacing: Theme.Space.m) {
                if optional {
                    Picker("Goal", selection: $draft.isNumber) {
                        Text("Done or not").tag(false)
                        Text("Amount").tag(true)
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                }
                if draft.isNumber || !optional {
                    Grid(alignment: .leading, horizontalSpacing: Theme.Space.m, verticalSpacing: Theme.Space.s) {
                        GridRow {
                            Text(draft.kind == .limit ? "At most" : "Goal")
                            TextField("Amount", value: $draft.goal, format: .number).frame(width: Theme.Habits.amountField)
                            TextField("Unit", text: $draft.unit).frame(width: Theme.Habits.amountField)
                        }
                        GridRow {
                            Text("Each click")
                            TextField("Step", value: $draft.step, format: .number).frame(width: Theme.Habits.amountField)
                            Text(draft.unit).foregroundStyle(Palette.secondaryText)
                        }
                    }
                    .textFieldStyle(.roundedBorder)
                    if draft.kind == .limit {
                        Picker("For", selection: $draft.weekly) {
                            Text("A day").tag(false)
                            Text("A week").tag(true)
                        }
                        .pickerStyle(.segmented)
                        .labelsHidden()
                    }
                }
            }
            .padding(Theme.Space.l)
        }
    }
}

private struct EndDateToken: View {
    @Binding var stamp: Int32?
    let habits: HabitsModel

    var body: some View {
        TokenPopover(text: stamp.map { habits.date($0).formatted(.dateTime.day().month(.abbreviated).year()) } ?? "No date") {
            VStack(alignment: .leading, spacing: Theme.Space.m) {
                DatePicker("By", selection: Binding(get: { stamp.map(habits.date) ?? .now }, set: { stamp = habits.stamp($0) }), in: Date.now..., displayedComponents: .date)
                    .datePickerStyle(.graphical)
                    .labelsHidden()
                if stamp != nil { Button("No date") { stamp = nil } }
            }
            .padding(Theme.Space.l)
        }
    }
}

/// How often: every day, on some weekdays, so many times a week or month, or every few days.
private struct FrequencyEditor: View {
    @Binding var frequency: HabitDraft.Frequency
    let chore: Bool

    private enum Mode: Hashable { case daily, weekdays, week, month, days }

    private var mode: Mode {
        switch frequency {
        case .daily: .daily
        case .weekdays: .weekdays
        case .timesAWeek: .week
        case .timesAMonth: .month
        case .everyDays: .days
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            Picker("Repeat", selection: Binding(get: { mode }, set: set)) {
                Text("Every day").tag(Mode.daily)
                Text("On weekdays I pick").tag(Mode.weekdays)
                Text("Times a week").tag(Mode.week)
                Text("Times a month").tag(Mode.month)
                Text("Every few days").tag(Mode.days)
            }
            .pickerStyle(.radioGroup)
            .labelsHidden()
            switch frequency {
            case .weekdays(let set):
                WeekdayChips(days: Binding(get: { Set(set.map { $0 == 1 ? 7 : $0 - 1 }) }, set: { frequency = .weekdays(Set($0.map { $0 == 7 ? 1 : $0 + 1 })) }))
            case .timesAWeek(let n): Stepper(n == 1 ? "Once a week" : "\(n) times a week", value: Binding(get: { n }, set: { frequency = .timesAWeek($0) }), in: 1...7)
            case .timesAMonth(let n): Stepper(n == 1 ? "Once a month" : "\(n) times a month", value: Binding(get: { n }, set: { frequency = .timesAMonth($0) }), in: 1...31)
            case .everyDays(let n): Stepper("Every \(n) days", value: Binding(get: { n }, set: { frequency = .everyDays($0) }), in: 2...90)
            case .daily: EmptyView()
            }
        }
        .padding(Theme.Space.l)
    }

    private func set(_ m: Mode) {
        switch m {
        case .daily: frequency = .daily
        case .weekdays: frequency = .weekdays([2, 3, 4, 5, 6])
        case .week: frequency = .timesAWeek(chore ? 1 : 3)
        case .month: frequency = .timesAMonth(chore ? 1 : 4)
        case .days: frequency = .everyDays(chore ? 7 : 2)
        }
    }
}

/// "After": another habit or a moment of the day, as chips.
private struct AfterPicker: View {
    @Binding var after: String?
    @Binding var treat: Bool
    let habits: [HabitRow]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            if !habits.isEmpty {
                Text("Habits").font(.callout.weight(.semibold)).foregroundStyle(Palette.secondaryText)
                HabitChips(rows: habits, selected: after, pick: pick)
            }
            Text("Moments").font(.callout.weight(.semibold)).foregroundStyle(Palette.secondaryText)
            FlowLayout(spacing: Theme.Space.s) {
                ForEach(HabitStacks.shared.MOMENTS, id: \.id) { m in
                    PickChip(title: m.name, selected: after == m.key) { IconTile(iconId: m.iconId, tone: m.tone, size: Theme.Habits.chipIcon) } action: { pick(m.key) }
                }
            }
            if after != nil {
                Toggle(isOn: $treat) { Label("A treat", systemImage: "gift") }.toggleStyle(.switch).controlSize(.small)
            }
        }
        .padding(Theme.Space.l)
        .frame(width: Theme.Habits.afterWidth, alignment: .leading)
    }

    private func pick(_ id: String) {
        after = after == id ? nil : id
        if after == nil { treat = false }
    }
}

private struct HabitChips: View {
    let rows: [HabitRow]
    let selected: String?
    let pick: (String) -> Void

    var body: some View {
        if rows.isEmpty {
            Text("No other habits yet").foregroundStyle(Palette.secondaryText)
        } else {
            FlowLayout(spacing: Theme.Space.s) {
                ForEach(rows, id: \.habit.id) { row in
                    PickChip(title: row.habit.name, selected: selected == row.habit.id) { HabitIcon(habit: row.habit, size: Theme.Habits.chipIcon) } action: { pick(row.habit.id) }
                }
            }
        }
    }
}

private struct PickChip<Icon: View>: View {
    let title: String
    let selected: Bool
    @ViewBuilder let icon: Icon
    let action: () -> Void

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Habits.buttonRadius, style: .continuous)
        Button(action: action) {
            HStack(spacing: Theme.Habits.coinGap) {
                icon
                Text(title).font(.callout.weight(.medium)).lineLimit(1)
            }
            .foregroundStyle(selected ? AnyShapeStyle(Palette.railSelectedInk) : AnyShapeStyle(.primary))
            .padding(.leading, Theme.Space.xs)
            .padding(.trailing, Theme.Space.s + Theme.Space.xxs)
            .frame(height: Theme.Habits.chipHeight)
            .background(selected ? AnyShapeStyle(Palette.railSelected) : AnyShapeStyle(.background), in: shape)
            .overlay(shape.strokeBorder(selected ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.border), lineWidth: selected ? Theme.Card.selected : Theme.Card.border))
            .contentShape(shape)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
