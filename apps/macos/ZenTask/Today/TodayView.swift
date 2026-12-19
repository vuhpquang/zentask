import SwiftUI
@preconcurrency import ZenTaskShared

/// The Today area (rail ⌘1, spec 2026-12-19 §3): today's habits, the Schedule (events and timed tasks in time
/// order), Any time and Overdue, with the selected task's detail on the right.
struct TodayView: View {
    @Environment(TasksModel.self) private var tasks
    @Environment(\.openSearch) private var openSearch
    @Environment(\.themeColors) private var themeColors
    @AppStorage(Theme.Today.showHabitsKey) private var showHabits = true
    @State private var adding = false
    @State private var celebrating = false

    /// "New record" once a day, while today makes the longest streak so far (not in snapshots or tests).
    private func celebrateIfRecord() {
        guard let p = tasks.progress, p.isRecord, ProcessInfo.processInfo.environment["ZENTASK_SNAPSHOT"] == nil,
              ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil else { return }
        let today = Int(tasks.core.todayStamp())
        guard UserDefaults.standard.integer(forKey: Theme.Progress.celebratedKey) != today else { return }
        UserDefaults.standard.set(today, forKey: Theme.Progress.celebratedKey)
        celebrating = true
    }

    var body: some View {
        GeometryReader { geo in
            content(showTimeline: geo.size.width - Theme.Today.detailWidth >= Theme.Timeline.mainMin + Theme.Timeline.width)
        }
    }

    private func content(showTimeline: Bool) -> some View {
        HStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: Theme.Card.sectionGap) {
                    header
                    if let board = tasks.today {
                        if showHabits, !board.habits.isEmpty { HabitsStrip(habits: board.habits) }
                        ScheduleSection(board: board)
                        lower(board)
                        if !board.picks.isEmpty { PickForToday(sections: board.picks) }
                        HStack(alignment: .top, spacing: Theme.Space.l) {
                            DoneToday(tasks: board.doneToday)
                            if !board.countdowns.isEmpty { CountdownsSoon(cards: board.countdowns) }
                        }
                    }
                }
                .padding(.horizontal, Theme.Space.xxl)
                .padding(.top, Theme.Space.xl + Theme.Space.xs)
                .padding(.bottom, Theme.Space.xxl)
                .frame(maxWidth: Theme.Today.maxWidth, alignment: .leading)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(themeColors.background ?? Color(nsColor: .windowBackgroundColor))
            .contentShape(Rectangle())
            .onTapGesture { tasks.todaySelection = nil }
            if showTimeline {
                Divider()
                TodayTimeline().frame(width: Theme.Timeline.width)
            }
            Divider()
            // The right side is never empty: the selected task, or Progress (streak, week, goal, this month).
            Group {
                if let id = tasks.todaySelection, let task = tasks.index?.task(id: id) {
                    TaskDetailView(task: task)
                        .id(task.id)
                        .transition(.opacity)
                } else {
                    ProgressPanel()
                        .transition(.opacity)
                }
            }
            .frame(width: Theme.Today.detailWidth)
        }
        .animation(Motion.fade, value: tasks.todaySelection)
        .sheet(isPresented: $celebrating) {
            if let p = tasks.progress { RecordCard(progress: p) { celebrating = false } }
        }
        .onChange(of: tasks.progress?.isRecord) { _, _ in celebrateIfRecord() }
        .onAppear { celebrateIfRecord() }
        .onExitCommand { tasks.todaySelection = nil }
        .onAppear { tasks.start(); tasks.todayShown = true }
        .onDisappear { tasks.todayShown = false }
        .sheet(item: Binding(get: { tasks.sheet }, set: { tasks.sheet = $0 })) { ListSheetView(sheet: $0).environment(tasks) }
    }

    private var header: some View {
        AreaHeader(title: "Today", subtitle: subtitle) {
            IconButton(symbol: "magnifyingglass", help: "Search (⌘K)", action: openSearch)
            AddButton(help: "New task (⌘N)") { adding = true }
                .popover(isPresented: $adding, arrowEdge: .bottom) {
                    TaskComposer(start: .allDay(.now)) { adding = false }.environment(tasks)
                }
        }
    }

    private var subtitle: String {
        let date = Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide))
        guard let b = tasks.today else { return date }
        var parts = [date]
        if b.eventCount > 0 { parts.append(Plural.count(Int(b.eventCount), "event")) }
        parts.append(Plural.count(Int(b.taskCount), "task"))
        return parts.joined(separator: " · ")
    }

    @ViewBuilder
    private func lower(_ board: TodayBoard) -> some View {
        if board.overdue.isEmpty {
            AnyTimeSection(rows: board.anyTime)
        } else {
            HStack(alignment: .top, spacing: Theme.Space.l) {
                AnyTimeSection(rows: board.anyTime)
                OverdueSection(rows: board.overdue)
            }
        }
    }
}

enum Plural {
    /// "1 task", "5 tasks".
    static func count(_ n: Int, _ noun: String) -> String { "\(n) \(noun)\(n == 1 ? "" : "s")" }
}

// MARK: Habits

private struct HabitsStrip: View {
    @Environment(TasksModel.self) private var tasks
    let habits: [HabitRow]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption("Habits")
            LazyVGrid(columns: [GridItem(.adaptive(minimum: Theme.Today.habitCardMin), spacing: Theme.Space.m)], spacing: Theme.Space.m) {
                ForEach(habits, id: \.habit.id) { row in
                    HabitCard(row: row) { tasks.core.habitCheckIn(habitId: row.habit.id, stamp: tasks.core.todayStamp()) }
                }
            }
        }
    }
}

private struct HabitCard: View {
    let row: HabitRow
    let checkIn: () -> Void

    var body: some View {
        HStack(spacing: Theme.Space.m) {
            Button(action: checkIn) { HabitRing(done: row.doneToday, size: Theme.Today.habitRing) }
                .buttonStyle(.plain)
                .help(row.doneToday ? "Undo today's check-in" : "Check in")
            VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                Text(row.habit.name).font(.body.weight(.semibold)).lineLimit(1)
                Text(HabitText.line(row)).font(.caption).foregroundStyle(Palette.secondaryText).lineLimit(1)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, Theme.Space.m)
        .padding(.vertical, Theme.Space.s + Theme.Space.xxs)
        .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }
}

/// A habit's check ring: an accent ring, or a green disc with a check when done.
struct HabitRing: View {
    let done: Bool
    let size: CGFloat

    var body: some View {
        ZStack {
            if done {
                Circle().fill(Palette.done)
                Image(systemName: "checkmark").font(.system(size: size * 0.42, weight: .bold)).foregroundStyle(Palette.onAccent)
            } else {
                Circle().strokeBorder(.tint, lineWidth: Theme.Habits.ringStrong)
            }
        }
        .frame(width: size, height: size)
        .contentShape(Circle())
        .animation(Motion.pop, value: done)
    }
}

enum HabitText {
    /// "Every day · best 12 days", "Done today · 4 days in a row", "Done this week · 31 weeks in a row".
    static func line(_ row: HabitRow) -> String {
        let unit = row.stats.unit
        let single = String(unit.dropLast())
        func n(_ v: Int32) -> String { "\(v) \(v == 1 ? single : unit)" }
        if row.doneToday {
            let period = unit == "weeks" ? "this week" : unit == "months" ? "this month" : "today"
            return row.stats.currentStreak > 1 ? "Done \(period) · \(n(row.stats.currentStreak)) in a row" : "Done \(period)"
        }
        return row.stats.longestStreak > 0 ? "\(row.schedule) · best \(n(row.stats.longestStreak))" : row.schedule
    }
}

// MARK: Schedule

private struct ScheduleSection: View {
    @Environment(TasksModel.self) private var tasks
    let board: TodayBoard

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption("Schedule")
            CardBox {
                if board.schedule.isEmpty && board.allDay.isEmpty {
                    EmptyLine(text: "Nothing scheduled")
                }
                ForEach(board.allDay, id: \.id) { entry in
                    ScheduleLine(time: "All day", color: Color(hex: entry.color), title: entry.title, meta: entry.location, task: nil, selected: false)
                }
                ForEach(board.schedule, id: \.id) { item in
                    let task = item.row?.task
                    ScheduleLine(time: Clock.time(item.start), color: barColor(item), title: item.title, meta: meta(item), task: task,
                                 selected: task != nil && tasks.todaySelection == task?.id)
                        .onTapGesture { if let task { tasks.todaySelection = task.id } }
                }
            }
        }
    }

    private func barColor(_ item: ScheduleItem) -> Color? {
        if let t = item.row?.task, t.priority > 0 { return Palette.priority(t.priority) }
        return Color(hex: item.color)
    }

    private func meta(_ item: ScheduleItem) -> String {
        if let row = item.row { return row.projectName == "Inbox" ? "" : row.projectName }
        if !item.location.isEmpty { return item.location }
        if item.end - item.start >= 60 * 60_000 { return "until " + Clock.time(item.end) }
        return ""
    }
}

private struct ScheduleLine: View {
    @Environment(TasksModel.self) private var tasks
    let time: String
    let color: Color?
    let title: String
    let meta: String
    let task: ZTask?
    let selected: Bool

    var body: some View {
        HStack(spacing: Theme.Space.m) {
            Text(time)
                .font(.callout.monospacedDigit())
                .foregroundStyle(Palette.secondaryText)
                .frame(width: Theme.Today.timeColumn, alignment: .leading)
            RoundedRectangle(cornerRadius: Theme.Today.bar / 2)
                .fill(color ?? Color.secondary.opacity(Theme.Opacity.card))
                .frame(width: Theme.Today.bar, height: Theme.Today.barHeight)
            if let task { TaskRing(task: task) }
            Text(title.isEmpty ? "Untitled" : title)
                .font(.body.weight(selected ? .semibold : .regular))
                .strikethrough(task?.isDone == true || task.map { tasks.isCompleting($0.id) } == true)
                .lineLimit(1)
            Spacer(minLength: Theme.Space.s)
            if !meta.isEmpty {
                Text(meta).font(.callout).foregroundStyle(Palette.secondaryText).lineLimit(1)
            }
        }
        .padding(.horizontal, Theme.Card.rowPadding)
        .frame(minHeight: Theme.Card.rowHeight)
        .background(selected ? Palette.selectedRow : .clear)
        .contentShape(Rectangle())
        .contextMenu { if let task { TaskMenu(task: task) } }
    }
}

/// A task's check ring in its priority colour (Today, Schedule).
struct TaskRing: View {
    @Environment(TasksModel.self) private var tasks
    let task: ZTask

    var body: some View {
        let done = task.isDone || tasks.isCompleting(task.id)
        Button { tasks.toggleComplete(task) } label: {
            ZStack {
                if done {
                    Circle().fill(Palette.priority(task.priority == 0 ? 0 : task.priority).opacity(task.priority == 0 ? 0.5 : 1))
                    Image(systemName: "checkmark").font(.system(size: Theme.Today.ringSize * 0.5, weight: .bold)).foregroundStyle(Palette.onAccent)
                } else {
                    Circle().strokeBorder(task.priority == 0 ? Palette.secondaryText.opacity(Theme.Opacity.field) : Palette.priority(task.priority), lineWidth: Theme.Habits.ring)
                }
            }
            .frame(width: Theme.Today.ringSize, height: Theme.Today.ringSize)
            .contentShape(Circle())
            .animation(Motion.pop, value: done)
        }
        .buttonStyle(.plain)
        .help(done ? "Mark as not done" : "Complete")
    }
}

// MARK: Any time, Overdue

private struct AnyTimeSection: View {
    let rows: [TaskRow]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption("Any time")
            CardBox {
                if rows.isEmpty { EmptyLine(text: "No tasks without a time") }
                ForEach(rows, id: \.task.id) { TodayTaskLine(task: $0.task, date: nil) }
            }
        }
        .frame(maxWidth: .infinity, alignment: .top)
    }
}

private struct OverdueSection: View {
    @Environment(TasksModel.self) private var tasks
    let rows: [TaskRow]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption(text: "Overdue · \(rows.count)", color: Palette.overdue) {
                IconButton(symbol: "calendar.badge.clock", help: "Move all to today", tint: Color.themeAccent) {
                    withMotion { tasks.moveOverdueToToday() }
                }
            }
            CardBox {
                ForEach(rows, id: \.task.id) { row in
                    TodayTaskLine(task: row.task, date: tasks.day(of: row.task).map { DateText.short(day: $0, task: row.task) })
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .top)
    }
}

private struct TodayTaskLine: View {
    @Environment(TasksModel.self) private var tasks
    let task: ZTask
    let date: String?

    var body: some View {
        let selected = tasks.todaySelection == task.id
        HStack(spacing: Theme.Space.m) {
            TaskRing(task: task)
            Text(task.title.isEmpty ? "Untitled" : task.title)
                .font(.body.weight(selected ? .semibold : .regular))
                .strikethrough(task.isDone || tasks.isCompleting(task.id))
                .lineLimit(1)
            Spacer(minLength: Theme.Space.s)
            if let date { Text(date).font(.callout).foregroundStyle(Palette.overdue).lineLimit(1) }
        }
        .padding(.horizontal, Theme.Card.rowPadding)
        .frame(minHeight: Theme.Card.rowHeight)
        .background(selected ? Palette.selectedRow : .clear)
        .contentShape(Rectangle())
        .onTapGesture { tasks.todaySelection = task.id }
        .draggable(task.id)
        .contextMenu { TaskMenu(task: task) }
        .help("Drag onto the timeline (or the calendar) to give it a time")
    }
}

// MARK: Pick for today, Done today, Countdowns soon

/// Suggestions when today is light: coming up this week, important without a date, Inbox. One click puts a task on
/// today (its time kept); rows can also be dragged onto the timeline.
private struct PickForToday: View {
    @Environment(TasksModel.self) private var tasks
    let sections: [TaskSection]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption("Pick for today")
            CardBox {
                ForEach(Array(sections.enumerated()), id: \.element.key) { i, section in
                    Text(section.title)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(Palette.secondaryText)
                        .padding(.horizontal, Theme.Card.rowPadding)
                        .padding(.top, i == 0 ? Theme.Space.xs : Theme.Space.m)
                        .padding(.bottom, Theme.Space.xxs)
                    ForEach(section.rows, id: \.task.id) { row in PickRow(row: row) }
                }
            }
        }
    }
}

private struct PickRow: View {
    @Environment(TasksModel.self) private var tasks
    let row: TaskRow

    var body: some View {
        let task = row.task
        HStack(spacing: Theme.Space.m) {
            TaskRing(task: task)
            Text(task.title.isEmpty ? "Untitled" : task.title).lineLimit(1)
            if !row.projectName.isEmpty && row.projectName != "Inbox" {
                Text(row.projectName).font(.caption).foregroundStyle(Palette.secondaryText).lineLimit(1)
            }
            Spacer(minLength: Theme.Space.s)
            if let day = tasks.day(of: task) {
                Text(DateText.short(day: day, task: task)).font(.callout).foregroundStyle(Palette.secondaryText).lineLimit(1)
            }
            IconButton(symbol: "sun.max", help: "Do it today", tint: Color.themeAccent) {
                withMotion { tasks.core.planToday(ids: [task.id]) }
            }
        }
        .padding(.leading, Theme.Card.rowPadding)
        .padding(.trailing, Theme.Space.s)
        .frame(minHeight: Theme.Card.rowHeight)
        .contentShape(Rectangle())
        .onTapGesture { tasks.todaySelection = task.id }
        .draggable(task.id)
        .contextMenu { TaskMenu(task: task) }
    }
}

/// What got done today (feeds the streak); the ring undoes.
private struct DoneToday: View {
    @Environment(TasksModel.self) private var tasks
    let tasks_: [ZTask]

    init(tasks: [ZTask]) { tasks_ = tasks }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption(tasks_.isEmpty ? "Done today" : "Done today · \(tasks_.count)", color: tasks_.isEmpty ? Palette.caption : Palette.done)
            CardBox {
                if tasks_.isEmpty { EmptyLine(text: "Nothing yet. Finish one to keep your streak") }
                ForEach(tasks_.prefix(Theme.Today.doneShown), id: \.id) { task in
                    HStack(spacing: Theme.Space.m) {
                        TaskRing(task: task)
                        Text(task.title.isEmpty ? "Untitled" : task.title).strikethrough().foregroundStyle(Palette.secondaryText).lineLimit(1)
                        Spacer(minLength: Theme.Space.s)
                        if let at = task.completedAt {
                            Text(Clock.time(at.int64Value)).font(.caption).foregroundStyle(Palette.secondaryText)
                        }
                    }
                    .padding(.horizontal, Theme.Card.rowPadding)
                    .frame(minHeight: Theme.Card.rowHeight)
                    .contentShape(Rectangle())
                    .onTapGesture { tasks.todaySelection = task.id }
                }
                if tasks_.count > Theme.Today.doneShown {
                    EmptyLine(text: "and \(tasks_.count - Theme.Today.doneShown) more")
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .top)
    }
}

/// The next countdowns: icon, name, days left.
private struct CountdownsSoon: View {
    let cards: [CountdownCard]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
            CardCaption("Countdowns")
            CardBox {
                ForEach(cards, id: \.countdown.id) { card in
                    let color = CountdownLook.color(card.countdown)
                    HStack(spacing: Theme.Space.m) {
                        ZStack {
                            Circle().fill(color.opacity(Theme.Opacity.iconFill))
                            if let emoji = HabitLook.emoji(card.countdown.icon) { Text(emoji).font(.caption) }
                            else { Image(systemName: CountdownLook.symbol(card.countdown.type)).font(.caption2).foregroundStyle(color) }
                        }
                        .frame(width: Theme.Today.ringSize + 6, height: Theme.Today.ringSize + 6)
                        Text(card.countdown.name).lineLimit(1)
                        Spacer(minLength: Theme.Space.s)
                        Text(card.daysLeft == 0 ? "today" : card.daysLeft == 1 ? "tomorrow" : "in \(card.daysLeft) days")
                            .font(.callout.weight(card.daysLeft <= 1 ? .semibold : .regular))
                            .foregroundStyle(card.daysLeft <= 1 ? AnyShapeStyle(Palette.flameInk) : AnyShapeStyle(Palette.secondaryText))
                    }
                    .padding(.horizontal, Theme.Card.rowPadding)
                    .frame(minHeight: Theme.Card.rowHeight)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .top)
    }
}

private struct EmptyLine: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.callout)
            .foregroundStyle(Palette.secondaryText)
            .padding(.horizontal, Theme.Card.rowPadding)
            .frame(minHeight: Theme.Card.rowHeight)
    }
}

enum Clock {
    /// "14:00" (the system's short time style) for epoch millis.
    static func time(_ ms: Int64) -> String {
        Date(timeIntervalSince1970: Double(ms) / 1000).formatted(date: .omitted, time: .shortened)
    }
}
