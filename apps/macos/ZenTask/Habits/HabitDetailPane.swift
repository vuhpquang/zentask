import Charts
import SwiftUI
@preconcurrency import ZenTaskShared

/// The selected habit: level, numbers (or the clean days and the "Wait" timer), its script, what it is tied to, its month.
struct HabitDetailPane: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Habits.boardGap) {
                header
                if row.kind.isAvoid { AvoidCard(row: row) }
                if row.kind == .goal { GoalCard(row: row) }
                if let script = row.script { ScriptCard(row: row, script: script) }
                if row.isNumber, row.kind == .build { AmountCard(row: row) }
                if row.kind != .goal { stats }
                if row.kind == .track { TrackChart(row: row) }
                if !list.isEmpty || hasTiny { facts }
                MonthMap(row: row)
                if !row.habit.encouragement.isEmpty {
                    Text("“\(row.habit.encouragement)”").font(.callout.italic()).foregroundStyle(Palette.secondaryText)
                }
            }
            .padding(.horizontal, Theme.Space.xl)
            .padding(.vertical, Theme.Habits.edge)
        }
    }

    private var header: some View {
        HStack(spacing: Theme.Space.l) {
            LevelRing(row: row, size: Theme.Habits.heroRing)
            VStack(alignment: .leading, spacing: 0) {
                Text(row.habit.name).font(.title2.weight(.bold)).lineLimit(2)
                Text(rule).font(.callout).foregroundStyle(Palette.secondaryText)
            }
            Spacer(minLength: 0)
            HStack(spacing: Theme.Space.xxs) {
                if (row.kind == .build || row.kind == .chore) && !row.archived {
                    IconButton(symbol: row.skippedToday ? "arrow.uturn.backward" : "forward.end", help: row.skippedToday ? "Undo skip" : "Skip today") { habits.toggleSkipToday(row) }
                        .disabled(row.doneToday)
                }
                IconButton(symbol: "pencil", help: "Edit") { habits.sheet = .edit(row.habit.id) }
                Menu { HabitMenu(row: row) } label: {
                    Image(systemName: "ellipsis").font(.system(size: Theme.IconButton.icon)).foregroundStyle(Palette.secondaryText)
                        .frame(width: Theme.IconButton.size, height: Theme.IconButton.size)
                        .contentShape(Rectangle())
                }
                .menuStyle(.button).buttonStyle(.plain)
                .menuIndicator(.hidden)
                .fixedSize()
                .help("More")
            }
        }
    }

    /// "Every day", "8 cups a day", "Not at all", "At most 30 min a day", "By 31 Dec 2027".
    private var rule: String {
        let h = row.habit
        let amount = "\(HabitLook.amount(h.goal)) \(h.unit)".trimmingCharacters(in: .whitespaces)
        let text = switch row.kind {
        case .quit: "Not at all"
        case .limit: "At most \(amount) " + (h.limitPeriod == HabitKinds.shared.WEEK ? "a week" : "a day")
        case .goal: h.endDate.map { "By " + habits.date($0.int32Value).formatted(.dateTime.day().month(.abbreviated).year()) } ?? amount
        case .track: h.unit.isEmpty ? row.schedule : "\(h.unit), \(row.schedule.lowercased())"
        case .build, .chore: row.isNumber ? "\(amount), \(row.schedule.lowercased())" : row.schedule
        }
        return row.archived ? text + " · archived" : text
    }

    // MARK: Numbers

    private var stats: some View {
        HStack(spacing: Theme.Space.s + Theme.Space.xxs) {
            ForEach(Array(tiles.enumerated()), id: \.offset) { _, tile in
                VStack(alignment: .leading, spacing: 0) {
                    Text(tile.0).font(.title2.weight(.bold).monospacedDigit()).contentTransition(.numericText())
                    Text(tile.1).font(.caption).foregroundStyle(Palette.secondaryText).lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, Theme.Space.m)
                .padding(.vertical, Theme.Space.s + Theme.Space.xxs)
                .background(Palette.selectedRow, in: RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous))
            }
        }
    }

    private var tiles: [(String, String)] {
        let strength = (row.strength.formatted(.percent.precision(.fractionLength(0))), "strength")
        let best = ("\(row.stats.longestStreak)", "best run")
        let next = row.level.next > 0 ? ("\(row.level.next)", "to level \(row.level.level + 1)") : ("\(row.stats.totalDays)", "good days")
        switch row.kind {
        case .quit, .limit: return [strength, best, next]
        case .track:
            let values = row.values.values.map(\.doubleValue)
            let mean = values.isEmpty ? 0 : values.reduce(0, +) / Double(values.count)
            return [(HabitLook.amount(row.total), "last"), (HabitLook.amount(mean.rounded(toPlaces: 1)), "average"), ("\(values.count)", "logged")]
        default:
            let unit = row.stats.unit == "times" ? "on time in a row" : HabitText.unitWord(row.stats.currentStreak, row.stats.unit) + " in a row"
            return [strength, ("\(row.stats.currentStreak)", unit), next]
        }
    }

    // MARK: What it is tied to

    private struct Fact: Identifiable {
        let id: String
        let glyph: LineIcon.Glyph
        let text: String
        let action: (() -> Void)?
    }

    private var hasTiny: Bool { !row.habit.tiny.isEmpty && row.kind == .build }

    private var facts: some View {
        VStack(alignment: .leading, spacing: Theme.Space.xxs) {
            ForEach(list) { fact in
                let label = HStack(alignment: .firstTextBaseline, spacing: Theme.Space.s + Theme.Space.xxs) {
                    LineIcon(glyph: fact.glyph, size: Theme.Habits.factIcon).foregroundStyle(Palette.secondaryText).frame(width: Theme.Habits.factIconBox)
                    Text(fact.text).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 0)
                }
                .frame(minHeight: Theme.Habits.factHeight)
                .contentShape(Rectangle())
                if let action = fact.action { Button(action: action) { label }.buttonStyle(.plain) } else { label }
            }
            if hasTiny {
                HStack(spacing: Theme.Space.s + Theme.Space.xxs) {
                    LineIcon(glyph: .feather, size: Theme.Habits.factIcon).foregroundStyle(Palette.secondaryText).frame(width: Theme.Habits.factIconBox)
                    Text(row.habit.tiny)
                    Spacer(minLength: 0)
                    if !row.doneToday && !row.archived {
                        Button("Just this today") { habits.tiny(row) }.buttonStyle(HabitButtonStyle(role: .soft)).help("Keeps the run, for half the coins")
                    }
                }
                .frame(minHeight: Theme.Habits.factHeight)
            }
        }
    }

    private var list: [Fact] {
        var out: [Fact] = []
        let id = row.habit.id
        if let after = HabitText.after(row.habit, habits.names) {
            let parent = row.habit.after.flatMap { habits.row($0) }
            out.append(Fact(id: "after", glyph: .symbol("link"), text: "After " + after, action: parent.map { p in { habits.selection = p.habit.id } }))
        }
        if let instead = row.habit.insteadId, row.kind.isAvoid, let other = habits.row(instead) {
            out.append(Fact(id: "instead", glyph: .symbol("arrow.left.arrow.right"), text: other.habit.name) { habits.selection = instead })
        }
        let rule = ReminderRule.companion.of(h: row.habit)
        if row.kind.isAvoid {
            if let at = HabitDraft(habit: row.habit).askAt {
                out.append(Fact(id: "ask", glyph: .symbol("bell"), text: row.kind == .quit ? "\(at), did today stay clean?" : "\(at), how much was it?") { habits.sheet = .edit(id) })
            }
        } else if !rule.isEmpty {
            out.append(Fact(id: "rule", glyph: .symbol("bell"), text: RuleText.shared.short(rule: rule, names: habits.names)) { habits.sheet = .remind(id) })
        }
        if row.habit.treat { out.append(Fact(id: "treat", glyph: .symbol("gift"), text: "A treat at the end of the stack", action: nil)) }
        return out
    }
}

private extension Double {
    func rounded(toPlaces n: Int) -> Double { let k = pow(10, Double(n)); return (self * k).rounded() / k }
}

/// The white card of the detail pane.
private struct DetailCard<Content: View>: View {
    var padding: CGFloat = Theme.Space.l
    @ViewBuilder var content: Content

    var body: some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }
}

/// Quit and limit: the number that matters, "Wait 5 min" while an urge lasts, and the way to log a bad moment.
private struct AvoidCard: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    @State private var minutes: Int32?

    var body: some View {
        DetailCard {
            VStack(alignment: .leading, spacing: Theme.Card.rowPadding) {
                HStack(alignment: .firstTextBaseline, spacing: Theme.Space.s + Theme.Space.xxs) {
                    Text(HabitText.avoidNumber(row))
                        .font(.system(size: Theme.Habits.bigNumber, weight: .bold).monospacedDigit())
                        .foregroundStyle(row.isOver ? AnyShapeStyle(Palette.slip) : AnyShapeStyle(.primary))
                        .contentTransition(.numericText())
                    Text(HabitText.avoidUnit(row)).font(.title3.weight(.semibold))
                }
                if row.archived { EmptyView() }
                else if let until = habits.waits[row.habit.id] { waiting(until) }
                else { calm }
            }
        }
    }

    private var wait: Int32 { minutes ?? row.habit.waitMinutes?.int32Value ?? HabitKinds.shared.DEFAULT_WAIT }

    private var calm: some View {
        HStack(spacing: Theme.Space.s) {
            HStack(spacing: Theme.Card.border) {
                Button { habits.startWait(row, minutes: wait) } label: {
                    Label("Wait \(wait) min", systemImage: "timer").labelStyle(.titleAndIcon)
                }
                .buttonStyle(HabitButtonStyle(role: .primary, height: Theme.Habits.primaryHeight))
                Menu {
                    ForEach(HabitKinds.shared.WAITS, id: \.self) { m in Button("\(m) min") { minutes = m.int32Value } }
                } label: { Image(systemName: "chevron.down").font(.caption.weight(.bold)) }
                    .menuStyle(.button)
                    .buttonStyle(HabitButtonStyle(role: .primary, height: Theme.Habits.primaryHeight))
                    .menuIndicator(.hidden)
                    .fixedSize()
                    .help("How long to wait")
            }
            AvoidButton(row: row)
        }
    }

    private func waiting(_ until: Date) -> some View {
        let instead = row.habit.insteadId.flatMap { habits.row($0) }
        return HStack(spacing: Theme.Space.m) {
            TimelineView(.periodic(from: .now, by: 1)) { t in
                Text(RunButton.clock(max(0, until.timeIntervalSince(t.date).rounded(.up))))
                    .font(.system(size: Theme.Habits.countdown, weight: .bold).monospacedDigit())
            }
            if let instead {
                HabitIcon(habit: instead.habit, size: Theme.Habits.checkBig)
                Text(instead.habit.name).font(.callout.weight(.semibold)).lineLimit(1)
            }
            Spacer(minLength: 0)
            Button("I made it") { habits.wonWait(row) }.buttonStyle(HabitButtonStyle(role: .primary)).help("+5 coins, up to 3 times a day")
            IconButton(symbol: "xmark", help: "Stop waiting") { habits.endWait(row) }
        }
        .padding(.leading, Theme.Card.rowPadding)
        .padding(.trailing, Theme.Space.xs)
        .padding(.vertical, Theme.Space.s)
        .background(Palette.selectedRow, in: RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous))
    }
}

/// A goal: how much of the total, and a place to add to it.
private struct GoalCard: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    var body: some View {
        let share = row.habit.goal > 0 ? min(1, row.total / row.habit.goal) : 0
        DetailCard {
            VStack(alignment: .leading, spacing: Theme.Card.rowPadding) {
                HStack(alignment: .firstTextBaseline, spacing: Theme.Space.s + Theme.Space.xxs) {
                    Text(HabitLook.amount(row.total)).font(.system(size: Theme.Habits.bigNumber, weight: .bold).monospacedDigit()).contentTransition(.numericText())
                    Text("of \(HabitLook.amount(row.habit.goal)) \(row.habit.unit)").font(.title3.weight(.semibold))
                    Spacer(minLength: 0)
                    Text(share, format: .percent.precision(.fractionLength(0))).font(.title3.weight(.semibold).monospacedDigit()).foregroundStyle(Palette.goodInk)
                }
                BarTrack(share: share, fill: AnyShapeStyle(Palette.doneFill), height: Theme.Habits.barHeight)
                if !row.archived { AddAmount(row: row) }
            }
        }
    }
}

/// A build habit counted in an amount: today so far, and a field to add more than one step.
private struct AmountCard: View {
    let row: HabitRow

    var body: some View {
        DetailCard(padding: Theme.Space.m) {
            HStack(spacing: Theme.Space.m) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(HabitText.amount(row)).font(.title3.weight(.semibold).monospacedDigit()).contentTransition(.numericText())
                    if row.doneToday { Text("Goal reached today").font(.caption).foregroundStyle(Palette.goodInk) }
                }
                Spacer(minLength: 0)
                if !row.archived { AddAmount(row: row) }
            }
        }
    }
}

/// "+ 1 cup", or any other amount typed next to it.
private struct AddAmount: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    @State private var asking = false

    var body: some View {
        HStack(spacing: Theme.Space.s) {
            Button("+ " + HabitText.step(row.habit)) { habits.add(row, amount: row.habit.step, stamp: row.todayStamp) }
                .buttonStyle(HabitButtonStyle(role: .primary))
            Button("Other…") { asking = true }
                .buttonStyle(HabitButtonStyle())
                .popover(isPresented: $asking, arrowEdge: .bottom) { AmountPopover(row: row, stamp: row.todayStamp) { asking = false } }
        }
    }
}

/// The script: running, how the last run went, and Run.
private struct ScriptCard: View {
    let row: HabitRow
    let script: HabitScript
    private var runner: ScriptRunner { .shared }

    var body: some View {
        let id = row.habit.id
        let last = runner.last[id]
        DetailCard(padding: Theme.Space.m) {
            VStack(alignment: .leading, spacing: Theme.Space.s) {
                HStack(spacing: Theme.Space.s + Theme.Space.xxs) {
                    Image(systemName: "apple.terminal").font(.system(size: Theme.Habits.terminalIcon)).foregroundStyle(Palette.secondaryText)
                    VStack(alignment: .leading, spacing: 0) {
                        Text(title(last)).font(.body.weight(.semibold)).foregroundStyle(last?.worked == false && runner.running[id] == nil ? AnyShapeStyle(Palette.high) : AnyShapeStyle(.primary))
                        Text(subtitle(last)).font(.caption).foregroundStyle(Palette.secondaryText).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                    if last != nil, runner.running[id] == nil { Button("Log") { runner.showLog(id) }.buttonStyle(HabitButtonStyle()) }
                    if !row.archived { RunButton(row: row, prominent: true) }
                }
                if let last, !last.worked, !last.tail.isEmpty, runner.running[id] == nil {
                    Text(last.tail)
                        .font(.caption.monospaced())
                        .textSelection(.enabled)
                        .lineLimit(Theme.Habits.logLines)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(Theme.Space.s)
                        .background(Palette.track, in: RoundedRectangle(cornerRadius: Theme.Habits.buttonRadius, style: .continuous))
                }
            }
        }
    }

    private func title(_ last: ScriptRunner.Last?) -> String {
        if runner.running[row.habit.id] != nil { return "Running" }
        guard let last else { return script.isAutomatic ? "Runs by itself" : script.asks ? "Asks first" : "Runs on click" }
        return last.worked ? "Worked" : last.stopped ? "Stopped" : "Failed"
    }

    private func subtitle(_ last: ScriptRunner.Last?) -> String {
        guard let last else { return script.cmd }
        return last.at.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).hour().minute())
    }
}

/// What was logged over time: one line, first and last value named.
private struct TrackChart: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    private struct Point: Identifiable { let id: Int32; let day: Date; let value: Double }

    var body: some View {
        let points = row.values.map { Point(id: $0.key.int32Value, day: habits.date($0.key.int32Value), value: $0.value.doubleValue) }
            .sorted { $0.id < $1.id }.suffix(Theme.Habits.chartPoints)
        if points.count > 1 {
            let values = points.map(\.value)
            let low = values.min() ?? 0, high = values.max() ?? 1
            let pad = max((high - low) * Theme.Habits.chartPad, Theme.Habits.chartPad)
            Chart(points) { p in
                LineMark(x: .value("Day", p.day), y: .value(row.habit.unit, p.value))
                    .interpolationMethod(.monotone)
                    .lineStyle(StrokeStyle(lineWidth: Theme.Habits.ringStrong, lineCap: .round))
                if p.id == points.last?.id {
                    PointMark(x: .value("Day", p.day), y: .value(row.habit.unit, p.value))
                }
            }
            .foregroundStyle(.tint)
            .chartYScale(domain: (low - pad)...(high + pad))
            .chartXAxis { AxisMarks(values: .automatic(desiredCount: 3)) { AxisValueLabel(format: .dateTime.day().month(.abbreviated)) } }
            .chartYAxis { AxisMarks(values: .automatic(desiredCount: 3)) { AxisGridLine().foregroundStyle(Palette.border); AxisValueLabel() } }
            .frame(height: Theme.Habits.chartHeight)
        }
    }
}

/// The month: good days green, slips orange, missed ones plain, today ringed; click a day to change it.
private struct MonthMap: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    var body: some View {
        VStack(spacing: Theme.Space.s) {
            HStack(spacing: Theme.Space.xs) {
                Text(habits.month.formatted(.dateTime.month(.wide).year())).font(.headline)
                Spacer()
                IconButton(symbol: "chevron.left", help: "Previous month") { step(-1) }
                IconButton(symbol: "chevron.right", help: "Next month") { step(1) }
                    .disabled(habits.calendar.isDate(habits.month, equalTo: .now, toGranularity: .month))
            }
            Grid(horizontalSpacing: Theme.Habits.monthGap, verticalSpacing: Theme.Habits.monthGap) {
                GridRow {
                    ForEach(Array(habits.weekdayInitials.enumerated()), id: \.offset) { _, s in
                        Text(s).font(.caption).foregroundStyle(Palette.secondaryText).frame(maxWidth: .infinity)
                    }
                }
                ForEach(Array(habits.monthGrid().enumerated()), id: \.offset) { _, week in
                    GridRow {
                        ForEach(Array(week.enumerated()), id: \.offset) { _, day in
                            if let day { DayButton(row: row, day: day) { state, today in cell(day, state, today) } } else { Color.clear.frame(height: Theme.Habits.monthCell) }
                        }
                    }
                }
            }
        }
    }

    private func cell(_ day: Date, _ state: Int32, _ today: Bool) -> some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Habits.monthRadius, style: .continuous)
        let good = state == DayState.shared.DONE || state == DayState.shared.CLEAN
        let slipped = state == DayState.shared.SLIPPED
        let future = habits.stamp(day) > habits.today
        return Text("\(habits.calendar.component(.day, from: day))")
            .font(.callout.weight(state == DayState.shared.DONE || slipped ? .semibold : .regular).monospacedDigit())
            .foregroundStyle(slipped ? AnyShapeStyle(Palette.onSlip) : good ? AnyShapeStyle(Palette.goodInk) : future ? AnyShapeStyle(Palette.faint) : AnyShapeStyle(.primary))
            .frame(maxWidth: .infinity)
            .frame(height: Theme.Habits.monthCell)
            .background {
                if slipped { shape.fill(Palette.slip) }
                else if good { shape.fill(Palette.goodSoft) }
                else if state == DayState.shared.PARTIAL { shape.fill(Palette.goodSoft.opacity(Theme.Opacity.card)) }
                else if state == DayState.shared.EXCUSED { shape.fill(Palette.track) }
            }
            .overlay { if today { shape.strokeBorder(.tint, lineWidth: Theme.Habits.ringStrong) } }
            .contentShape(shape)
    }

    private func step(_ n: Int) { habits.month = habits.calendar.date(byAdding: .month, value: n, to: habits.month) ?? habits.month }
}
