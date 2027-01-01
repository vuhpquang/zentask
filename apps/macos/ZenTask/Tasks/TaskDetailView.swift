import AppKit
import SwiftUI
@preconcurrency import ZenTaskShared

/// The detail pane for one task. Text edits commit on Return or when the field loses focus; every
/// change goes through the shared TaskActions (offline first, synced).
struct TaskDetailView: View {
    @Environment(TasksModel.self) private var tasks
    let task: ZTask

    @State private var draft = DetailDraft(title: "", notes: "")
    @State private var confirmDelete = false
    @State private var newItem = ""
    @State private var newSubtask = ""
    @State private var newTag = ""
    @State private var editingDate = false
    @State private var editingReminder = false
    @State private var pickingPriority = false
    @State private var pickingList = false
    @State private var addingItem = false
    @State private var addingSubtask = false
    @State private var addingTag = false
    @Environment(\.startFocus) private var startFocus
    /// Shown at once when picked (the synced value follows after the index reloads).
    @State private var pickedPriority: Int32?
    @State private var pickedList: String?
    @FocusState private var focus: Field?

    private enum Field { case title, notes, item, subtask, tag }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Space.l) {
                if task.trashedAt != nil { trashBanner } else { toolbar }
                header
                fields
                checklist
                if !tasks.subtasks(of: task).isEmpty || addingSubtask { subtasksSection }
                notesEditor
                AttachmentsSection(task: task)
                footer
            }
            .padding(.horizontal, Theme.Space.xl)
            .padding(.vertical, Theme.Space.l)
            .frame(maxWidth: Theme.Detail.maxWidth, alignment: .leading)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .onAppear {
            draft = DetailDraft(title: task.title, notes: currentNotes)
        }
        .onChange(of: task.title) { _, _ in follow() }
        .onChange(of: task.priority) { _, _ in pickedPriority = nil }
        .onChange(of: task.projectId) { _, _ in pickedList = nil }
        .onChange(of: currentNotes) { _, _ in follow() }
        .onChange(of: focus) { old, new in
            commit(old)
            if new != .item { addingItem = false }
            if new != .subtask { addingSubtask = false }
            if new != .tag { addingTag = false }
        }
        .onDisappear { commit(.title); commit(.notes) }
        .confirmationDialog("Delete \"\(task.title)\" permanently?", isPresented: $confirmDelete) {
            Button("Delete permanently", role: .destructive) { try? tasks.core.actions.deleteForever(id: task.id) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("The task, its subtasks in Trash and its checklist are deleted on every device. This can't be undone.")
        }
    }

    // MARK: Sections

    private var trashBanner: some View {
        HStack {
            Label("In Trash", systemImage: "trash")
            Spacer()
            Button("Restore") { tasks.core.actions.restore(id: task.id) }
            Button("Delete permanently…", role: .destructive) { confirmDelete = true }
        }
        .controlSize(.large)
        .padding(Theme.Detail.cardPadding)
        .background(Color.orange.opacity(Theme.Opacity.chipFill), in: RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous))
    }

    /// Icons only: Focus, Move to list, Delete, then "…" for the rest.
    private var toolbar: some View {
        HStack(spacing: Theme.Space.xs) {
            Spacer()
            if task.status == 0 {
                IconButton(symbol: "timer", help: "Start focus") { startFocus(task.id) }
            }
            IconButton(symbol: "folder", help: "Move to list") { pickingList = true }
                .popover(isPresented: $pickingList) { listPicker }
            IconButton(symbol: "trash", help: "Move to Trash", tint: Palette.high) { tasks.core.actions.trash(id: task.id) }
            TaskMoreMenu(task: task) { addingSubtask = true; focus = .subtask }
        }
        .padding(.bottom, -Theme.Space.s)
    }

    private var header: some View {
        HStack(alignment: .firstTextBaseline, spacing: Theme.Space.m) {
            CheckButton(task: task) { tasks.toggleComplete(task) }
                .font(.title2)
            TextField("Title", text: $draft.title, axis: .vertical)
                .font(.title2.weight(.semibold))
                .textFieldStyle(.plain)
                .focused($focus, equals: .title)
                .onSubmit { commit(.title) }
            if task.pinnedAt != nil { Image(systemName: "pin.fill").foregroundStyle(Theme.Habits.gold).help("Pinned") }
        }
    }

    /// Date, reminder, repeat, list, priority, tags and place: one icon + value row each; a click edits.
    private var fields: some View {
        VStack(alignment: .leading, spacing: Theme.Space.xxs) {
            Button { editingDate = true } label: {
                DetailRowLabel(symbol: "calendar", text: dateLabel, tint: dateTint, placeholder: tasks.day(of: task) == nil)
            }
            .buttonStyle(.plain)
            .popover(isPresented: $editingDate, arrowEdge: .bottom) { DueEditor(task: task) }

            Button { editingReminder = true } label: {
                DetailRowLabel(symbol: "bell", text: reminderText ?? "No reminder", placeholder: reminderText == nil)
            }
            .buttonStyle(.plain)
            .sheet(isPresented: $editingReminder) {
                RemindRuleEditor(rule: ReminderRule.companion.of(t: task), subtitle: task.title + (tasks.day(of: task) == nil ? "" : ", " + dateLabel),
                                 subject: .task(day: tasks.day(of: task) != nil, time: (task.dueDate ?? task.startDate) != nil && !task.isAllDay), core: tasks.core) {
                    tasks.core.habits.setTaskRule(id: task.id, rule: $0)
                }
            }

            Button { editingDate = true } label: {
                DetailRowLabel(symbol: "repeat", text: task.repeatRule.map { tasks.core.describeRepeat(rule: $0) } ?? "Does not repeat", placeholder: task.repeatRule == nil)
            }
            .buttonStyle(.plain)

            if let choices = StartReminding(task: task, hasReminder: reminderText != nil) { StartRemindingRow(task: task, choices: choices) }

            Button { pickingList = true } label: {
                DetailRowLabel(symbol: nil, swatch: listTint, text: tasks.projectName(pickedList ?? task.projectId))
            }
            .buttonStyle(.plain)

            Button { pickingPriority = true } label: {
                let p = pickedPriority ?? task.priority
                DetailRowLabel(symbol: p > 0 ? "flag.fill" : "flag", text: PriorityOption.title(p), tint: p > 0 ? Theme.PriorityColor.color(p) : nil, placeholder: p == 0,
                               iconTint: p > 0 ? Theme.PriorityColor.color(p) : nil)
            }
            .buttonStyle(.plain)
            .popover(isPresented: $pickingPriority) {
                PickerList(items: PriorityOption.all.map { ($0.title, "flag.fill", Theme.PriorityColor.color($0.value), $0.value == (pickedPriority ?? task.priority)) }) { i in
                    pickedPriority = PriorityOption.all[i].value
                    pickingPriority = false
                    tasks.core.actions.setPriority(id: task.id, priority: PriorityOption.all[i].value)
                }
            }

            tagsRow
            // A rule holds the place too.
            if task.remindWhen == nil { LocationChip(task: task) }
        }
    }

    private var reminderText: String? {
        if task.remindWhen != nil {
            let rule = ReminderRule.companion.of(t: task)
            return rule.isEmpty ? nil : RuleText.shared.short(rule: rule, names: tasks.core.habits.ruleNames())
        }
        return task.reminders.isEmpty ? nil : task.reminders.map(ReminderText.describe).joined(separator: ", ")
    }

    private var listPicker: some View {
        let targets = [("inbox", "Inbox", Color.themeAccent)] + tasks.listProjects.map { ($0.id, $0.name, Color(hex: $0.color) ?? .themeAccent) }
        return PickerList(items: targets.map { ($0.1, "list.bullet", $0.2, $0.0 == (pickedList ?? task.projectId)) }) { i in
            pickedList = targets[i].0
            pickingList = false
            tasks.core.actions.move(id: task.id, projectId: targets[i].0)
        }
    }

    private var tagsRow: some View {
        HStack(spacing: Theme.Space.s) {
            Image(systemName: "tag")
                .foregroundStyle(Palette.secondaryText)
                .frame(width: Theme.Detail.rowIcon)
            ForEach(task.tags, id: \.self) { tag in
                Button {
                    tasks.core.actions.setTags(id: task.id, tags: task.tags.filter { $0 != tag })
                } label: {
                    TagPill(name: tag, color: tasks.tagColor(tag)).font(.callout)
                }
                .buttonStyle(.plain)
                .help("Remove tag")
            }
            if addingTag || focus == .tag {
                TextField("Tag", text: $newTag)
                    .textFieldStyle(.plain)
                    .frame(width: Theme.Size.tagField)
                    .focused($focus, equals: .tag)
                    .onSubmit { commit(.tag); addingTag = false }
            } else {
                IconButton(symbol: "plus", help: "Add tag") { addingTag = true; focus = .tag }
            }
        }
        .frame(minHeight: Theme.Detail.rowHeight)
    }

    private var dateTint: Color? {
        guard tasks.day(of: task) != nil else { return nil }
        if let day = tasks.day(of: task), !task.isDone, day < Calendar.current.startOfDay(for: .now) { return Palette.overdue }
        return .primary
    }

    private var listTint: Color {
        Color(hex: tasks.projects.first { $0.id == task.projectId }?.color) ?? .themeAccent
    }

    private func card<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        content()
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(Theme.Detail.cardPadding)
            .background(.quaternary.opacity(Theme.Opacity.card), in: RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous))
    }

    private var notesEditor: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption("Notes")
            notesBody
                .padding(Theme.Space.m)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Palette.selectedRow.opacity(Theme.Opacity.field), in: RoundedRectangle(cornerRadius: Theme.Space.s, style: .continuous))
        }
    }

    @ViewBuilder
    private var notesBody: some View {
        Group {
            if focus != .notes && MarkdownLite.shared.hasMarkdown(text: draft.notes) {
                // Markdown shown formatted; a click edits the text, a to-do box ticks in place.
                MarkdownNotes(text: draft.notes, toggle: { i in
                    draft.notes = MarkdownLite.shared.toggleTodo(text: draft.notes, index: Int32(i))
                    commit(.notes)
                })
                .contentShape(Rectangle())
                .onTapGesture { focus = .notes }
                .help("Click to edit")
            } else {
                // A text editor, not a TextField: Return makes a new line (a TextField ends editing on Return).
                TextEditor(text: $draft.notes)
                    .font(.body)
                    .scrollContentBackground(.hidden)
                    .scrollDisabled(true)
                    .frame(minHeight: Theme.Detail.notesMinHeight)
                    .focused($focus, equals: .notes)
                    .overlay(alignment: .topLeading) {
                        if draft.notes.isEmpty {
                            Text("Write notes… (Markdown works: **bold**, - lists, - [ ] to-dos)")
                                .foregroundStyle(.tertiary)
                                .padding(.leading, Theme.Space.xxs)
                                .allowsHitTesting(false)
                        }
                    }
            }
        }
    }

    /// Steps (the checklist): "STEPS · 1/2" with a "+" icon; the field shows only while adding.
    private var checklist: some View {
        let items = tasks.items(of: task)
        let done = items.filter { $0.status != 0 }.count
        return VStack(alignment: .leading, spacing: Theme.Space.xs) {
            CardCaption(text: items.isEmpty ? "Steps" : "Steps · \(done)/\(items.count)") {
                IconButton(symbol: "plus", help: "Add a step") { addingItem = true; focus = .item }
            }
            ForEach(items, id: \.id) { item in
                HStack(spacing: Theme.Space.s) {
                    Button { tasks.core.actions.toggleItem(itemId: item.id) } label: {
                        Image(systemName: item.status == 0 ? "circle" : "checkmark.circle.fill")
                            .font(.body)
                            .foregroundStyle(item.status == 0 ? AnyShapeStyle(Palette.secondaryText) : AnyShapeStyle(Palette.done))
                    }
                    .buttonStyle(.plain)
                    Text(item.title)
                        .strikethrough(item.status != 0)
                        .foregroundStyle(item.status == 0 ? AnyShapeStyle(.primary) : AnyShapeStyle(Palette.secondaryText))
                    Spacer()
                    Button { tasks.core.actions.deleteItem(itemId: item.id) } label: { Image(systemName: "xmark") }
                        .buttonStyle(.borderless)
                        .foregroundStyle(.tertiary)
                        .help("Delete step")
                }
                .padding(.vertical, Theme.Space.xxs)
            }
            if addingItem || focus == .item {
                HStack(spacing: Theme.Space.s) {
                    Image(systemName: "circle").foregroundStyle(.tertiary)
                    TextField("New step", text: $newItem)
                        .textFieldStyle(.plain)
                        .focused($focus, equals: .item)
                        .onSubmit { commit(.item); focus = .item }
                }
                .padding(.vertical, Theme.Space.xxs)
            }
        }
    }

    private var subtasksSection: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            let subs = tasks.subtasks(of: task)
            CardCaption(text: "Subtasks") {
                if task.parentId == nil { IconButton(symbol: "plus", help: "Add subtask") { addingSubtask = true; focus = .subtask } }
            }
            ForEach(subs, id: \.id) { sub in
                HStack(spacing: Theme.Space.m) {
                    CheckButton(task: sub) { tasks.toggleComplete(sub) }
                    Text(sub.title).strikethrough(sub.isDone).foregroundStyle(sub.isDone ? .secondary : .primary)
                    Spacer()
                }
                .padding(.vertical, Theme.Space.xxs)
                .contentShape(Rectangle())
                .onTapGesture { if tasks.todaySelection == task.id { tasks.todaySelection = sub.id } else { tasks.selection = sub.id } }
            }
            if task.parentId == nil, addingSubtask || focus == .subtask {
                HStack(spacing: Theme.Space.m) {
                    Image(systemName: "circle").foregroundStyle(.tertiary)
                    TextField("New subtask", text: $newSubtask)
                        .textFieldStyle(.plain)
                        .focused($focus, equals: .subtask)
                        .onSubmit { commit(.subtask); focus = .subtask }
                }
            }
        }
    }

    private var footer: some View {
        VStack(alignment: .leading, spacing: Theme.Space.xxs) {
            if task.createdAt > 0 {
                Text("Created " + Date(timeIntervalSince1970: Double(task.createdAt) / 1000).formatted(date: .abbreviated, time: .shortened))
            }
            if let done = task.completedAt {
                Text("Completed " + Date(timeIntervalSince1970: Double(done.int64Value) / 1000).formatted(date: .abbreviated, time: .shortened))
            }
        }
        .font(.caption)
        .foregroundStyle(.tertiary)
    }

    private var currentNotes: String { task.content.isEmpty ? task.desc : task.content }

    private func follow() {
        let editing: DetailDraft.Field? = switch focus { case .title: .title; case .notes: .notes; default: nil }
        draft.follow(title: task.title, notes: currentNotes, editing: editing)
    }

    /// "Today, 14:00 – 15:00", "Tomorrow", "12 Dec, 09:00".
    private var dateLabel: String {
        guard let day = tasks.day(of: task) else { return "Add a date" }
        var text = DateText.short(day: day, task: task)
        if !task.isAllDay, task.startDate != nil, let end = task.dueDate, end.int64Value > (task.startDate?.int64Value ?? 0) {
            text += " – " + Clock.time(end.int64Value)
        }
        return text.replacingOccurrences(of: "Today ", with: "Today, ").replacingOccurrences(of: "Tomorrow ", with: "Tomorrow, ")
    }

    // MARK: Commit

    private func commit(_ field: Field?) {
        let actions = tasks.core.actions
        switch field {
        case .title:
            if let t = draft.titleToSave(current: task.title) { actions.rename(id: task.id, title: t) }
            draft.saved(.title)
        case .notes:
            if let n = draft.notesToSave(current: currentNotes) { actions.setContent(id: task.id, content: n) }
            draft.saved(.notes)
        case .item:
            let t = newItem.trimmingCharacters(in: .whitespaces)
            if !t.isEmpty { _ = actions.addItem(taskId: task.id, title: t); newItem = "" }
        case .subtask:
            let t = newSubtask.trimmingCharacters(in: .whitespaces)
            if !t.isEmpty { _ = try? actions.addSubtask(parentId: task.id, title: t); newSubtask = "" }
        case .tag:
            let t = newTag.trimmingCharacters(in: .whitespaces)
            if !t.isEmpty { actions.setTags(id: task.id, tags: task.tags + [t]); newTag = "" }
        case nil:
            break
        }
    }
}

/// "Start reminding" of a weekly or monthly task (`Task.remindFrom`): every day from there on until it is done. Nil when there is no cycle to
/// start in or nothing that reminds.
struct StartReminding {
    /// 1–7 = Monday to Sunday (weekly); 1–31 = a day of the month, 101–107 = the month's first Monday to Sunday (monthly).
    let monthly: Bool
    let value: Int32?

    init?(task: ZTask, hasReminder: Bool) {
        let rule = task.repeatRule ?? ""
        monthly = rule.contains("FREQ=MONTHLY")
        guard hasReminder, task.startDate != nil || task.dueDate != nil, monthly || rule.contains("FREQ=WEEKLY") else { return nil }
        let fits = monthly ? Array(1...31) + Self.firstWeekdays : Self.weekdays
        // A value meant for the other cycle (day 20 on a weekly task) means nothing: shown as unset.
        value = task.remindFrom.map(\.int32Value).flatMap { fits.contains($0) ? $0 : nil }
    }

    static let weekdays = Array(Int32(1)...7)
    static let firstWeekdays = weekdays.map { Habit.companion.REMIND_FIRST_WEEKDAY + $0 }

    static func weekday(_ value: Int32) -> String { Calendar.current.weekdaySymbols[Int(value % 100) % 7] }

    var title: String {
        guard let value else { return "Start reminding: only on the day" }
        if !monthly { return "Remind from \(Self.weekday(value))" }
        return value > 31 ? "Remind from the first \(Self.weekday(value))" : "Remind from day \(value)"
    }
}

struct StartRemindingRow: View {
    @Environment(TasksModel.self) private var tasks
    let task: ZTask
    let choices: StartReminding

    var body: some View {
        Menu {
            picker { Text("Only on the day").tag(Int32?.none) }
            Divider()
            if choices.monthly {
                Menu("From the first") { picker { days(StartReminding.firstWeekdays, StartReminding.weekday) } }
                Menu("From day") { picker { days(Array(1...31)) { "\($0)" } } }
            } else {
                picker { days(StartReminding.weekdays) { "From " + StartReminding.weekday($0) } }
            }
        } label: {
            DetailRowLabel(symbol: "calendar.badge.clock", text: choices.title, placeholder: choices.value == nil)
        }
        .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
    }

    private func picker<Choices: View>(@ViewBuilder _ content: () -> Choices) -> some View {
        Picker("Start reminding", selection: Binding(get: { choices.value }, set: { day in
            tasks.core.actions.setRemindFrom(id: task.id, day: day.map { KotlinInt(value: $0) })
        }), content: content)
        .pickerStyle(.inline).labelsHidden()
    }

    private func days(_ values: [Int32], _ name: @escaping (Int32) -> String) -> some View {
        ForEach(values, id: \.self) { Text(name($0)).tag(Int32?.some($0)) }
    }
}

/// Date popover: quick picks (today, tomorrow, next week, tonight), a month, an optional time, reminders,
/// repeat, then Clear or OK.
struct DueEditor: View {
    @Environment(TasksModel.self) private var tasks
    @Environment(\.dismiss) private var dismiss
    let task: ZTask
    /// Closes the popover when SwiftUI's `dismiss` can't (`DateMenuPopover`).
    var close: (() -> Void)?
    /// Height of the scrolling fields: less when the popover has little room on the screen.
    var scrollHeight: CGFloat = Theme.Detail.datePopoverMaxHeight
    @State private var date = Date()
    @State private var hasTime = false
    @State private var reminders: [String] = []
    @State private var rule: String?
    /// A repeat chosen from the menu: rebuilt from the date on save, so moving the date moves the weekday too.
    @State private var preset: Int?
    @State private var original: (date: Date, hasTime: Bool)?
    /// Date (one moment or day) or Duration (start and end), like TickTick's two tabs.
    @State private var durationTab = false
    @State private var rangeStart = Date()
    @State private var rangeEnd = Date().addingTimeInterval(3600)

    private var cal: Calendar { Calendar.current }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            ScrollView(.vertical) {
                VStack(alignment: .leading, spacing: Theme.Space.m) {
                    Picker("Kind", selection: $durationTab) {
                        Text("Date").tag(false)
                        Text("Duration").tag(true)
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    if durationTab { durationEditor } else { dateEditor }
                }
            }
            .scrollIndicators(.automatic)
            .frame(maxHeight: scrollHeight)
            HStack {
                Button("Clear") {
                    tasks.core.actions.setDue(id: task.id, due: nil, allDay: false)
                    tasks.core.actions.setReminders(id: task.id, triggers: [])
                    tasks.core.actions.setRepeat(id: task.id, rule: nil, from: nil)
                    done()
                }
                .frame(maxWidth: .infinity)
                Button("OK") { durationTab ? saveRange() : save(); done() }
                    .keyboardShortcut(.defaultAction)
                    .buttonStyle(.borderedProminent)
                    .frame(maxWidth: .infinity)
            }
            .controlSize(.large)
        }
        .padding(Theme.Space.l)
        .frame(width: Theme.Detail.datePopoverWidth)
        .onAppear(perform: load)
    }

    private func done() {
        if let close { close() } else { dismiss() }
    }

    /// Start and end, all day or with times.
    private var durationEditor: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            Toggle("All day", isOn: Binding(get: { !hasTime }, set: { hasTime = !$0 }))
            DatePicker("Start", selection: $rangeStart, displayedComponents: hasTime ? [.date, .hourAndMinute] : [.date])
                .onChange(of: rangeStart) { old, new in
                    // Keep the length when the start moves.
                    rangeEnd = rangeEnd.addingTimeInterval(new.timeIntervalSince(old))
                }
            DatePicker("End", selection: $rangeEnd, in: rangeStart..., displayedComponents: hasTime ? [.date, .hourAndMinute] : [.date])
            Text(lengthText).font(.caption).foregroundStyle(.secondary)
        }
    }

    private var lengthText: String {
        let f = DateComponentsFormatter()
        f.allowedUnits = hasTime ? [.day, .hour, .minute] : [.day]
        f.unitsStyle = .full
        let seconds = hasTime ? rangeEnd.timeIntervalSince(rangeStart) : rangeEnd.timeIntervalSince(rangeStart) + 86_400
        return f.string(from: max(0, seconds)) ?? ""
    }

    private func saveRange() {
        let actions = tasks.core.actions
        if hasTime {
            actions.setSpan(id: task.id, start: Int64(rangeStart.timeIntervalSince1970 * 1000), end: Int64(rangeEnd.timeIntervalSince1970 * 1000))
        } else {
            actions.setAllDaySpan(id: task.id, startDay: Int64(cal.startOfDay(for: rangeStart).timeIntervalSince1970 * 1000),
                                  lastDay: Int64(cal.startOfDay(for: rangeEnd).timeIntervalSince1970 * 1000))
        }
        if reminders != task.reminders { actions.setReminders(id: task.id, triggers: reminders) }
        let finalRule = preset.flatMap { repeatChoices.indices.contains($0) ? repeatChoices[$0].0 : nil } ?? rule
        if finalRule != task.repeatRule { actions.setRepeat(id: task.id, rule: finalRule, from: task.repeatFrom ?? "due") }
    }

    private var dateEditor: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            HStack(spacing: Theme.Space.s) {
                quick("sun.max", "Today") { set(day: 0) }
                quick("sunrise", "Tomorrow") { set(day: 1) }
                quick("calendar.badge.plus", "Next Monday") { set(day: daysToNextMonday) }
                quick("moon.stars", "Tonight at 20:00") { set(day: 0, hour: 20) }
            }
            MonthPicker(selection: $date)
            Divider()
            HStack {
                Label("Time", systemImage: "clock")
                Spacer()
                if hasTime {
                    DatePicker("Time", selection: $date, displayedComponents: [.hourAndMinute]).labelsHidden().fixedSize()
                }
                Toggle("Time", isOn: $hasTime).labelsHidden().toggleStyle(.switch).controlSize(.small)
                    .onChange(of: hasTime) { _, timed in
                        // Keep reminders meaning the same thing (on time ↔ 9:00 on the day…); drop ones that can't.
                        reminders = ReminderPresets.shared.convert(triggers: reminders, toAllDay: !timed)
                    }
            }
            row("Reminder", symbol: "bell", value: reminders.isEmpty ? "None" : reminders.map(ReminderText.describe).joined(separator: ", ")) {
                Button("None") { reminders = [] }
                Divider()
                let presets = (hasTime ? ReminderPresets.shared.timed : ReminderPresets.shared.allDay).map { ($0.first as String? ?? "", $0.second as String? ?? "") }
                // Existing reminders that aren't presets stay listed so they can be turned off.
                let others = reminders.filter { r in !presets.contains { $0.0 == r } }.map { ($0, ReminderText.describe($0)) }
                ForEach(presets + others, id: \.0) { trigger, title in
                    Toggle(title, isOn: Binding(get: { reminders.contains(trigger) }, set: { on in
                        if on { reminders.append(trigger) } else { reminders.removeAll { $0 == trigger } }
                    }))
                }
            }
            row("Repeat", symbol: "repeat", value: repeatTitle) {
                Button("None") { rule = nil; preset = nil }
                Divider()
                ForEach(Array(repeatChoices.enumerated()), id: \.offset) { i, choice in
                    Button { preset = i; rule = choice.0 } label: { if preset == i { Label(choice.1, systemImage: "checkmark") } else { Text(choice.1) } }
                }
            }
        }
    }

    private func load() {
            if let ms = task.startDate ?? task.dueDate { date = Date(timeIntervalSince1970: Double(ms.int64Value) / 1000) }
            hasTime = !task.isAllDay && (task.dueDate != nil || task.startDate != nil)
            reminders = task.reminders
            rule = task.repeatRule
            preset = repeatChoices.firstIndex { $0.0 == task.repeatRule }
            original = (date, hasTime)
        if let start = task.startDate, let due = task.dueDate, due.int64Value > start.int64Value {
            durationTab = true
            rangeStart = Date(timeIntervalSince1970: Double(start.int64Value) / 1000)
            rangeEnd = Date(timeIntervalSince1970: Double(due.int64Value) / 1000)
            // All-day ranges are stored up to the midnight after the last day; show the last day.
            if task.isAllDay { rangeEnd = cal.date(byAdding: .day, value: -1, to: rangeEnd) ?? rangeEnd }
        } else {
            rangeStart = date
            rangeEnd = hasTime ? date.addingTimeInterval(3600) : date
        }
    }

    private var repeatTitle: String {
        if let preset, repeatChoices.indices.contains(preset) { return repeatChoices[preset].1 }
        return rule.map { tasks.core.describeRepeat(rule: $0) } ?? "None"
    }

    private var daysToNextMonday: Int {
        let weekday = cal.component(.weekday, from: .now) // 1 = Sunday
        return (9 - weekday) % 7 == 0 ? 7 : (9 - weekday) % 7
    }

    private func set(day offset: Int, hour: Int? = nil) {
        let base = cal.date(byAdding: .day, value: offset, to: cal.startOfDay(for: .now)) ?? .now
        if let hour {
            let evening = cal.date(bySettingHour: hour, minute: 0, second: 0, of: base) ?? base
            // "Tonight" after 20:00 means the next full hour, never a time already past.
            date = evening > .now ? evening : (cal.nextDate(after: .now, matching: DateComponents(minute: 0), matchingPolicy: .nextTime) ?? evening)
            hasTime = true
        } else {
            date = hasTime ? (cal.date(bySettingHour: cal.component(.hour, from: date), minute: cal.component(.minute, from: date), second: 0, of: base) ?? base) : base
        }
    }

    private func quick(_ symbol: String, _ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.title3).frame(maxWidth: .infinity, minHeight: Theme.Detail.chipHeight)
        }
        .buttonStyle(.bordered)
        .help(title)
        .accessibilityLabel(title)
    }

    private func row<M: View>(_ title: String, symbol: String, value: String, @ViewBuilder menu: () -> M) -> some View {
        HStack {
            Label(title, systemImage: symbol)
            Spacer()
            Menu { menu() } label: { Text(value).lineLimit(1) }
                .menuStyle(.borderlessButton)
                .fixedSize()
        }
    }

    private var repeatChoices: [(String, String)] {
        let codes = ["SU", "MO", "TU", "WE", "TH", "FR", "SA"]
        let wd = cal.component(.weekday, from: date)
        let weekday = date.formatted(.dateTime.weekday(.wide))
        let day = cal.component(.day, from: date)
        return [
            ("RRULE:FREQ=DAILY;INTERVAL=1", "Daily"),
            ("RRULE:FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,TU,WE,TH,FR", "Every weekday (Mon–Fri)"),
            ("RRULE:FREQ=WEEKLY;INTERVAL=1;BYDAY=\(codes[wd - 1])", "Weekly on \(weekday)"),
            ("RRULE:FREQ=MONTHLY;INTERVAL=1;BYMONTHDAY=\(day)", "Monthly on day \(day)"),
            ("RRULE:FREQ=YEARLY;INTERVAL=1", "Yearly on \(date.formatted(.dateTime.day().month(.wide)))"),
        ]
    }

    private func save() {
        let value = hasTime ? date : cal.startOfDay(for: date)
        let actions = tasks.core.actions
        let hadDate = task.startDate != nil || task.dueDate != nil
        // Only touch the date when it changed: setDue clears a start–end range.
        if !hadDate || original.map({ $0.date != date || $0.hasTime != hasTime }) ?? true {
            actions.setDue(id: task.id, due: KotlinLong(value: Int64(value.timeIntervalSince1970 * 1000)), allDay: !hasTime)
        }
        if reminders != task.reminders { actions.setReminders(id: task.id, triggers: reminders) }
        let finalRule = preset.flatMap { repeatChoices.indices.contains($0) ? repeatChoices[$0].0 : nil } ?? rule
        if finalRule != task.repeatRule { actions.setRepeat(id: task.id, rule: finalRule, from: task.repeatFrom ?? "due") }
    }
}

/// "…" in the task detail: the actions TickTick keeps there.
struct TaskMoreMenu: View {
    @Environment(TasksModel.self) private var tasks
    @Environment(\.startFocus) private var startFocus
    let task: ZTask
    let addSubtask: () -> Void

    var body: some View {
        Menu {
            if task.parentId == nil { Button("Add subtask", systemImage: "list.bullet.indent", action: addSubtask) }
            if task.pinnedAt == nil {
                Button("Pin", systemImage: "pin") { tasks.core.actions.pin(id: task.id) }
            } else {
                Button("Unpin", systemImage: "pin.slash") { tasks.core.actions.unpin(id: task.id) }
            }
            if task.status == 0 { Button("Won't do", systemImage: "xmark.circle") { tasks.core.actions.wontDo(id: task.id) } }
            Divider()
            Button("Duplicate", systemImage: "plus.square.on.square") { tasks.selection = tasks.core.actions.duplicate(id: task.id).id }
            Button("Copy link", systemImage: "link") {
                NSPasteboard.general.clearContents()
                NSPasteboard.general.setString("zentask://task/\(task.id)", forType: .string)
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: Theme.IconButton.icon))
                .foregroundStyle(Palette.secondaryText)
                .frame(width: Theme.IconButton.size, height: Theme.IconButton.size)
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
        .help("More")
    }
}

enum ReminderText {
    /// `TRIGGER:-PT15M` → "15 min before"; `TRIGGER:PT0S` → "On time".
    static func describe(_ trigger: String) -> String {
        if let preset = ReminderPresets.shared.title(trigger: trigger) { return preset }
        let t = trigger.replacingOccurrences(of: "TRIGGER:", with: "")
        if t == "PT0S" || t == "P0D" { return "On time" }
        let before = t.hasPrefix("-")
        var parts: [String] = []
        let scanner = t.replacingOccurrences(of: "-", with: "")
        let units: [(Character, String)] = [("W", "w"), ("D", "d"), ("H", "h"), ("M", "min")]
        var number = ""
        var inTime = false
        for c in scanner {
            if c == "P" { continue }
            if c == "T" { inTime = true; continue }
            if c.isNumber { number.append(c); continue }
            if c == "S" { number = ""; continue }
            if let unit = units.first(where: { $0.0 == c }) {
                let label = (c == "M" && !inTime) ? "mo" : unit.1
                if let n = Int(number), n > 0 { parts.append("\(n) \(label)") }
                number = ""
            }
        }
        if parts.isEmpty { return "On time" }
        return parts.joined(separator: " ") + (before ? " before" : " after")
    }
}

/// A rounded, tinted property chip (date, priority, list, tag).
struct Chip: View {
    let text: String
    let symbol: String?
    let tint: Color
    let filled: Bool

    var body: some View {
        HStack(spacing: Theme.Space.xs) {
            if let symbol { Image(systemName: symbol).foregroundStyle(tint) }
            Text(text).foregroundStyle(filled ? .primary : .secondary).lineLimit(1)
        }
        .font(.callout.weight(.medium))
        .padding(.horizontal, Theme.Space.m)
        .frame(height: Theme.Detail.chipHeight)
        .background(filled ? AnyShapeStyle(tint.opacity(Theme.Opacity.chipFill)) : AnyShapeStyle(.clear), in: Capsule())
        .overlay(Capsule().strokeBorder(filled ? AnyShapeStyle(.clear) : AnyShapeStyle(.quaternary)))
        .contentShape(Capsule())
    }
}

/// A popover list of choices with large rows (priority, list).
struct PickerList: View {
    let items: [(title: String, symbol: String, tint: Color, selected: Bool)]
    let choose: (Int) -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                ForEach(Array(items.enumerated()), id: \.offset) { i, item in
                    Button { choose(i) } label: {
                        HStack(spacing: Theme.Space.m) {
                            Image(systemName: item.symbol).foregroundStyle(item.tint).frame(width: Theme.Space.l)
                            Text(item.title).lineLimit(1)
                            Spacer()
                            if item.selected { Image(systemName: "checkmark").foregroundStyle(.tint) }
                        }
                        .padding(.horizontal, Theme.Space.m)
                        .frame(height: Theme.Size.minRow)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(Theme.Space.s)
        }
        .frame(width: Theme.Size.pickerWidth)
        .frame(maxHeight: Theme.Size.pickerMaxHeight)
    }
}

/// One row of the task detail: an icon (or a list's colour square) and its value; a placeholder reads secondary.
struct DetailRowLabel: View {
    var symbol: String?
    var swatch: Color? = nil
    let text: String
    var tint: Color? = nil
    var placeholder = false
    var iconTint: Color? = nil
    @State private var hover = false

    var body: some View {
        HStack(spacing: Theme.Space.s) {
            Group {
                if let swatch {
                    RoundedRectangle(cornerRadius: Theme.Detail.swatchRadius, style: .continuous).fill(swatch)
                        .frame(width: Theme.Detail.swatch, height: Theme.Detail.swatch)
                } else if let symbol {
                    Image(systemName: symbol).foregroundStyle(iconTint ?? Palette.secondaryText)
                }
            }
            .frame(width: Theme.Detail.rowIcon)
            Text(text)
                .foregroundStyle(placeholder ? AnyShapeStyle(Palette.secondaryText) : AnyShapeStyle(tint ?? .primary))
                .fontWeight(tint != nil && !placeholder && symbol?.hasPrefix("flag") == true ? .semibold : .regular)
                .lineLimit(2)
            Spacer(minLength: 0)
        }
        .frame(minHeight: Theme.Detail.rowHeight)
        .padding(.horizontal, Theme.Space.xs)
        .background(hover ? Palette.selectedRow : .clear, in: RoundedRectangle(cornerRadius: Theme.Space.s - 2, style: .continuous))
        .padding(.horizontal, -Theme.Space.xs)
        .contentShape(Rectangle())
        .onHover { hover = $0 }
    }
}
