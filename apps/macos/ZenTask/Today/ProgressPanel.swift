import SwiftUI
@preconcurrency import ZenTaskShared

/// Today's right side when no task is selected (spec 2026-12-19-progress): the streak, this week, the daily goal,
/// completed per day this month and what's coming up. "See the month" opens `ProgressSheet`.
struct ProgressPanel: View {
    @Environment(TasksModel.self) private var tasks
    @State private var showingMonth = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Space.l) {
                if let p = tasks.progress {
                    StreakHero(progress: p, compact: true)
                    Divider()
                    WeekDots(progress: p)
                    Divider()
                    DailyGoal(progress: p)
                    Divider()
                    VStack(alignment: .leading, spacing: Theme.Space.s) {
                        CardCaption(text: "Completed per day") {
                            Text("\(p.monthTotal) this month").font(.caption).foregroundStyle(Palette.secondaryText)
                        }
                        DayBars(days: p.month, height: Theme.Progress.barsHeight)
                    }
                    Divider()
                    ComingUp()
                    Button("See the month") { showingMonth = true }
                        .buttonStyle(.link)
                        .padding(.top, Theme.Space.xs)
                }
            }
            .padding(.horizontal, Theme.Space.xl)
            .padding(.vertical, Theme.Space.xl)
        }
        .background(.background)
        .sheet(isPresented: $showingMonth) { ProgressSheet().environment(tasks) }
    }
}

/// The flame, the streak and one line about the best run.
struct StreakHero: View {
    let progress: DailyProgress
    var compact = false

    var body: some View {
        let p = progress
        if compact {
            HStack(spacing: Theme.Space.m) {
                Flame(size: Theme.Progress.flameSmall)
                VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                    HStack(alignment: .firstTextBaseline, spacing: Theme.Space.xs) {
                        Text("\(p.streak)").font(.system(.title, design: .rounded).weight(.heavy)).foregroundStyle(Palette.flameInk)
                        Text("day streak").font(.callout).foregroundStyle(Palette.secondaryText)
                    }
                    Text(Self.line(p)).font(.caption).foregroundStyle(Palette.secondaryText)
                }
            }
        } else {
            VStack(spacing: Theme.Space.xs) {
                Flame(size: Theme.Progress.flameBig)
                Text("\(p.streak)").font(.system(size: Theme.Progress.bigNumber, weight: .heavy, design: .rounded)).foregroundStyle(Palette.flameInk)
                Text("day streak").font(.callout).foregroundStyle(Palette.secondaryText)
                Text(Self.line(p)).font(.callout).foregroundStyle(Palette.secondaryText).padding(.top, Theme.Space.xs)
            }
            .frame(maxWidth: .infinity)
        }
    }

    /// What to say under the streak.
    static func line(_ p: DailyProgress) -> String {
        if p.isRecord { return "New record: your best so far" }
        if p.streak == 0 { return p.best > 0 ? "Best \(p.best) days · reach today's goal to start again" : "Reach today's goal to start a streak" }
        if p.streak == p.best && !p.goalMet { return "Best \(p.best) · finish today to set a record" }
        return "Best \(p.best) \(p.best == 1 ? "day" : "days")"
    }
}

/// ZenTask's streak flame: two flat shapes in warm colours (not an emoji).
struct Flame: View {
    let size: CGFloat

    var body: some View {
        ZStack {
            Image(systemName: "flame.fill").font(.system(size: size)).foregroundStyle(Palette.flame)
            Image(systemName: "drop.fill").font(.system(size: size * 0.3)).foregroundStyle(Palette.flameCore).offset(y: size * 0.2)
        }
        .frame(width: size * 1.1, height: size * 1.1)
        .accessibilityHidden(true)
    }
}

/// "THIS WEEK · 1 of 7 days": Monday to Sunday, a flame on days that met the goal.
struct WeekDots: View {
    let progress: DailyProgress

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            CardCaption(text: "This week") {
                Text("\(progress.activeThisWeek) of 7 days").font(.caption).foregroundStyle(Palette.secondaryText)
            }
            HStack(spacing: 0) {
                ForEach(Array(progress.week.enumerated()), id: \.offset) { i, day in
                    VStack(spacing: Theme.Space.xs) {
                        Text(Self.letters[i]).font(.caption2.weight(day.today ? .semibold : .regular))
                            .foregroundStyle(day.today ? Palette.flameInk : Palette.secondaryText)
                        dot(day)
                    }
                    .frame(maxWidth: .infinity)
                    .help(day.done == 0 ? "Nothing done" : "\(day.done) done")
                }
            }
        }
    }

    private static let letters = ["M", "T", "W", "T", "F", "S", "S"]

    @ViewBuilder private func dot(_ day: ProgressDay) -> some View {
        let size = Theme.Progress.weekDot
        ZStack {
            if day.active {
                Circle().fill(Palette.flameWash)
                Circle().strokeBorder(Palette.flame, lineWidth: day.today ? Theme.Habits.ringStrong : 0)
                Image(systemName: "flame.fill").font(.system(size: size * 0.5)).foregroundStyle(Palette.flame)
            } else if day.today {
                Circle().strokeBorder(.tint, lineWidth: Theme.Habits.ringStrong)
            } else {
                Circle().fill(Palette.track)
            }
        }
        .frame(width: size, height: size)
    }
}

/// "DAILY GOAL": a ring for today and the 1 / 2 / 3 / 5 / 8 picker (synced).
struct DailyGoal: View {
    @Environment(TasksModel.self) private var tasks
    let progress: DailyProgress

    var body: some View {
        let p = progress
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            CardCaption("Daily goal")
            HStack(spacing: Theme.Space.m) {
                GoalRing(done: Int(p.doneToday), goal: Int(p.goal), size: Theme.Progress.goalRing)
                VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                    Text("\(p.doneToday) of \(p.goal) done today").font(.callout.weight(.medium))
                    Text(p.goalMet ? "Goal reached" : "\(Int(p.goal - p.doneToday)) more to keep your streak")
                        .font(.caption)
                        .foregroundStyle(p.goalMet ? AnyShapeStyle(Palette.done) : AnyShapeStyle(Palette.secondaryText))
                }
            }
            Text("Tasks to finish each day").font(.caption).foregroundStyle(Palette.secondaryText)
            HStack(spacing: Theme.Space.xxs) {
                ForEach(DailyProgress.companion.GOALS.map { Int(truncating: $0) }, id: \.self) { n in
                    let on = n == Int(p.goal)
                    Button { tasks.setDailyGoal(n) } label: {
                        Text("\(n)")
                            .font(.callout.weight(on ? .semibold : .regular))
                            .foregroundStyle(on ? AnyShapeStyle(.white) : AnyShapeStyle(Palette.secondaryText))
                            .frame(maxWidth: .infinity, minHeight: Theme.Progress.pickerHeight)
                            .background(on ? AnyShapeStyle(Palette.done) : AnyShapeStyle(.clear), in: Capsule())
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .help("Finish \(n) task\(n == 1 ? "" : "s") a day")
                }
            }
            .padding(Theme.Space.xxs)
            .background(Palette.track, in: Capsule())
        }
    }
}

/// Today's goal: a progress ring, a green disc with a check once reached.
struct GoalRing: View {
    let done: Int
    let goal: Int
    let size: CGFloat

    var body: some View {
        ZStack {
            if done >= goal {
                Circle().fill(Palette.done)
                Image(systemName: "checkmark").font(.system(size: size * 0.42, weight: .bold)).foregroundStyle(.white)
            } else {
                Circle().strokeBorder(Palette.track, lineWidth: Theme.Progress.ringWidth)
                Circle().trim(from: 0, to: CGFloat(done) / CGFloat(max(goal, 1)))
                    .stroke(Palette.done, style: StrokeStyle(lineWidth: Theme.Progress.ringWidth, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .padding(Theme.Progress.ringWidth / 2)
            }
        }
        .frame(width: size, height: size)
        .animation(Motion.pop, value: done)
    }
}

/// Completed tasks per day of a month: green bars, a dash for days with none, a faint dash for days to come.
struct DayBars: View {
    let days: [ProgressDay]
    let height: CGFloat

    var body: some View {
        let top = max(2, days.map { Int($0.done) }.max() ?? 1)
        VStack(spacing: Theme.Space.xs) {
            HStack(alignment: .bottom, spacing: Theme.Progress.barGap) {
                ForEach(days, id: \.stamp) { d in
                    RoundedRectangle(cornerRadius: Theme.Progress.barRadius, style: .continuous)
                        .fill(d.done > 0 ? AnyShapeStyle(Palette.done) : AnyShapeStyle(d.future ? Palette.track : Palette.border))
                        .frame(height: d.done > 0 ? max(Theme.Progress.barMin, height * CGFloat(d.done) / CGFloat(top)) : Theme.Progress.barEmpty)
                        .frame(maxWidth: .infinity)
                        .help("\(d.stamp % 100): \(d.done) done")
                }
            }
            .frame(height: height, alignment: .bottom)
            HStack {
                Text("1")
                Spacer()
                Text("\(days.count)")
            }
            .font(.caption2)
            .foregroundStyle(Palette.secondaryText)
        }
    }
}

/// The next few dated tasks after today.
private struct ComingUp: View {
    @Environment(TasksModel.self) private var tasks

    var body: some View {
        let rows = upcoming
        VStack(alignment: .leading, spacing: Theme.Space.xs) {
            CardCaption("Coming up")
            if rows.isEmpty {
                Text("Nothing in the next 7 days").font(.callout).foregroundStyle(Palette.secondaryText)
            }
            ForEach(rows, id: \.task.id) { row in
                HStack(spacing: Theme.Space.s) {
                    TaskRing(task: row.task)
                    Text(row.task.title.isEmpty ? "Untitled" : row.task.title).lineLimit(1)
                    Spacer(minLength: Theme.Space.s)
                    if let day = tasks.day(of: row.task) {
                        Text(DateText.short(day: day, task: row.task)).font(.caption).foregroundStyle(Palette.secondaryText)
                    }
                }
                .frame(minHeight: Theme.Card.rowHeight - Theme.Space.xs)
                .contentShape(Rectangle())
                .onTapGesture { tasks.todaySelection = row.task.id }
            }
        }
    }

    private var upcoming: [TaskRow] {
        guard let index = tasks.index else { return [] }
        let tomorrow = Calendar.current.date(byAdding: .day, value: 1, to: Calendar.current.startOfDay(for: .now)) ?? .now
        return Array(tasks.core.sections(index: index, filter: TaskFilterSmart(list: .next7Days), options: ViewOptions(sort: "", group: "", showCompleted: false, order: "", hideCompleted: true, hideDetails: false, view: ""))
            .flatMap(\.rows)
            .filter { tasks.day(of: $0.task).map { $0 >= tomorrow } == true }
            .prefix(Theme.Progress.comingUp))
    }
}

/// "See the month": the big streak, this week, the goal, the month as a calendar and Completed per day.
struct ProgressSheet: View {
    @Environment(TasksModel.self) private var tasks
    @Environment(\.dismiss) private var dismiss
    @State private var month = Date.now
    @State private var shown: DailyProgress?

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Progress").font(.title2.weight(.bold))
                Spacer()
                Button("Done") { dismiss() }.keyboardShortcut(.defaultAction)
            }
            .padding(.horizontal, Theme.Space.xl)
            .padding(.vertical, Theme.Space.l)
            ScrollView {
                if let p = tasks.progress {
                    VStack(spacing: Theme.Space.m) {
                        box { StreakHero(progress: p) }
                        HStack(alignment: .top, spacing: Theme.Space.m) {
                            box { WeekDots(progress: p) }
                            box { DailyGoal(progress: p) }
                        }
                        HStack(alignment: .top, spacing: Theme.Space.m) {
                            box { monthGrid(shown ?? p) }
                            box {
                                VStack(alignment: .leading, spacing: Theme.Space.s) {
                                    CardCaption("Completed per day")
                                    HStack(alignment: .firstTextBaseline, spacing: Theme.Space.xs) {
                                        Text("\((shown ?? p).monthTotal)").font(.title2.weight(.bold))
                                        Text("done in \(month.formatted(.dateTime.month(.wide)))").font(.caption).foregroundStyle(Palette.secondaryText)
                                    }
                                    DayBars(days: (shown ?? p).month, height: Theme.Progress.barsHeightBig)
                                }
                            }
                        }
                    }
                    .padding(.horizontal, Theme.Space.xl)
                    .padding(.bottom, Theme.Space.xl)
                }
            }
        }
        .frame(width: Theme.Progress.sheetWidth, height: Theme.Progress.sheetHeight)
        .background(.background.secondary)
        .task(id: month) {
            shown = Calendar.current.isDate(month, equalTo: .now, toGranularity: .month) ? nil : await tasks.progress(month: month)
        }
    }

    private func box<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        content()
            .padding(Theme.Space.l)
            .frame(maxWidth: .infinity, alignment: .topLeading)
            .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }

    private func monthGrid(_ p: DailyProgress) -> some View {
        let cal = CalendarModel.mondayFirst()
        let first = cal.dateInterval(of: .month, for: month)?.start ?? month
        let lead = (cal.component(.weekday, from: first) - cal.firstWeekday + 7) % 7
        let top = max(1, p.month.map { Int($0.done) }.max() ?? 1)
        return VStack(alignment: .leading, spacing: Theme.Space.s) {
            HStack {
                CardCaption(month.formatted(.dateTime.month(.wide).year()))
                IconButton(symbol: "chevron.left", help: "Previous month") { month = cal.date(byAdding: .month, value: -1, to: month) ?? month }
                IconButton(symbol: "chevron.right", help: "Next month") { month = cal.date(byAdding: .month, value: 1, to: month) ?? month }
            }
            HStack(spacing: Theme.Space.xs) {
                Text("\(p.monthTotal) done").chipStyle(Palette.railSelected, Palette.railSelectedInk)
                if let busy = p.busiest {
                    Text("Busiest: \(busy.stamp % 100) \(month.formatted(.dateTime.month(.abbreviated))) (\(busy.done))").chipStyle(Palette.flameWash, Palette.flameInk)
                }
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Theme.Space.xs), count: 7), spacing: Theme.Space.xs) {
                ForEach(["M", "T", "W", "T", "F", "S", "S"].indices, id: \.self) { i in
                    Text(["M", "T", "W", "T", "F", "S", "S"][i]).font(.caption2).foregroundStyle(Palette.secondaryText)
                }
                ForEach(0..<lead, id: \.self) { _ in Color.clear.frame(height: Theme.Progress.monthCell) }
                ForEach(p.month, id: \.stamp) { d in
                    let shade = d.done == 0 ? 0 : 0.25 + 0.55 * Double(d.done) / Double(top)
                    VStack(spacing: Theme.Space.xxs) {
                        Text("\(d.stamp % 100)").font(.caption.weight(.semibold))
                            .foregroundStyle(d.future ? AnyShapeStyle(.tertiary) : AnyShapeStyle(.primary))
                        HStack(spacing: Theme.Space.xxs) {
                            ForEach(0..<min(Int(d.done), 3), id: \.self) { _ in Circle().fill(Palette.done).frame(width: 4, height: 4) }
                        }
                        .frame(height: 4)
                    }
                    .frame(maxWidth: .infinity, minHeight: Theme.Progress.monthCell)
                    .background(Color.themeAccent.opacity(shade * Theme.Progress.heat), in: RoundedRectangle(cornerRadius: Theme.Space.s, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: Theme.Space.s, style: .continuous)
                        .strokeBorder(d.today ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.border), lineWidth: d.today ? Theme.Habits.ringStrong : Theme.Card.border))
                    .help("\(d.done) done")
                }
            }
        }
    }
}

/// "New record": shown once a day while the streak is the longest so far.
struct RecordCard: View {
    let progress: DailyProgress
    let close: () -> Void

    var body: some View {
        VStack(spacing: Theme.Space.s) {
            Flame(size: Theme.Progress.flameRecord)
            Text("\(progress.streak)").font(.system(size: Theme.Progress.bigNumber, weight: .heavy, design: .rounded)).foregroundStyle(Palette.flameInk)
            Text("day streak").font(.callout).foregroundStyle(Palette.secondaryText)
            Text("New record").font(.title2.weight(.bold)).padding(.top, Theme.Space.s)
            Text("\(Plural.count(Int(progress.streak), "day")) in a row, your best so far.").foregroundStyle(Palette.secondaryText)
            Button(action: close) { Text("Keep going").frame(maxWidth: .infinity) }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .keyboardShortcut(.defaultAction)
                .padding(.top, Theme.Space.m)
        }
        .padding(Theme.Space.xxl)
        .frame(width: Theme.Progress.recordWidth)
    }
}

private extension Text {
    func chipStyle(_ fill: Color, _ ink: Color) -> some View {
        self.font(.caption.weight(.medium))
            .foregroundStyle(ink)
            .padding(.horizontal, Theme.Space.s)
            .padding(.vertical, Theme.Space.xxs)
            .background(fill, in: Capsule())
    }
}
