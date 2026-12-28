import SwiftUI
@preconcurrency import ZenTaskShared

/// Gallery: a card per habit with its level, its number and the last sixteen weeks.
struct HabitGalleryView: View {
    @Environment(HabitsModel.self) private var habits
    @Binding var view: HabitView

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Theme.Habits.boardGap) {
                HabitsHeader(view: $view)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: Theme.Habits.galleryMin), spacing: Theme.Space.m)], spacing: Theme.Space.m) {
                    ForEach(habits.groups.flatMap(\.rows), id: \.habit.id) { GalleryCard(row: $0, view: $view) }
                }
            }
            .padding(Theme.Habits.edge)
        }
    }
}

private struct GalleryCard: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow
    @Binding var view: HabitView

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            HStack {
                LevelRing(row: row, size: Theme.Habits.levelRing)
                Spacer(minLength: 0)
                if row.script != nil, !row.doneToday { RunButton(row: row) }
                else if !row.kind.isAvoid { HabitCheck(row: row, size: Theme.Habits.checkBig) { habits.tap(row, stamp: habits.today) } }
            }
            VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                Text(row.habit.name).font(.body.weight(.semibold)).lineLimit(1)
                HStack(alignment: .firstTextBaseline, spacing: Theme.Habits.coinGap) {
                    Text(number.0).font(.system(size: Theme.Habits.galleryNumber, weight: .bold).monospacedDigit()).contentTransition(.numericText())
                    Text(number.1).font(.callout).foregroundStyle(Palette.secondaryText).lineLimit(1)
                }
            }
            HeatStrip(states: habits.heat[row.habit.id] ?? [])
        }
        .padding(.horizontal, Theme.Card.rowPadding)
        .padding(.vertical, Theme.Card.rowPadding)
        .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
        .contentShape(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
        .onTapGesture { open() }
        .contextMenu { HabitMenu(row: row) }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(row.habit.name)
        .accessibilityAction(named: "Open", open)
    }

    private func open() {
        habits.selection = row.habit.id
        withMotion { view = .list }
    }

    private var number: (String, String) {
        switch row.kind {
        case .quit, .limit: return (HabitText.avoidNumber(row), HabitText.avoidUnit(row))
        case .goal: return ((row.habit.goal > 0 ? min(1, row.total / row.habit.goal) : 0).formatted(.percent.precision(.fractionLength(0))), "of \(HabitLook.amount(row.habit.goal)) \(row.habit.unit)")
        case .track: return (HabitLook.amount(row.total), row.habit.unit)
        case .build, .chore:
            // Counted per week or month: the run says more than the strength of a few points.
            if row.stats.unit == "weeks" || row.stats.unit == "months" { return ("\(row.stats.currentStreak)", HabitText.unitWord(row.stats.currentStreak, row.stats.unit) + " in a row") }
            return (row.strength.formatted(.percent.precision(.fractionLength(0))), "strength")
        }
    }
}

/// Sixteen weeks as columns of seven days, today last.
struct HeatStrip: View {
    let states: [Int32]

    var body: some View {
        let gap = Theme.Habits.heatGap, height = Theme.Habits.heatCell
        Canvas { context, size in
            let columns = CGFloat(Theme.Habits.heatWeeks)
            let width = (size.width - gap * (columns - 1)) / columns
            for (i, state) in states.enumerated() {
                guard let colour = Self.color(state) else { continue }
                let rect = CGRect(x: CGFloat(i / 7) * (width + gap), y: CGFloat(i % 7) * (height + gap), width: width, height: height)
                context.fill(Path(roundedRect: rect, cornerRadius: Theme.Habits.heatRadius, style: .continuous), with: .color(colour))
            }
        }
        .frame(height: height * 7 + gap * 6)
        .accessibilityHidden(true)
    }

    private static func color(_ state: Int32) -> Color? {
        switch state {
        case DayState.shared.DONE: Palette.doneFill
        case DayState.shared.PARTIAL, DayState.shared.CLEAN: Palette.goodPale
        case DayState.shared.SLIPPED: Palette.slip
        default: Palette.track
        }
    }
}
