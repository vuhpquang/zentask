import SwiftUI
@preconcurrency import ZenTaskShared

/// What a new task starts with: a day (all day), or a time range dragged out on the calendar.
struct ComposerStart: Equatable {
    var day: Date?
    var start: Date?
    var end: Date?

    static func allDay(_ day: Date) -> ComposerStart { ComposerStart(day: day) }
    static func span(_ start: Date, _ end: Date) -> ComposerStart { ComposerStart(day: nil, start: start, end: end) }
}

/// The new-task card (Today and calendar "+", a range dragged on the calendar, the global Quick Add): the title, notes,
/// then When / Length / List / Priority as tiles. Typing `~` picks a list, `!` a priority, `#` a tag, and dates like
/// "tomorrow 9am" are read; recognised words are washed and fill the tiles. Return adds, Esc cancels.
struct TaskComposer: View {
    @Environment(TasksModel.self) private var tasks
    let start: ComposerStart?
    let done: () -> Void

    @State private var title = ""
    @State private var notes = ""
    /// The When tile: a day, and minutes after its midnight when it has a time.
    @State private var day: Date?
    @State private var minute: Int?
    @State private var length: Int?
    @State private var listId: String?
    @State private var priority: Int32 = 0
    @State private var tags: [String] = []
    @State private var pickingWhen = false
    /// Highlighted suggestion while a `~` / `!` / `#` token is being typed.
    @State private var highlight = 0
    /// Esc closes the suggestions for the token being typed (until the text changes).
    @State private var dismissed: String?
    @FocusState private var titleFocused: Bool

    init(start: ComposerStart?, text: String = "", done: @escaping () -> Void) {
        self.start = start
        self.done = done
        _title = State(initialValue: text)
        if let s = start?.start, let e = start?.end {
            let midnight = Calendar.current.startOfDay(for: s)
            _day = State(initialValue: midnight)
            _minute = State(initialValue: Int(s.timeIntervalSince(midnight) / 60))
            _length = State(initialValue: Int(e.timeIntervalSince(s) / 60))
        } else {
            _day = State(initialValue: start?.day.map { Calendar.current.startOfDay(for: $0) })
        }
    }

    var body: some View {
        let parsed = tasks.parse(title)
        let time = tasks.core.addTime(parsed: parsed, day: dayMillis, minute: minuteValue)
        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: Theme.Space.s) {
                titleField(parsed).zIndex(1) // the suggestion list covers the notes
                TextField("Notes", text: $notes, axis: .vertical)
                    .textFieldStyle(.plain)
                    .foregroundStyle(Palette.secondaryText)
                    .lineLimit(1...6)
                let shown = Array(Set(tags + parsed.tags)).sorted()
                if !shown.isEmpty {
                    HStack(spacing: Theme.Space.xs) {
                        ForEach(shown, id: \.self) { t in TagPill(name: t, color: tasks.tagColor(t)) }
                    }
                }
            }
            .padding(.horizontal, Theme.Space.l + Theme.Space.xs)
            .padding(.top, Theme.Space.l)
            .padding(.bottom, Theme.Space.m)
            .zIndex(1)
            tiles(parsed, time).padding(.horizontal, Theme.Space.l).padding(.bottom, Theme.Space.m)
            Divider()
            footer(parsed)
        }
        .frame(width: Theme.Composer.width)
        .background(.background)
        .onAppear { titleFocused = true }
    }

    // MARK: Title

    private func titleField(_ parsed: QuickAdd) -> some View {
        TextField("What would you like to do?", text: $title, axis: .vertical)
            .textFieldStyle(.plain)
            .font(.title3.weight(.semibold))
            .background(alignment: .topLeading) {
                // The same text without ink, washed behind the recognised words.
                Text(washed(parsed)).font(.title3.weight(.semibold)).accessibilityHidden(true)
            }
            .focused($titleFocused)
            .onSubmit { add(open: false) }
            .onChange(of: title) { _, _ in highlight = 0 }
            .onKeyPress(.downArrow) { move(1) }
            .onKeyPress(.upArrow) { move(-1) }
            .onKeyPress(.return) { chooseHighlighted() }
            .onKeyPress(.tab) { chooseHighlighted() }
            .onKeyPress(.escape) {
                guard let t = token, visibleChoices != nil else { return .ignored }
                dismissed = t.key
                return .handled
            }
            .overlay(alignment: .topLeading) {
                if let list = visibleChoices, !list.isEmpty {
                    ChoiceList(items: list, highlight: min(highlight, list.count - 1)) { i in choose(list[i]) }
                        .offset(y: Theme.Composer.suggestionOffset)
                }
            }
    }

    private func washed(_ parsed: QuickAdd) -> AttributedString {
        let text = NSMutableAttributedString(string: title)
        let accent = NSColor(Color.themeAccent).withAlphaComponent(Theme.Composer.tokenWash)
        for t in parsed.tokens where Int(t.end) <= text.length {
            let color = t.kind == .priority ? NSColor(Theme.PriorityColor.color(parsed.priority?.int32Value ?? 0)).withAlphaComponent(Theme.Composer.tokenWash) : accent
            text.addAttribute(.backgroundColor, value: color, range: NSRange(location: Int(t.start), length: Int(t.end - t.start)))
        }
        text.addAttribute(.foregroundColor, value: NSColor.clear, range: NSRange(location: 0, length: text.length))
        return (try? AttributedString(text, including: \.appKit)) ?? AttributedString(title)
    }

    // MARK: Quick pick (~ ! #)

    /// The word being typed, when it starts with `~`, `!` or `#`.
    private var token: QuickAddSuggest.Token? { QuickAddSuggest.shared.token(before: title) }

    private var visibleChoices: [QuickAddSuggest.Choice]? {
        guard let t = token, dismissed != t.key else { return nil }
        return QuickAddSuggest.shared.choices(token: t, projects: tasks.quickAddProjects, tags: tasks.tags, limit: Int32(Theme.Composer.maxSuggestions))
    }

    private func move(_ by: Int) -> KeyPress.Result {
        guard let list = visibleChoices, !list.isEmpty else { return .ignored }
        highlight = (min(highlight, list.count - 1) + by + list.count) % list.count
        return .handled
    }

    private func chooseHighlighted() -> KeyPress.Result {
        guard let list = visibleChoices, !list.isEmpty else { return .ignored }
        choose(list[min(highlight, list.count - 1)])
        return .handled
    }

    /// Fills the tile and takes the `~query` out of the title.
    private func choose(_ c: QuickAddSuggest.Choice) {
        if let t = token {
            let rest = QuickAddSuggest.shared.remove(text: title, token: t)
            title = rest
        }
        switch c.kind {
        case .list: pickList(c.id)
        case .priority: pickPriority(c.priority)
        default: if !tags.contains(c.id) { tags.append(c.id) }
        }
        highlight = 0
        titleFocused = true
    }

    /// A value picked in a tile replaces the words typed for it.
    private func strip(_ kind: QuickAdd.Kind) { title = QuickAddSuggest.shared.strip(text: title, parsed: tasks.parse(title), kind: kind) }
    private func pickList(_ id: String) { strip(.list); listId = id }
    private func pickPriority(_ p: Int32) { strip(.priority); priority = p }

    // MARK: Tiles

    private func tiles(_ parsed: QuickAdd, _ time: QuickAddSuggest.Time) -> some View {
        let timed = time.at != nil && !time.allDay
        let list = parsed.projectId ?? listId ?? "inbox"
        let p = parsed.priority?.int32Value ?? priority
        return HStack(spacing: Theme.Space.s) {
            Button { pickingWhen = true } label: {
                Tile(label: "When", value: whenText(time), empty: time.at == nil) { Image(systemName: "calendar").foregroundStyle(.tint) }
            }
            .buttonStyle(.plain)
            .frame(width: Theme.Composer.whenTile)
            .popover(isPresented: $pickingWhen, arrowEdge: .bottom) { whenPicker(time) }
            tileMenu {
                ForEach(LengthOptions.minutes(including: minutes), id: \.self) { m in
                    Toggle(Durations.shared.label(minutes: Int32(m)), isOn: Binding(get: { m == minutes }, set: { _ in length = m }))
                }
            } tile: {
                Tile(label: "Length", value: timed ? Durations.shared.label(minutes: Int32(minutes)) : "No time", empty: !timed) { Image(systemName: "clock").foregroundStyle(.tint) }
            }
            .disabled(!timed)
            tileMenu {
                ForEach(listChoices, id: \.0) { id, name in
                    Toggle(name, isOn: Binding(get: { id == list }, set: { _ in pickList(id) }))
                }
            } tile: {
                Tile(label: "List", value: listChoices.first { $0.0 == list }?.1 ?? "Inbox", empty: false) {
                    RoundedRectangle(cornerRadius: Theme.Detail.swatchRadius).fill(Color(hex: tasks.projects.first { $0.id == list }?.color) ?? .themeAccent)
                        .frame(width: Theme.Detail.swatch, height: Theme.Detail.swatch)
                }
            }
            tileMenu {
                Symbols.priorityPicker(Binding(get: { p }, set: { pickPriority($0) }))
            } tile: {
                Tile(label: "Priority", value: PriorityOption.all.first { $0.value == p }?.title ?? "None", empty: p == 0) {
                    Image(systemName: p > 0 ? "flag.fill" : "flag").foregroundStyle(p > 0 ? Theme.PriorityColor.color(p) : Palette.secondaryText)
                }
            }
        }
    }

    private func tileMenu(@ViewBuilder _ items: () -> some View, @ViewBuilder tile: () -> some View) -> some View {
        Menu(content: items, label: tile).menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
    }

    /// The day, and a time when it has one. Picking here replaces the date words in the title.
    private func whenPicker(_ time: QuickAddSuggest.Time) -> some View {
        let at = time.at.map { Date(timeIntervalSince1970: Double($0.int64Value) / 1000) }
        let cal = Calendar.current
        let shownDay = at.map { cal.startOfDay(for: $0) }
        let shownMinute = time.allDay ? nil : at.map { cal.component(.hour, from: $0) * 60 + cal.component(.minute, from: $0) }
        let today = cal.startOfDay(for: .now)
        let nextWeek = cal.nextDate(after: today, matching: DateComponents(weekday: 2), matchingPolicy: .nextTime) ?? today
        return VStack(alignment: .leading, spacing: Theme.Space.m) {
            HStack(spacing: Theme.Space.s) {
                Button("Today") { setWhen(today, shownMinute) }
                Button("Tomorrow") { setWhen(cal.date(byAdding: .day, value: 1, to: today), shownMinute) }
                Button("Next week") { setWhen(nextWeek, shownMinute) }
                Spacer(minLength: 0)
                Button("No date") { setWhen(nil, nil); pickingWhen = false }
            }
            .controlSize(.small)
            MonthPicker(selection: Binding(get: { shownDay ?? today }, set: { setWhen(cal.startOfDay(for: $0), shownMinute) }))
            Divider()
            HStack {
                Toggle("Time", isOn: Binding(get: { shownMinute != nil }, set: { on in setWhen(shownDay ?? today, on ? nextQuarter() : nil) }))
                Spacer()
                if let m = shownMinute {
                    DatePicker("Time", selection: Binding(get: { (shownDay ?? today).addingTimeInterval(Double(m) * 60) },
                                                          set: { setWhen(shownDay ?? today, cal.component(.hour, from: $0) * 60 + cal.component(.minute, from: $0)) }),
                               displayedComponents: .hourAndMinute).labelsHidden()
                }
            }
        }
        .padding(Theme.Space.l)
        .frame(width: Theme.Composer.whenWidth)
    }

    private func setWhen(_ d: Date?, _ m: Int?) {
        strip(.date)
        day = d
        minute = m
    }

    private func nextQuarter() -> Int {
        let now = Calendar.current.dateComponents([.hour, .minute], from: .now)
        let step = Theme.Calendar.snapMinutes
        return min(24 * 60 - step, ((now.hour ?? 0) * 60 + (now.minute ?? 0) + step - 1) / step * step)
    }

    // MARK: Values

    private var minutes: Int { length ?? Int(tasks.core.timelinePrefs().dropMinutes) }
    private var dayMillis: KotlinLong? { day.map { KotlinLong(value: Int64($0.timeIntervalSince1970 * 1000)) } }
    private var minuteValue: KotlinInt? { minute.map { KotlinInt(int: Int32($0)) } }

    private var listChoices: [(String, String)] { [("inbox", "Inbox")] + tasks.listProjects.map { ($0.id, $0.name) } }

    private func whenText(_ time: QuickAddSuggest.Time) -> String {
        guard let at = time.at else { return "No date" }
        let d = Date(timeIntervalSince1970: Double(at.int64Value) / 1000)
        let cal = Calendar.current
        let day = cal.isDateInToday(d) ? "Today" : cal.isDateInTomorrow(d) ? "Tomorrow" : d.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))
        return time.allDay ? day : day + " " + d.formatted(date: .omitted, time: .shortened)
    }

    // MARK: Footer

    private func footer(_ parsed: QuickAdd) -> some View {
        let empty = parsed.title.trimmingCharacters(in: .whitespaces).isEmpty
        // Esc and Return go to the suggestion list while it is open.
        let choosing = visibleChoices?.isEmpty == false
        return HStack(spacing: Theme.Space.m) {
            Menu {
                Button("Tags", systemImage: "number") {
                    title = title.isEmpty || title.hasSuffix(" ") ? title + "#" : title + " #"
                    titleFocused = true
                }
                if !tasks.templates.isEmpty {
                    Menu("New from template", systemImage: "doc.on.doc") {
                        ForEach(tasks.templates, id: \.id) { t in
                            Button(t.name.isEmpty ? t.title : t.name) {
                                _ = tasks.core.templateActions.use(id: t.id, filter: SidebarItem.project(listId ?? "inbox").filter, projectId: listId)
                                done()
                            }
                        }
                    }
                }
                Button("Open full task", systemImage: "arrow.up.forward.square") { add(open: true) }.disabled(empty)
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: Theme.IconButton.icon))
                    .foregroundStyle(Palette.secondaryText)
                    .frame(width: Theme.IconButton.size, height: Theme.IconButton.size)
                    .contentShape(Rectangle())
            }
            .menuStyle(.button)
            .buttonStyle(.plain)
            .menuIndicator(.hidden)
            .fixedSize()
            .help("Tags, templates, open the full task")
            Spacer()
            Button("Cancel", role: .cancel, action: done)
                .buttonStyle(.plain)
                .keyboardShortcut(choosing ? nil : KeyboardShortcut.cancelAction)
            Button("Add task") { add(open: false) }
                .keyboardShortcut(choosing ? nil : KeyboardShortcut.defaultAction)
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .disabled(empty)
        }
        .padding(.horizontal, Theme.Space.l)
        .frame(height: Theme.Composer.footerHeight)
    }

    private func add(open: Bool) {
        guard let task = tasks.core.addTask(parsed: tasks.parse(title), day: dayMillis, minute: minuteValue, minutes: Int32(minutes), projectId: listId,
                                            priority: priority, tags: tags, notes: notes) else { return }
        done()
        if open { tasks.openFull(task.id) }
    }
}

extension QuickAddSuggest.Token {
    /// Names the word being typed, to remember that Esc closed its list.
    var key: String { "\(start):\(query)" }
}

/// One value of the new task: icon, small label, the value.
private struct Tile<Icon: View>: View {
    let label: String
    let value: String
    let empty: Bool
    @ViewBuilder let icon: Icon

    var body: some View {
        HStack(spacing: Theme.Space.s) {
            icon.frame(width: Theme.Composer.tileIcon)
            VStack(alignment: .leading, spacing: 0) {
                Text(label).font(.caption).foregroundStyle(Palette.secondaryText)
                Text(value).font(.callout.weight(.semibold)).foregroundStyle(empty ? AnyShapeStyle(Palette.secondaryText) : AnyShapeStyle(.primary)).lineLimit(1)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, Theme.Space.s + Theme.Space.xxs)
        .frame(maxWidth: .infinity)
        .frame(height: Theme.Composer.tileHeight)
        .background(Palette.track, in: RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

/// The floating suggestion list under the title (the text field keeps focus; ↑↓ and Return drive it).
private struct ChoiceList: View {
    let items: [QuickAddSuggest.Choice]
    let highlight: Int
    let pick: (Int) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(items.enumerated()), id: \.element.id) { i, item in
                Button { pick(i) } label: {
                    HStack(spacing: Theme.Space.s) {
                        Image(systemName: symbol(item)).foregroundStyle(tint(item)).frame(width: Theme.List.pickerIcon)
                        Text(item.isNew ? "Create #\(item.label)" : item.kind == .tag ? "#" + item.label : item.label).lineLimit(1)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, Theme.Space.s)
                    .frame(height: Theme.List.pickerRow)
                    .background(RoundedRectangle(cornerRadius: Theme.Radius.tile - Theme.Space.xs, style: .continuous)
                        .fill(i == highlight ? AnyShapeStyle(.tint.opacity(Theme.Opacity.chip)) : AnyShapeStyle(.clear)))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(Theme.Space.xs)
        .frame(width: Theme.Composer.suggestionWidth)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous).strokeBorder(.quaternary))
        .shadow(radius: Theme.Space.s, y: Theme.Space.xxs)
    }

    private func symbol(_ c: QuickAddSuggest.Choice) -> String {
        switch c.kind {
        case .list: "square.fill"
        case .priority: c.priority > 0 ? "flag.fill" : "flag"
        default: c.isNew ? "plus" : "number"
        }
    }

    private func tint(_ c: QuickAddSuggest.Choice) -> Color {
        c.kind == .priority ? Theme.PriorityColor.color(c.priority) : Color(hex: c.color) ?? .themeAccent
    }
}
