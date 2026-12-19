import SwiftUI
@preconcurrency import ZenTaskShared

/// The Habits area (rail ⌘3): the week's progress rings, habits by section as cards (or rows), and the
/// selected habit's check-in, stats and month map on the right.
struct HabitsView: View {
    @Environment(HabitsModel.self) private var habits
    @Environment(TasksModel.self) private var tasks

    var body: some View {
        HStack(spacing: 0) {
            HabitBoardPane()
                .frame(minWidth: Theme.Habits.listMin, maxWidth: .infinity)
            Divider()
            Group {
                if let row = habits.selected {
                    HabitDetail(row: row)
                } else {
                    ContentUnavailableView {
                        Label("No habit selected", systemImage: "target")
                    } description: {
                        Text("Pick a habit, or create one to start a streak")
                    } actions: {
                        Button("New habit") { habits.sheet = .new }.buttonStyle(.borderedProminent)
                    }
                }
            }
            .frame(width: Theme.Habits.detailWidth)
        }
        .onAppear { habits.start(); habits.setVisible(true) }
        .onDisappear { habits.setVisible(false) }
        .sheet(item: Binding(get: { habits.sheet }, set: { habits.sheet = $0 })) { sheet in
            HabitEditor(editing: sheet, tasks: tasks).environment(habits)
        }
        .confirmationDialog(
            "Delete the habit \"\(habits.confirmDelete?.name ?? "")\"?",
            isPresented: Binding(get: { habits.confirmDelete != nil }, set: { if !$0 { habits.confirmDelete = nil } })
        ) {
            Button("Delete", role: .destructive) {
                if let h = habits.confirmDelete { habits.delete(h) }
                habits.confirmDelete = nil
            }
            Button("Cancel", role: .cancel) { habits.confirmDelete = nil }
        } message: {
            Text("The habit and all its check-ins are deleted on every device. Archive it instead to keep its history.")
        }
    }
}

// MARK: - Board

private struct HabitBoardPane: View {
    @Environment(HabitsModel.self) private var habits
    /// Cards (the old look) or rows (the default since the revamp).
    @AppStorage("habits.cards") private var grid = false

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: Theme.Card.sectionGap) {
                AreaHeader(title: "Habits", subtitle: subtitle) {
                    IconButton(symbol: grid ? "list.bullet" : "square.grid.2x2", help: grid ? "Show as rows" : "Show as cards") { grid.toggle() }
                    AddButton(help: "New habit") { habits.sheet = .new }
                }
                ForEach(habits.groups, id: \.key) { group in
                    VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
                        Button { habits.toggleFold(group.key) } label: {
                            CardCaption(text: group.title ?? "Habits") {
                                if habits.isFolded(group.key) {
                                    Text("\(group.rows.count)").font(.caption).foregroundStyle(Palette.secondaryText)
                                } else if !grid {
                                    DayInitials()
                                }
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .help(habits.isFolded(group.key) ? "Show" : "Hide")
                        if !habits.isFolded(group.key) {
                            if grid {
                                LazyVGrid(columns: [GridItem(.adaptive(minimum: Theme.Habits.cardMin), spacing: Theme.Space.m)], spacing: Theme.Space.m) {
                                    ForEach(group.rows, id: \.habit.id) { HabitCard(row: $0) }
                                }
                            } else {
                                CardBox(padding: 0) {
                                    ForEach(group.rows, id: \.habit.id) { HabitRowView(row: $0) }
                                }
                            }
                        }
                    }
                }
                if !habits.archived.isEmpty {
                    VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
                        Button { habits.showArchived.toggle() } label: {
                            CardCaption(text: "Archived") {
                                Image(systemName: habits.showArchived ? "chevron.down" : "chevron.right").font(.caption).foregroundStyle(Palette.secondaryText)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        if habits.showArchived {
                            CardBox(padding: 0) {
                                ForEach(habits.archived, id: \.habit.id) { HabitRowView(row: $0).opacity(Theme.Opacity.archived) }
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, Theme.Space.xxl)
            .padding(.top, Theme.Space.xl + Theme.Space.xs)
            .padding(.bottom, Theme.Space.xl)
        }
        .overlay {
            if habits.rows.isEmpty {
                ContentUnavailableView("No habits yet", systemImage: "checkmark.circle", description: Text("Click + to add your first habit"))
            }
        }
        .focusable()
        .focusEffectDisabled()
        .onKeyPress(.downArrow) { habits.moveSelection(1); return .handled }
        .onKeyPress(.upArrow) { habits.moveSelection(-1); return .handled }
    }

    /// "Monday, 21 December · 1 of 3 done today".
    private var subtitle: String {
        let date = Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide))
        let due = habits.rows.filter { !$0.archived && ($0.dueToday || $0.doneToday) }
        guard !due.isEmpty else { return date }
        return date + " · \(due.filter(\.doneToday).count) of \(due.count) done today"
    }
}

/// The last seven days' initials above the rows' dots ("T W T F S S Today").
private struct DayInitials: View {
    @Environment(HabitsModel.self) private var habits

    var body: some View {
        HStack(spacing: Theme.Habits.dotSpacing) {
            ForEach(habits.lastDays(), id: \.self) { day in
                let isToday = habits.stamp(day) == habits.today
                Text(isToday ? "Today" : day.formatted(.dateTime.weekday(.abbreviated)))
                    .font(.caption2.weight(isToday ? .semibold : .regular))
                    .foregroundStyle(isToday ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.secondaryText))
                    .lineLimit(1)
                    .fixedSize()
                    .frame(width: Theme.Habits.dot + Theme.Habits.dotGap)
            }
        }
        .padding(.trailing, Theme.Card.rowPadding - Theme.Habits.dotGap / 2)
    }
}

/// Monday to Sunday: each day's share of due habits done, as a ring; today stands out.
private struct WeekRings: View {
    @Environment(HabitsModel.self) private var habits

    var body: some View {
        HStack(spacing: 0) {
            ForEach(habits.week, id: \.stamp) { day in
                let date = habits.date(day.stamp)
                let isToday = day.stamp == habits.today
                let progress = day.due > 0 ? Double(day.done) / Double(day.due) : 0
                VStack(spacing: Theme.Space.xxs) {
                    Text(date.formatted(.dateTime.weekday(.abbreviated))).font(.caption).foregroundStyle(.secondary)
                    Text("\(habits.calendar.component(.day, from: date))")
                        .font(.callout.weight(isToday ? .bold : .medium).monospacedDigit())
                        .foregroundStyle(isToday ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
                    ZStack {
                        Circle().stroke(.quaternary, lineWidth: Theme.Habits.weekRing)
                        Circle().trim(from: 0, to: progress)
                            .stroke(Theme.Habits.gradient, style: StrokeStyle(lineWidth: Theme.Habits.weekRing, lineCap: .round))
                            .rotationEffect(.degrees(-90))
                        if day.due > 0 && day.done == day.due {
                            Image(systemName: "checkmark").font(.caption2.weight(.bold)).foregroundStyle(.tint)
                        }
                    }
                    .frame(width: Theme.Habits.weekRingSize, height: Theme.Habits.weekRingSize)
                    .animation(Motion.pop, value: progress)
                }
                .frame(maxWidth: .infinity)
                .help(day.due == 0 ? "No habits due" : "\(day.done) of \(day.due) done")
                .opacity(day.stamp > habits.today ? Theme.Opacity.archived : 1)
            }
        }
    }
}

/// A habit card: icon, name, total days and streak, then this week's seven days to click.
private struct HabitCard: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    var body: some View {
        let selected = habits.selection == row.habit.id
        let color = HabitLook.color(row.habit)
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            HStack(spacing: Theme.Space.m) {
                HabitIcon(habit: row.habit, size: Theme.Habits.rowIcon)
                VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                    Text(row.habit.name).font(.body.weight(.semibold)).lineLimit(1)
                    HStack(spacing: Theme.Space.s) {
                        Label { Text("\(row.stats.totalDays) days") } icon: { Image(systemName: "bolt.fill").foregroundStyle(.blue) }
                        Label { Text("\(row.stats.currentStreak) \(row.stats.unit)") } icon: { Image(systemName: "flame.fill").foregroundStyle(.orange) }
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .labelStyle(.titleAndIcon)
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 0) {
                ForEach(habits.weekDays(), id: \.self) { day in
                    let stamp = habits.stamp(day)
                    Button { habits.tap(row, on: day) } label: {
                        CheckCircle(done: habits.isDone(row, day), progress: progress(day), color: color, size: Theme.Habits.dot, emphasised: stamp == habits.today)
                    }
                    .buttonStyle(.plain)
                    .disabled(habits.isFuture(day))
                    .opacity(habits.isFuture(day) ? Theme.Opacity.archived : 1)
                    .frame(maxWidth: .infinity)
                    .help(day.formatted(.dateTime.weekday(.wide).day().month()))
                }
            }
        }
        .padding(Theme.Detail.cardPadding)
        .background(
            RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous)
                .fill(selected ? AnyShapeStyle(color.opacity(Theme.Opacity.chip)) : AnyShapeStyle(.background.secondary))
        )
        .overlay(
            RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous)
                .strokeBorder(selected ? color : .clear, lineWidth: Theme.Habits.ringStrong)
        )
        .contentShape(RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous))
        .onTapGesture { habits.selection = row.habit.id }
        .contextMenu { HabitMenu(habit: row.habit) }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(row.habit.name)
    }

    private func progress(_ day: Date) -> Double {
        guard row.habit.type == Habit.companion.TYPE_REAL, row.habit.goal > 0 else { return 0 }
        return min(1, habits.value(row, day) / row.habit.goal)
    }
}

/// A habit row: today's ring, name and its line, then the last seven days as dots.
private struct HabitRowView: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    private var selected: Bool { habits.selection == row.habit.id }

    var body: some View {
        HStack(spacing: Theme.Space.m) {
            Button { habits.tap(row, on: .now) } label: { HabitRing(done: row.doneToday, size: Theme.Today.habitRing - 2) }
                .buttonStyle(.plain)
                .help(row.doneToday ? "Undo today's check-in" : "Check in for today")
            VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                Text(row.habit.name).font(.body.weight(.semibold)).lineLimit(1)
                Text(HabitText.line(row)).font(.caption)
                    .foregroundStyle(row.doneToday ? AnyShapeStyle(Palette.done) : AnyShapeStyle(Palette.secondaryText))
                    .lineLimit(1)
            }
            Spacer(minLength: Theme.Space.s)
            HStack(spacing: Theme.Habits.dotSpacing) {
                ForEach(habits.lastDays(), id: \.self) { day in
                    DayDot(row: row, day: day).frame(width: Theme.Habits.dot + Theme.Habits.dotGap)
                }
            }
        }
        .padding(.vertical, Theme.Space.s + Theme.Space.xxs)
        .padding(.horizontal, Theme.Card.rowPadding)
        .background(selected ? Palette.selectedRow : .clear)
        .contentShape(Rectangle())
        .onTapGesture { habits.selection = row.habit.id }
        .contextMenu { HabitMenu(habit: row.habit) }
        .accessibilityAddTraits(selected ? [.isSelected, .isButton] : .isButton)
    }
}

/// One day: green when done, a red ring when a daily habit was missed, an accent ring today; click to check in.
private struct DayDot: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    let day: Date

    var body: some View {
        let isToday = habits.stamp(day) == habits.today
        let done = habits.isDone(row, day)
        let missed = !done && !isToday && habits.value(row, day) == 0 && row.habit.repeatRule?.contains("FREQ=DAILY") == true
        Button { habits.tap(row, on: day) } label: {
            ZStack {
                if done {
                    Circle().fill(Palette.doneFill)
                } else if progress > 0 {
                    Circle().strokeBorder(Palette.border, lineWidth: Theme.Habits.ring)
                    Circle().trim(from: 0, to: progress)
                        .stroke(Palette.doneFill, style: StrokeStyle(lineWidth: Theme.Habits.progressRing, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                        .padding(Theme.Habits.ring)
                } else {
                    Circle().strokeBorder(isToday ? AnyShapeStyle(.tint) : missed ? AnyShapeStyle(Palette.missedRing) : AnyShapeStyle(Palette.border),
                                          lineWidth: isToday ? Theme.Habits.ringStrong : Theme.Habits.ring)
                }
            }
            .frame(width: Theme.Habits.dot, height: Theme.Habits.dot)
            .contentShape(Circle())
            .animation(Motion.pop, value: done)
        }
        .buttonStyle(.plain)
        .help(help)
        .contextMenu {
            if habits.value(row, day) > 0 { Button("Clear", systemImage: "xmark.circle") { habits.clear(row, on: day) } }
        }
    }

    private var progress: Double {
        guard row.habit.type == Habit.companion.TYPE_REAL, row.habit.goal > 0 else { return 0 }
        return min(1, habits.value(row, day) / row.habit.goal)
    }

    private var help: String {
        let date = day.formatted(.dateTime.weekday(.wide).day().month())
        if row.habit.type == Habit.companion.TYPE_REAL {
            return "\(date): \(HabitLook.amount(habits.value(row, day))) / \(HabitLook.amount(row.habit.goal)) \(row.habit.unit)"
        }
        return habits.isDone(row, day) ? "\(date): done" : "\(date): click to check in"
    }
}

/// A filled circle with a check when done, a progress ring for partly logged amounts, a ring otherwise.
struct CheckCircle: View {
    let done: Bool
    let progress: Double
    let color: Color
    let size: CGFloat
    var emphasised = false

    var body: some View {
        ZStack {
            Circle().strokeBorder(emphasised ? AnyShapeStyle(color) : AnyShapeStyle(.tertiary), lineWidth: emphasised ? Theme.Habits.ringStrong : Theme.Habits.ring)
            if progress > 0 && !done {
                Circle()
                    .trim(from: 0, to: progress)
                    .stroke(color, style: StrokeStyle(lineWidth: Theme.Habits.progressRing, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .padding(Theme.Habits.ring)
            }
            if done {
                Circle().fill(color)
                Image(systemName: "checkmark")
                    .font(.system(size: size * 0.45, weight: .bold))
                    .foregroundStyle(.white)
            }
        }
        .frame(width: size, height: size)
        .contentShape(Circle())
        .animation(Motion.pop, value: done)
        .animation(Motion.pop, value: progress)
    }
}

/// Edit / archive / delete, shared by the row's context menu and the detail's menu.
private struct HabitMenu: View {
    @Environment(HabitsModel.self) private var habits
    let habit: Habit

    var body: some View {
        Button("Edit…", systemImage: "pencil") { habits.sheet = .edit(habit.id) }
        Button(habit.archivedAt == nil ? "Archive" : "Unarchive", systemImage: habit.archivedAt == nil ? "archivebox" : "tray.and.arrow.up") {
            habits.archive(habit)
        }
        Divider()
        Button("Delete…", systemImage: "trash", role: .destructive) { habits.confirmDelete = habit }
    }
}

// MARK: - Detail

private struct HabitDetail: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    var body: some View {
        let color = HabitLook.color(row.habit)
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Space.xl) {
                HStack(spacing: Theme.Space.xs) {
                    Spacer()
                    IconButton(symbol: "pencil", help: "Edit habit") { habits.sheet = .edit(row.habit.id) }
                    IconButton(symbol: row.habit.archivedAt == nil ? "archivebox" : "tray.and.arrow.up",
                               help: row.habit.archivedAt == nil ? "Archive" : "Unarchive") { habits.archive(row.habit) }
                    Menu { HabitMenu(habit: row.habit) } label: {
                        Image(systemName: "ellipsis").font(.system(size: Theme.IconButton.icon)).foregroundStyle(Palette.secondaryText)
                            .frame(width: Theme.IconButton.size, height: Theme.IconButton.size)
                    }
                    .menuStyle(.button).buttonStyle(.plain)
                    .menuIndicator(.hidden)
                    .fixedSize()
                    .help("More")
                }
                .padding(.bottom, -Theme.Space.l)
                HStack(spacing: Theme.Space.m) {
                    if HabitLook.emoji(row.habit.icon) != nil { HabitIcon(habit: row.habit, size: Theme.Habits.rowIcon) }
                    VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                        Text(row.habit.name).font(.title2.weight(.bold))
                        Text(subtitle).font(.callout).foregroundStyle(Palette.secondaryText)
                    }
                }
                HStack(spacing: Theme.Space.m) {
                    StatCard(value: "\(row.stats.currentStreak)", title: "\(row.stats.unit) in a row")
                    StatCard(value: "\(row.stats.longestStreak)", title: "best streak")
                    StatCard(value: "\(row.stats.totalDays)", title: "days done")
                }
                if row.habit.type == Habit.companion.TYPE_REAL { CheckInCard(row: row, color: color).id(row.habit.id) }
                MonthMap(row: row, color: color)
                VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                    Button { habits.sheet = .edit(row.habit.id) } label: {
                        DetailRowLabel(symbol: "bell", text: row.habit.reminders.isEmpty ? "No reminder" : "Remind me at " + row.habit.reminders.joined(separator: ", "),
                                       placeholder: row.habit.reminders.isEmpty)
                    }
                    .buttonStyle(.plain)
                }
                if !row.habit.encouragement.isEmpty {
                    Text("“\(row.habit.encouragement)”").font(.callout.italic()).foregroundStyle(Palette.secondaryText)
                }
            }
            .padding(.horizontal, Theme.Space.xl)
            .padding(.vertical, Theme.Space.l)
            .frame(maxWidth: Theme.Detail.maxWidth)
            .frame(maxWidth: .infinity)
        }
    }

    private var subtitle: String {
        var parts = [row.schedule]
        if row.habit.type == Habit.companion.TYPE_REAL { parts.append("goal \(HabitLook.amount(row.habit.goal)) \(row.habit.unit)".trimmingCharacters(in: .whitespaces)) }
        if row.archived { parts.append("archived") }
        return parts.joined(separator: " · ")
    }
}

/// The big check-in button for today (yes/no), or the amount logger (number habits).
private struct CheckInCard: View {
    @Environment(HabitsModel.self) private var habits
    @Environment(\.self) private var env
    let row: HabitRow
    let color: Color
    private var tone: Tone { Tone(color, in: env) }
    @State private var amount = ""
    @State private var amountInvalid = false

    var body: some View {
        let today = habits.date(habits.today)
        HStack(spacing: Theme.Space.l) {
            if row.habit.type == Habit.companion.TYPE_REAL {
                CheckCircle(done: row.doneToday, progress: row.habit.goal > 0 ? min(1, row.todayValue / row.habit.goal) : 0, color: color, size: Theme.Habits.bigCheck)
                VStack(alignment: .leading, spacing: Theme.Space.xs) {
                    Text("\(HabitLook.amount(row.todayValue)) / \(HabitLook.amount(row.habit.goal)) \(row.habit.unit)")
                        .font(.title2.weight(.semibold).monospacedDigit())
                    Text(row.doneToday ? "Goal reached today" : "Today").foregroundStyle(.secondary)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: Theme.Space.xxs) {
                    TextField("Amount", text: $amount)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: Theme.Habits.amountField)
                        .onSubmit(addTyped)
                        .onChange(of: amount) { _, _ in amountInvalid = false }
                    if amountInvalid { Text("Enter a number above 0").font(.caption).foregroundStyle(.red) }
                }
                Button {
                    if amount.isEmpty { habits.tap(row, on: today) } else { addTyped() }
                } label: {
                    Label(amount.isEmpty ? "+\(HabitLook.amount(row.habit.step))" : "Add", systemImage: "plus")
                        .frame(minWidth: Theme.Habits.addButton)
                }
                .buttonStyle(.borderedProminent)
                .tint(color)
                .controlSize(.large)
            } else {
                Button { habits.tap(row, on: today) } label: {
                    HStack(spacing: Theme.Space.m) {
                        Image(systemName: row.doneToday ? "checkmark.circle.fill" : "circle")
                            .font(.system(size: Theme.Habits.checkSymbol, weight: .semibold))
                            .foregroundStyle(row.doneToday ? AnyShapeStyle(tone.ink) : AnyShapeStyle(color))
                        Text(row.doneToday ? "Done today" : "Check in today").font(.title3.weight(.semibold))
                        Spacer()
                        if row.doneToday { Text("Click to undo").font(.callout) }
                    }
                    .padding(.horizontal, Theme.Space.l)
                    .frame(height: Theme.Habits.checkInHeight)
                    .foregroundStyle(row.doneToday ? AnyShapeStyle(tone.ink) : AnyShapeStyle(.primary))
                    .background(
                        RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous)
                            .fill(row.doneToday ? AnyShapeStyle(LinearGradient(colors: [tone.fill, tone.fillStrong], startPoint: .leading, endPoint: .trailing)) : AnyShapeStyle(color.opacity(Theme.Opacity.chip)))
                    )
                    .contentShape(RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(row.habit.type == Habit.companion.TYPE_REAL ? Theme.Detail.cardPadding : 0)
        .background {
            if row.habit.type == Habit.companion.TYPE_REAL {
                RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous).fill(.background.secondary)
            }
        }
    }

    private func addTyped() {
        guard let value = Double(amount.replacingOccurrences(of: ",", with: ".")), value > 0 else {
            amountInvalid = true
            return
        }
        habits.add(row, amount: value, on: habits.date(habits.today))
        amount = ""
    }
}

/// A grey stat tile: a big number over a plain label ("12 · best streak").
private struct StatCard: View {
    let value: String
    let title: String

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.xxs) {
            Text(value).font(.title2.weight(.bold).monospacedDigit())
            Text(title).font(.caption).foregroundStyle(Palette.secondaryText).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(Theme.Space.m)
        .background(Palette.selectedRow.opacity(Theme.Opacity.field), in: RoundedRectangle(cornerRadius: Theme.Detail.cardRadius, style: .continuous))
    }
}

/// The month heatmap: done days filled, partly logged days tinted, today ringed; click to check in.
private struct MonthMap: View {
    @Environment(HabitsModel.self) private var habits
    @Environment(\.self) private var env
    let row: HabitRow
    let color: Color
    private var tone: Tone { Tone(color, in: env) }

    var body: some View {
        @Bindable var habits = habits
        VStack(spacing: Theme.Space.m) {
            HStack {
                Text(habits.month.formatted(.dateTime.month(.wide).year())).font(.headline)
                Spacer()
                IconButton(symbol: "chevron.left", help: "Previous month") { step(-1) }
                IconButton(symbol: "chevron.right", help: "Next month") { step(1) }
            }
            HStack(spacing: 0) {
                ForEach(Array(weekdaySymbols.enumerated()), id: \.offset) { _, s in
                    Text(s).font(.caption.weight(.medium)).foregroundStyle(.secondary).frame(maxWidth: .infinity)
                }
            }
            ForEach(Array(habits.monthGrid().enumerated()), id: \.offset) { _, week in
                HStack(spacing: 0) {
                    ForEach(Array(week.enumerated()), id: \.offset) { _, day in
                        Group {
                            if let day { cell(day) } else { Color.clear }
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: Theme.Habits.monthCell)
                    }
                }
            }
        }
    }

    private func cell(_ day: Date) -> some View {
        let done = habits.isDone(row, day)
        let partial = !done && habits.value(row, day) > 0
        let isToday = habits.stamp(day) == habits.today
        let future = habits.isFuture(day)
        let missed = !done && !partial && !future && !isToday && row.habit.repeatRule?.contains("FREQ=DAILY") == true
            && habits.stamp(day) >= Self.stamp(row.habit.createdAt, habits)
        let shape = RoundedRectangle(cornerRadius: Theme.Habits.monthRadius, style: .continuous)
        return Button { habits.tap(row, on: day) } label: {
            Text("\(habits.calendar.component(.day, from: day))")
                .font(.callout.weight(done || isToday ? .semibold : .regular).monospacedDigit())
                .foregroundStyle(done ? AnyShapeStyle(Palette.doneDayInk) : missed ? AnyShapeStyle(Palette.missedDayInk) : future ? AnyShapeStyle(.tertiary) : AnyShapeStyle(.primary))
                .frame(maxWidth: .infinity)
                .frame(height: Theme.Habits.monthDot)
                .background(shape.fill(done ? AnyShapeStyle(Palette.doneDay) : missed ? AnyShapeStyle(Palette.missedDay) : partial ? AnyShapeStyle(Palette.doneDay.opacity(Theme.Opacity.card)) : AnyShapeStyle(.clear)))
                .overlay(shape.strokeBorder(.tint, lineWidth: isToday ? Theme.Habits.ringStrong : 0))
                .padding(.horizontal, Theme.Space.xxs)
                .contentShape(shape)
        }
        .buttonStyle(.plain)
        .disabled(future)
        .contextMenu {
            if habits.value(row, day) > 0 { Button("Clear", systemImage: "xmark.circle") { habits.clear(row, on: day) } }
        }
    }

    /// yyyyMMdd of the day the habit was made (missed days start there).
    private static func stamp(_ createdAt: Int64, _ habits: HabitsModel) -> Int32 {
        createdAt > 0 ? habits.stamp(Date(timeIntervalSince1970: Double(createdAt) / 1000)) : 0
    }

    private var weekdaySymbols: [String] {
        let s = habits.calendar.veryShortStandaloneWeekdaySymbols
        let first = habits.calendar.firstWeekday - 1
        return Array(s[first...] + s[..<first])
    }

    private func step(_ n: Int) {
        habits.month = habits.calendar.date(byAdding: .month, value: n, to: habits.month) ?? habits.month
    }
}

// MARK: - Look

/// A habit's icon in a coloured circle: its emoji, or a symbol guessed from TickTick's icon name or the habit name.
struct HabitIcon: View {
    let habit: Habit
    let size: CGFloat

    var body: some View {
        let color = HabitLook.color(habit)
        ZStack {
            Circle().fill(color.opacity(Theme.Opacity.iconFill))
            if let emoji = HabitLook.emoji(habit.icon) {
                Text(emoji).font(.system(size: size * 0.5))
            } else {
                Image(systemName: HabitLook.symbol(habit)).font(.system(size: size * 0.44, weight: .semibold)).foregroundStyle(color)
            }
        }
        .frame(width: size, height: size)
    }
}

enum HabitLook {
    /// The habit's colour, or a palette colour picked from its id so each habit keeps one.
    static func color(_ habit: Habit) -> Color {
        if let c = Color(hex: habit.color) { return c }
        let i = abs(habit.id.unicodeScalars.reduce(0) { $0 &+ Int($1.value) }) % Palette.colors.count
        return Color(hex: Palette.colors[i]) ?? .themeAccent
    }

    /// The icon when it is an emoji (TickTick's own icon names are not shown as text).
    static func emoji(_ icon: String?) -> String? {
        guard let icon, !icon.isEmpty, icon.count <= 2, icon.unicodeScalars.contains(where: { $0.properties.isEmojiPresentation || $0.value > 0x2000 }) else { return nil }
        return icon
    }

    private static let keywords: [(String, String)] = [
        ("read", "book.fill"), ("book", "book.fill"), ("đọc", "book.fill"),
        ("water", "drop.fill"), ("drink", "drop.fill"), ("nước", "drop.fill"),
        ("run", "figure.run"), ("chạy", "figure.run"), ("walk", "figure.walk"), ("đi bộ", "figure.walk"),
        ("gym", "dumbbell.fill"), ("exercise", "dumbbell.fill"), ("workout", "dumbbell.fill"), ("tập", "dumbbell.fill"),
        ("sleep", "bed.double.fill"), ("ngủ", "bed.double.fill"), ("wake", "sunrise.fill"), ("dậy", "sunrise.fill"),
        ("meditat", "brain.head.profile"), ("thiền", "brain.head.profile"),
        ("english", "character.bubble.fill"), ("learn", "graduationcap.fill"), ("study", "graduationcap.fill"), ("học", "graduationcap.fill"),
        ("code", "chevron.left.forwardslash.chevron.right"), ("write", "pencil"), ("viết", "pencil"), ("journal", "pencil"),
        ("fruit", "carrot.fill"), ("eat", "fork.knife"), ("ăn", "fork.knife"), ("vitamin", "pills.fill"),
        ("money", "banknote.fill"), ("tiết kiệm", "banknote.fill"), ("phone", "iphone.slash"),
        ("smile", "face.smiling.inverse"), ("cười", "face.smiling.inverse"), ("clean", "sparkles"), ("dọn", "sparkles"),
    ]

    static func symbol(_ habit: Habit) -> String {
        let text = ((habit.icon ?? "") + " " + habit.name).lowercased()
        return keywords.first { text.contains($0.0) }?.1 ?? "target"
    }

    /// 3, 2.5, 0.25 — no trailing zeros.
    static func amount(_ v: Double) -> String {
        v.formatted(.number.precision(.fractionLength(0...2)))
    }
}
