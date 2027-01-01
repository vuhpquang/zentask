import SwiftUI
@preconcurrency import ZenTaskShared

// Calendar chrome: the left bar (mini month + what to show), the View options sheet, and "+" new task.

extension CalendarViewOptions {
    /// A copy with some fields changed (Kotlin data classes have no default arguments in Swift).
    func with(lists: [String]? = nil, tags: [String]? = nil, showCompleted: Bool? = nil, showHabits: Bool? = nil,
              showCountdowns: Bool? = nil, colorBy: String? = nil, showLunar: Bool? = nil, showChecklist: Bool? = nil,
              showRepeats: Bool? = nil, showFocus: Bool? = nil, habitColor: String? = nil, countdownColor: String? = nil,
              itemStyle: String? = nil, showIcons: Bool? = nil, yearHeatmap: Bool? = nil, extraZone: String? = nil) -> CalendarViewOptions {
        CalendarViewOptions(lists: lists ?? self.lists, tags: tags ?? self.tags, showCompleted: showCompleted ?? self.showCompleted,
                            showHabits: showHabits ?? self.showHabits, showCountdowns: showCountdowns ?? self.showCountdowns,
                            colorBy: colorBy ?? self.colorBy, showLunar: showLunar ?? self.showLunar,
                            showChecklist: showChecklist ?? self.showChecklist, showRepeats: showRepeats ?? self.showRepeats,
                            showFocus: showFocus ?? self.showFocus, habitColor: habitColor ?? self.habitColor,
                            countdownColor: countdownColor ?? self.countdownColor, itemStyle: itemStyle ?? self.itemStyle,
                            showIcons: showIcons ?? self.showIcons, yearHeatmap: yearHeatmap ?? self.yearHeatmap,
                            extraZone: extraZone ?? self.extraZone)
    }

    var isModern: Bool { itemStyle == "modern" }
}

/// Left column (spec 2026-12-19 §3): a mini month (lunar dates, dots on busy days, the shown range tinted), the
/// shown day's habits and "Not scheduled". With `filtersOnly` it is the header's filter popover: what to show.
struct CalendarSideBar: View {
    @Environment(CalendarModel.self) private var cal
    @Environment(TasksModel.self) private var tasks
    var filtersOnly = false
    @State private var month: Date = .now
    @State private var listsOpen = true
    @State private var tagsOpen = false
    @State private var calendarsOpen = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: filtersOnly ? Theme.Space.l : Theme.Card.sectionGap) {
                if filtersOnly {
                    show
                } else {
                    miniMonth
                    DayHabits()
                    NotScheduled()
                }
            }
            .padding(Theme.Space.l)
        }
        .onAppear { month = cal.anchor }
        .onChange(of: cal.anchor) { _, a in month = a }
    }

    // MARK: Mini month

    private var miniMonth: some View {
        let c = cal.calendar
        let first = c.dateInterval(of: .month, for: month)?.start ?? month
        let gridStart = c.dateInterval(of: .weekOfYear, for: first)?.start ?? first
        let busy = Set(cal.days.filter { !$0.allDay.isEmpty || !$0.timed.isEmpty }.map { c.startOfDay(for: cal.date(of: $0)) })
        let range = cal.range
        let rangeEnd = c.date(byAdding: .day, value: range.count, to: range.first) ?? range.first
        let symbols = c.veryShortStandaloneWeekdaySymbols
        let weekdays = Array(symbols[(c.firstWeekday - 1)...] + symbols[..<(c.firstWeekday - 1)])
        return VStack(spacing: Theme.Space.xs) {
            HStack {
                Text(month.formatted(.dateTime.month(.wide).year())).font(.headline)
                Spacer()
                Button { month = c.date(byAdding: .month, value: -1, to: month) ?? month } label: { Image(systemName: "chevron.left") }
                Button { month = .now; cal.today() } label: { Image(systemName: "circle") }.help("Today")
                Button { month = c.date(byAdding: .month, value: 1, to: month) ?? month } label: { Image(systemName: "chevron.right") }
            }
            .buttonStyle(.borderless)
            HStack(spacing: 0) {
                ForEach(Array(weekdays.enumerated()), id: \.offset) { _, s in
                    Text(s).font(.caption2.weight(.medium)).foregroundStyle(.secondary).frame(maxWidth: .infinity)
                }
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 0), count: 7), spacing: Theme.Space.xxs) {
                ForEach(0..<42, id: \.self) { i in
                    let date = c.date(byAdding: .day, value: i, to: gridStart) ?? gridStart
                    let inMonth = c.isDate(date, equalTo: first, toGranularity: .month)
                    let isToday = c.isDateInToday(date)
                    let inRange = date >= range.first && date < rangeEnd
                    Button { cal.anchor = date } label: {
                        VStack(spacing: 0) {
                            Text("\(c.component(.day, from: date))")
                                .font(.callout.weight(isToday ? .bold : .regular).monospacedDigit())
                                .foregroundStyle(isToday ? AnyShapeStyle(Palette.onAccent) : inMonth ? AnyShapeStyle(.primary) : AnyShapeStyle(.tertiary))
                                .frame(width: Theme.Calendar.miniDay, height: Theme.Calendar.miniDay)
                                .background(Circle().fill(isToday ? AnyShapeStyle(.tint) : AnyShapeStyle(.clear)))
                            if let lunar = cal.lunar(date) {
                                Text(lunar).font(.system(size: Theme.Calendar.lunarSize)).foregroundStyle(.secondary).lineLimit(1)
                            }
                            Circle().fill(busy.contains(c.startOfDay(for: date)) ? AnyShapeStyle(.tint) : AnyShapeStyle(.clear))
                                .frame(width: Theme.Calendar.miniDot, height: Theme.Calendar.miniDot)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, Theme.Space.xxs)
                        .background(RoundedRectangle(cornerRadius: Theme.Radius.tile - 4, style: .continuous).fill(inRange ? AnyShapeStyle(.tint.opacity(Theme.Opacity.chip)) : AnyShapeStyle(.clear)))
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    // MARK: Show

    private var show: some View {
        let o = cal.viewOptions
        let all = o.lists.isEmpty && o.tags.isEmpty
        return VStack(alignment: .leading, spacing: Theme.Space.s) {
            CardCaption("Show on the calendar")
            check("All tasks", on: all) { if !all { cal.setViewOptions(o.with(lists: [], tags: [])) } }
            DisclosureGroup("Lists", isExpanded: $listsOpen) {
                VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                    check("Inbox", on: o.lists.contains("inbox")) { toggleList("inbox") }
                    ForEach(tasks.listProjects, id: \.id) { p in
                        check(p.name, on: o.lists.contains(p.id), dot: Color(hex: p.color)) { toggleList(p.id) }
                    }
                }
                .padding(.top, Theme.Space.xs)
            }
            if !tasks.tags.isEmpty {
                DisclosureGroup("Tags", isExpanded: $tagsOpen) {
                    VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                        ForEach(tasks.tags, id: \.id) { t in
                            check("#" + (t.label.isEmpty ? t.name : t.label), on: o.tags.contains(t.name), dot: Color(hex: t.color)) { toggleTag(t.name) }
                        }
                    }
                    .padding(.top, Theme.Space.xs)
                }
            }
            let infos = cal.core.calendars().filter { !$0.source.deleted }
            if !infos.isEmpty {
                DisclosureGroup("Calendars", isExpanded: $calendarsOpen) {
                    VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                        ForEach(infos, id: \.source.id) { info in
                            check(info.source.name, on: !info.hidden, dot: Color(hex: info.source.color)) {
                                cal.core.setCalendarHidden(sourceId: info.source.id, hidden: !info.hidden)
                                _Concurrency.Task { await cal.reload() }
                            }
                        }
                    }
                    .padding(.top, Theme.Space.xs)
                }
            }
        }
    }

    private func toggleList(_ id: String) {
        let o = cal.viewOptions
        cal.setViewOptions(o.with(lists: o.lists.contains(id) ? o.lists.filter { $0 != id } : o.lists + [id]))
    }

    private func toggleTag(_ name: String) {
        let o = cal.viewOptions
        cal.setViewOptions(o.with(tags: o.tags.contains(name) ? o.tags.filter { $0 != name } : o.tags + [name]))
    }

    private func check(_ title: String, on: Bool, dot: Color? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: Theme.Space.s) {
                if let dot { Circle().fill(dot).frame(width: Theme.Calendar.dot, height: Theme.Calendar.dot) }
                Text(title).lineLimit(1)
                Spacer(minLength: Theme.Space.s)
                Image(systemName: on ? "checkmark.square.fill" : "square").foregroundStyle(on ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
            }
            .frame(minHeight: Theme.List.pickerRow - Theme.Space.s)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// View options for the Calendar: colours, item style, what to show, a second time zone.
struct CalendarViewOptionsSheet: View {
    @Environment(CalendarModel.self) private var cal
    @Environment(SubsModel.self) private var subs
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let o = cal.viewOptions
        VStack(alignment: .leading, spacing: 0) {
            Form {
                Section("Colour") {
                    Picker("Tasks", selection: bind(o.colorBy) { o.with(colorBy: $0) }) {
                        Text("By priority").tag("priority")
                        Text("By list").tag("list")
                    }
                    FixedColorRow(title: "Habits", value: o.habitColor) { cal.setViewOptions(o.with(habitColor: $0)) }
                    FixedColorRow(title: "Countdowns", value: o.countdownColor) { cal.setViewOptions(o.with(countdownColor: $0)) }
                }
                Section("Style") {
                    HStack(spacing: Theme.Space.l) {
                        StyleChoice(title: "Classic", modern: false, selected: !o.isModern) { cal.setViewOptions(o.with(itemStyle: "classic")) }
                        StyleChoice(title: "Modern", modern: true, selected: o.isModern) { cal.setViewOptions(o.with(itemStyle: "modern")) }
                    }
                    .frame(maxWidth: .infinity)
                    Toggle("Show item icons", isOn: bind(o.showIcons) { o.with(showIcons: $0) })
                    Toggle("Heatmap in the year view", isOn: bind(o.yearHeatmap) { o.with(yearHeatmap: $0) })
                }
                Section("Show") {
                    Toggle("Completed tasks", isOn: bind(o.showCompleted) { o.with(showCompleted: $0) })
                    Toggle("Checklist items with a date", isOn: bind(o.showChecklist) { o.with(showChecklist: $0) })
                    Toggle("Every cycle of repeating tasks", isOn: bind(o.showRepeats) { o.with(showRepeats: $0) })
                }
                Section {
                    Toggle("Habits", isOn: bind(o.showHabits) { o.with(showHabits: $0) })
                    Toggle("Focus sessions", isOn: bind(o.showFocus) { o.with(showFocus: $0) })
                    Toggle("Countdowns", isOn: bind(o.showCountdowns) { o.with(showCountdowns: $0) })
                    // The same switch as in Settings → Subscriptions.
                    Toggle("Subscriptions", isOn: Binding(get: { subs.prefs.calendar }, set: { subs.set(subs.prefs.with(calendar: $0)) }))
                    Toggle("Lunar dates", isOn: bind(o.showLunar) { o.with(showLunar: $0) })
                }
                Section {
                    Toggle("Second time zone", isOn: Binding(get: { !o.extraZone.isEmpty }, set: { on in
                        cal.setViewOptions(o.with(extraZone: on ? Self.defaultZone : ""))
                    }))
                    if !o.extraZone.isEmpty {
                        Picker("Time zone", selection: bind(o.extraZone) { o.with(extraZone: $0) }) {
                            ForEach(Self.zones, id: \.self) { Text(Self.zoneName($0)).tag($0) }
                        }
                    }
                } footer: {
                    Text("Day and week views show its hours next to yours.").foregroundStyle(.secondary)
                }
            }
            .formStyle(.grouped)
            HStack {
                Spacer()
                Button("Done") { dismiss() }.keyboardShortcut(.defaultAction).controlSize(.large)
            }
            .padding(Theme.Space.l)
        }
        .frame(width: Theme.Size.sheetWidth + Theme.Space.xxl, height: Theme.Calendar.optionsHeight)
        .subsInUse(subs)
    }

    private func bind<T>(_ value: T, _ make: @escaping (T) -> CalendarViewOptions) -> Binding<T> {
        Binding(get: { value }, set: { cal.setViewOptions(make($0)) })
    }

    static let defaultZone = "UTC"
    static let zones: [String] = ["UTC"] + TimeZone.knownTimeZoneIdentifiers.filter { $0.contains("/") }.sorted()

    static func zoneName(_ id: String) -> String {
        guard let z = TimeZone(identifier: id) else { return id }
        let hours = Double(z.secondsFromGMT()) / 3600
        let offset = hours == 0 ? "GMT" : String(format: "GMT%+g", hours)
        return "\(id.replacingOccurrences(of: "_", with: " ")) (\(offset))"
    }
}

/// "Own colour" or one fixed colour for every habit / countdown on the calendar.
private struct FixedColorRow: View {
    let title: String
    let value: String
    let set: (String) -> Void

    var body: some View {
        LabeledContent(title) {
            HStack(spacing: Theme.Space.xs) {
                Button { set("") } label: {
                    Text("Own").font(.caption.weight(.medium))
                        .padding(.horizontal, Theme.Space.s).padding(.vertical, Theme.Space.xxs)
                        .background(value.isEmpty ? AnyShapeStyle(.tint.opacity(0.2)) : AnyShapeStyle(.quaternary), in: Capsule())
                }
                .buttonStyle(.plain)
                .help("Each one keeps its own colour")
                ForEach(Theme.Calendar.fixedColors, id: \.self) { hex in
                    Button { set(hex) } label: {
                        Circle().fill(Color(hex: hex) ?? .themeAccent)
                            .frame(width: Theme.Calendar.swatch, height: Theme.Calendar.swatch)
                            .overlay { if value.caseInsensitiveCompare(hex) == .orderedSame { Circle().strokeBorder(.primary, lineWidth: 2) } }
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

/// A small preview of the Classic or Modern block style.
private struct StyleChoice: View {
    @Environment(\.self) private var env
    let title: String
    let modern: Bool
    let selected: Bool
    let pick: () -> Void

    var body: some View {
        Button(action: pick) {
            VStack(spacing: Theme.Space.s) {
                VStack(spacing: 2) {
                    sample("Task", "9:00 – 10:00", .themeAccent)
                    sample("Event", "10:00 – 11:00", .orange)
                }
                .frame(width: Theme.Calendar.stylePreview)
                Label(title, systemImage: selected ? "checkmark.circle.fill" : "circle")
                    .foregroundStyle(selected ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
            }
            .padding(Theme.Space.s)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func sample(_ name: String, _ time: String, _ color: Color) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(name).font(.caption.weight(.semibold))
            Text(time).font(.caption2).opacity(0.8)
        }
        .foregroundStyle(modern ? AnyShapeStyle(.primary) : AnyShapeStyle(Tone(color, in: env).ink))
        .padding(.horizontal, Theme.Space.s).padding(.vertical, Theme.Space.xs)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(modern ? color.opacity(Theme.Calendar.modernFill) : Tone(color, in: env).fill, in: RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous))
        .overlay(alignment: .leading) { if modern { RoundedRectangle(cornerRadius: 2).fill(color).frame(width: 3) } }
        .clipShape(RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous))
    }
}

/// "HABITS · MON 21": the habits due (or done) on the day the calendar shows; the ring checks in for that day.
private struct DayHabits: View {
    @Environment(CalendarModel.self) private var cal
    @Environment(TasksModel.self) private var tasks
    @State private var rows: [HabitRow] = []

    var body: some View {
        let day = cal.calendar.startOfDay(for: cal.anchor)
        let stamp = HabitsModel.stamp(day, calendar: cal.calendar)
        VStack(alignment: .leading, spacing: Theme.Space.xs) {
            CardCaption("Habits · " + day.formatted(.dateTime.weekday(.abbreviated).day()))
            if rows.isEmpty {
                Text("No habits this day").font(.callout).foregroundStyle(Palette.secondaryText)
            }
            ForEach(rows, id: \.habit.id) { row in
                HStack(spacing: Theme.Space.s) {
                    HabitIcon(habit: row.habit, size: Theme.Calendar.habitIcon)
                    Text(row.habit.name).lineLimit(1)
                    Spacer(minLength: Theme.Space.s)
                    HabitCheck(row: row, size: Theme.Calendar.habitRing) { CheckIns.toggle(tasks.core, habitId: row.habit.id, stamp: stamp) }
                }
                .frame(minHeight: Theme.Card.rowHeight - Theme.Space.xxs)
            }
        }
        .task(id: "\(stamp)|\(tasks.index.map { ObjectIdentifier($0).hashValue } ?? 0)") {
            let core = tasks.core
            let all = await _Concurrency.Task.detached(priority: .userInitiated) { core.habitRowsOn(stamp: stamp) }.value
            rows = all.filter { !$0.archived && ($0.dueToday || $0.doneToday) }
        }
    }
}

/// "NOT SCHEDULED · N": today's tasks without a time and overdue ones, as cards to drag onto the grid.
private struct NotScheduled: View {
    @Environment(TasksModel.self) private var tasks
    @State private var adding = false

    var body: some View {
        let rows = (tasks.today?.overdue ?? []) + (tasks.today?.anyTime ?? [])
        VStack(alignment: .leading, spacing: Theme.Space.xs) {
            CardCaption(text: rows.isEmpty ? "Not scheduled" : "Not scheduled · \(rows.count)") {
                IconButton(symbol: "plus", help: "New task for today") { adding = true }
                    .popover(isPresented: $adding) { TaskComposer(start: .allDay(.now)) { adding = false }.environment(tasks) }
            }
            if rows.isEmpty {
                Text("Every task for today has a time").font(.callout).foregroundStyle(Palette.secondaryText)
            }
            ForEach(rows, id: \.task.id) { row in
                UnscheduledCard(row: row)
            }
            if !rows.isEmpty {
                Text("Drag a task onto the calendar to give it a time").font(.caption).foregroundStyle(Palette.secondaryText)
            }
        }
    }
}

private struct UnscheduledCard: View {
    @Environment(TasksModel.self) private var tasks
    let row: TaskRow
    @State private var showing = false

    var body: some View {
        let task = row.task
        HStack(spacing: Theme.Space.s) {
            Image(systemName: "line.3.horizontal").font(.caption).foregroundStyle(.tertiary)
            RoundedRectangle(cornerRadius: Theme.Detail.swatchRadius, style: .continuous)
                .fill(Color(hex: tasks.projects.first { $0.id == task.projectId }?.color) ?? .themeAccent)
                .frame(width: Theme.Detail.swatch, height: Theme.Detail.swatch)
            Text(task.title.isEmpty ? "Untitled" : task.title).lineLimit(1)
            Spacer(minLength: Theme.Space.xs)
            if let day = tasks.day(of: task) {
                Text(row.overdue ? day.formatted(.dateTime.day().month(.abbreviated)) : "today")
                    .font(.caption)
                    .foregroundStyle(row.overdue ? Palette.overdue : Palette.secondaryText)
            }
        }
        .padding(.horizontal, Theme.Space.s + Theme.Space.xxs)
        .frame(minHeight: Theme.Card.rowHeight)
        .background(.background, in: RoundedRectangle(cornerRadius: Theme.Space.s, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Space.s, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
        .contentShape(Rectangle())
        .onTapGesture { showing = true }
        .popover(isPresented: $showing) { TaskQuickEditor(taskId: task.id).environment(tasks) }
        .draggable(task.id)
        .contextMenu { TaskMenu(task: task) }
        .help("Drag onto the calendar to give it a time")
    }
}
