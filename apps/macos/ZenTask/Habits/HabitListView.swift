import SwiftUI
@preconcurrency import ZenTaskShared

/// List: one card per kind, and the selected habit on the right.
struct HabitListView: View {
    @Environment(HabitsModel.self) private var habits
    @Binding var view: HabitView

    var body: some View {
        HStack(spacing: 0) {
            list.frame(minWidth: Theme.Habits.listMin, maxWidth: .infinity)
            Divider().ignoresSafeArea(.container, edges: .top)
            Group {
                if let row = habits.selected {
                    HabitDetailPane(row: row).id(row.habit.id)
                } else {
                    ContentUnavailableView("No habit selected", systemImage: "checkmark.circle")
                }
            }
            .frame(width: Theme.Habits.detailWidth)
        }
    }

    private var list: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: Theme.Space.l) {
                HabitsHeader(view: $view)
                ForEach(habits.groups, id: \.key) { group in
                    VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
                        caption(group)
                        if !habits.isFolded(group.key) { card(group.rows) }
                    }
                }
                if !habits.archived.isEmpty {
                    VStack(alignment: .leading, spacing: Theme.Card.captionGap) {
                        Button { habits.showArchived.toggle() } label: {
                            GroupCaption(glyph: .symbol("archivebox"), title: "Archived") {
                                Image(systemName: habits.showArchived ? "chevron.down" : "chevron.right").font(.caption).foregroundStyle(Palette.secondaryText)
                            }
                        }
                        .buttonStyle(.plain)
                        if habits.showArchived { card(habits.archived).opacity(Theme.Opacity.archived) }
                    }
                }
            }
            .padding(Theme.Habits.edge)
        }
        .focusable()
        .focusEffectDisabled()
        .onKeyPress(.downArrow) { habits.moveSelection(1); return .handled }
        .onKeyPress(.upArrow) { habits.moveSelection(-1); return .handled }
        .onKeyPress(.space) {
            guard let row = habits.selected, !row.archived, !row.asksAmount, !row.kind.isAvoid else { return .ignored }
            habits.tap(row, stamp: habits.today)
            return .handled
        }
    }

    private func caption(_ group: HabitsModel.Group) -> some View {
        // The days' initials once, above the first card with dots.
        let first = habits.groups.first { $0.kind != .chore && $0.kind != .goal && !habits.isFolded($0.key) }?.key
        return Button { habits.toggleFold(group.key) } label: {
            GroupCaption(glyph: group.kind.glyph, title: group.kind.group) {
                if habits.isFolded(group.key) {
                    Text("\(group.rows.count)").font(.caption).foregroundStyle(Palette.secondaryText)
                } else if group.key == first {
                    DayInitials()
                }
            }
        }
        .buttonStyle(.plain)
        .help(habits.isFolded(group.key) ? "Show" : "Hide")
    }

    private func card(_ rows: [HabitRow]) -> some View {
        CardBox(padding: 0) {
            ForEach(rows, id: \.habit.id) { HabitListRow(row: $0) }
        }
        .clipShape(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
    }
}

/// Icon and name of a group, with whatever belongs on its right.
private struct GroupCaption<Trailing: View>: View {
    let glyph: LineIcon.Glyph
    let title: String
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: Theme.Habits.coinGap) {
            LineIcon(glyph: glyph, size: Theme.Habits.captionIcon)
            Text(title).font(.callout.weight(.semibold))
            Spacer(minLength: 0)
            trailing
        }
        .foregroundStyle(Palette.secondaryText)
        .frame(height: Theme.Card.captionHeight)
        .contentShape(Rectangle())
    }
}

/// The last seven days' names above the rows' dots ("Tue … Sun Today").
private struct DayInitials: View {
    @Environment(HabitsModel.self) private var habits

    var body: some View {
        HStack(spacing: 0) {
            ForEach(habits.lastDays(), id: \.self) { day in
                let isToday = habits.stamp(day) == habits.today
                Text(isToday ? "Today" : day.formatted(.dateTime.weekday(.abbreviated)))
                    .font(.caption.weight(isToday ? .semibold : .regular))
                    .foregroundStyle(isToday ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.secondaryText))
                    .lineLimit(1)
                    .fixedSize()
                    .frame(width: Theme.Habits.dotColumn)
            }
        }
        .padding(.trailing, Theme.Habits.rowTrailing)
    }
}

/// One habit: today's check (or its number, or its script), icon, name and line, then the week or when it is due.
private struct HabitListRow: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    private var selected: Bool { habits.selection == row.habit.id }

    var body: some View {
        let line = HabitText.line(row)
        HStack(spacing: Theme.Space.m) {
            lead.frame(width: Theme.Habits.check)
            HabitIcon(habit: row.habit, size: Theme.Habits.rowIcon)
            VStack(alignment: .leading, spacing: 0) {
                Text(row.habit.name).font(.body.weight(.semibold)).lineLimit(1)
                Text(line.text).font(.caption).mood(line.mood).lineLimit(1)
            }
            Spacer(minLength: 0)
            if !row.archived {
                ComebackPill(row: row)
                if row.script != nil { RunButton(row: row) }
            }
            trail
        }
        .padding(.leading, Theme.Card.rowPadding)
        .padding(.trailing, Theme.Habits.rowTrailing)
        .frame(height: Theme.Habits.rowHeight)
        .background(selected ? Palette.selectedRow : .clear)
        .contentShape(Rectangle())
        .onTapGesture { habits.selection = row.habit.id }
        .contextMenu { HabitMenu(row: row) }
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    @ViewBuilder private var lead: some View {
        if row.kind.isAvoid {
            Text(HabitText.avoidNumber(row))
                .font(.title3.weight(.bold).monospacedDigit())
                .foregroundStyle(row.slippedToday || row.isOver ? Palette.slip : Palette.goodInk)
                .minimumScaleFactor(Theme.Habits.numberShrink)
                .lineLimit(1)
                .contentTransition(.numericText())
        } else if row.script != nil, !row.doneToday, !row.archived {
            Image(systemName: "apple.terminal").font(.system(size: Theme.Habits.terminalIcon)).foregroundStyle(Palette.secondaryText)
        } else {
            HabitCheck(row: row, size: Theme.Habits.check) { habits.tap(row, stamp: habits.today) }.disabled(row.archived)
        }
    }

    @ViewBuilder private var trail: some View {
        switch row.kind {
        case .chore:
            if let due = row.due { ChoreBar(row: row, due: due) }
        case .goal:
            GoalBar(row: row)
        default:
            DayDots(row: row)
        }
    }
}

/// The last seven days; a click checks that day in (or slips it, for a quit habit).
private struct DayDots: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    var body: some View {
        HStack(spacing: 0) {
            ForEach(habits.lastDays(), id: \.self) { day in
                DayButton(row: row, day: day) { state, today in
                    DayMark(state: state, square: row.kind.isAvoid, today: today)
                }
                .frame(width: Theme.Habits.dotColumn)
            }
        }
    }
}

/// A day that can be changed: click for the usual thing, or type the amount for the kinds that need one.
struct DayButton<Label: View>: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    let day: Date
    @ViewBuilder let label: (Int32, Bool) -> Label
    @State private var asking = false

    var body: some View {
        let stamp = habits.stamp(day)
        let state = row.day(stamp: stamp)
        Button {
            if row.asksAmount || row.kind == .limit { asking = true } else { habits.tap(row, stamp: stamp) }
        } label: { label(state, stamp == habits.today) }
            .buttonStyle(.plain)
            .disabled(stamp > habits.today || row.archived)
            .help(help(stamp, state))
            .accessibilityLabel(help(stamp, state))
            .popover(isPresented: $asking, arrowEdge: .bottom) { AmountPopover(row: row, stamp: stamp) { asking = false } }
            .contextMenu {
                if stamp <= habits.today, !row.kind.isAvoid, state != DayState.shared.DONE, state != DayState.shared.EXCUSED, !row.asksAmount {
                    Button("Skip this day", systemImage: "forward.end") { habits.skip(row, stamp: stamp) }
                }
                if habits.value(row, stamp) > 0 || state == DayState.shared.EXCUSED || state == DayState.shared.SLIPPED {
                    Button("Clear", systemImage: "xmark.circle") { habits.clear(row, stamp: stamp) }
                }
            }
    }

    private func help(_ stamp: Int32, _ state: Int32) -> String {
        let date = day.formatted(.dateTime.weekday(.wide).day().month())
        if row.isNumber, habits.value(row, stamp) > 0 { return "\(date): \(HabitLook.amount(habits.value(row, stamp))) \(row.habit.unit)" }
        let word = switch state {
        case DayState.shared.DONE: "done"
        case DayState.shared.MISSED: "missed"
        case DayState.shared.EXCUSED: "skipped"
        case DayState.shared.CLEAN: "clean"
        case DayState.shared.SLIPPED: "slipped"
        case DayState.shared.OPEN: "not done yet"
        default: ""
        }
        return word.isEmpty ? date : "\(date): \(word)"
    }
}

/// How long until a chore is due again.
private struct ChoreBar: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    let due: ChoreDue

    var body: some View {
        let isDue = due.daysLeft <= 0
        HStack(spacing: Theme.Space.s + Theme.Space.xxs) {
            BarTrack(share: row.doneToday ? max(due.share, Theme.Habits.barMin) : due.share,
                     fill: row.doneToday ? AnyShapeStyle(Palette.doneFill) : due.daysLeft < 0 ? AnyShapeStyle(Palette.slip) : isDue ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.secondaryText.opacity(Theme.Opacity.field)),
                     width: Theme.Habits.bar, height: Theme.Habits.barHeight)
            Text(HabitText.due(due, model: habits))
                .font(.callout.weight(.semibold))
                .foregroundStyle(due.daysLeft < 0 ? Palette.slipInk : isDue ? Palette.railSelectedInk : Palette.secondaryText)
                .lineLimit(1)
                .frame(width: Theme.Habits.dueWidth, alignment: .trailing)
        }
        .padding(.trailing, Theme.Habits.coinGap)
    }
}

/// How far along a goal is.
private struct GoalBar: View {
    let row: HabitRow

    var body: some View {
        let share = row.habit.goal > 0 ? min(1, row.total / row.habit.goal) : 0
        HStack(spacing: Theme.Space.s + Theme.Space.xxs) {
            BarTrack(share: share, fill: AnyShapeStyle(Palette.doneFill), width: Theme.Habits.bar, height: Theme.Habits.barHeight)
            Text(share, format: .percent.precision(.fractionLength(0)))
                .font(.callout.weight(.semibold).monospacedDigit())
                .foregroundStyle(share >= 1 ? Palette.goodInk : Palette.secondaryText)
                .frame(width: Theme.Habits.dueWidth, alignment: .trailing)
        }
        .padding(.trailing, Theme.Habits.coinGap)
    }
}

/// A rounded progress bar. `width` nil = as wide as there is room.
struct BarTrack: View {
    let share: Double
    let fill: AnyShapeStyle
    var width: CGFloat? = nil
    let height: CGFloat

    var body: some View {
        GeometryReader { geo in
            Capsule().fill(Palette.track)
                .overlay(alignment: .leading) { Capsule().fill(fill).frame(width: geo.size.width * max(0, min(1, share))) }
                .clipShape(Capsule())
        }
        .frame(width: width, height: height)
        .animation(Motion.pop, value: share)
        .accessibilityHidden(true)
    }
}
