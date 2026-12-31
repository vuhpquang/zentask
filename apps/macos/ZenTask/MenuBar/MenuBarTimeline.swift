import SwiftUI
@preconcurrency import ZenTaskShared

/// The panel's other layout: tasks without an hour as chips, then the day as a line with the now line and the free hours.
struct MenuBarTimeline: View {
    let day: MenuBarDay
    let now: Int64
    @State private var allChips = false

    var body: some View {
        let chips = day.overdue + day.anyTime
        let pieces = day.pieces(at: now)
        if !chips.isEmpty {
            MenuBarScroll(height: Theme.MenuBar.chipsHeight) {
                chipRows(chips)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .animation(Motion.rows, value: chips.map(\.id))
            }
        }
        if !pieces.isEmpty {
            MenuBarScroll(height: Theme.MenuBar.lineHeight, start: Self.start(pieces)) {
                line(pieces).animation(Motion.rows, value: pieces.map(\.id))
            }
        }
    }

    /// A long day opens at now, with the two rows before it.
    static func start(_ pieces: [MenuBarDay.Piece]) -> String? {
        guard let now = pieces.firstIndex(of: .now), now > MenuBarDay.pastShown else { return nil }
        return pieces[now - MenuBarDay.pastShown].id
    }

    private func chipRows(_ chips: [MenuBarLine]) -> some View {
        // One more than fits is as wide as the "+1" that would stand for it.
        let shown = allChips || chips.count <= Theme.MenuBar.chipsShown + 1 ? chips : Array(chips.prefix(Theme.MenuBar.chipsShown))
        return FlowLayout(spacing: Theme.MenuBar.chipGap) {
            ForEach(shown) { MenuBarChip(line: $0, late: day.overdue.contains($0)) }
            if shown.count < chips.count {
                Button { withMotion { allChips = true } } label: {
                    Text("+\(chips.count - shown.count)")
                        .font(.callout.weight(.semibold).monospacedDigit())
                        .foregroundStyle(Palette.secondaryText)
                        .padding(.horizontal, Theme.MenuBar.gap)
                        .frame(height: Theme.MenuBar.chip)
                        .background(Palette.track, in: Capsule())
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .help("Show all")
                .accessibilityLabel("Show \(chips.count - shown.count) more")
            }
        }
    }

    private func line(_ pieces: [MenuBarDay.Piece]) -> some View {
        let next = day.next(at: now, events: true)?.id
        return VStack(alignment: .leading, spacing: 0) {
            ForEach(pieces) { piece in
                switch piece {
                case .line(let line, let over): MenuBarBlock(line: line, over: over, soon: line.id == next ? line.start.map { MenuBarWords.until($0, now: now) } : nil)
                case .now: nowLine
                case .free(let minutes, _):
                    Text(MenuBarWords.free(minutes))
                        .font(.subheadline)
                        .foregroundStyle(Palette.secondaryText.opacity(Theme.MenuBar.quiet))
                        .padding(.leading, Theme.MenuBar.gutter + Theme.MenuBar.rail + Theme.Space.xxs)
                        .padding(.bottom, Theme.MenuBar.blockGap)
                        .frame(height: Theme.MenuBar.free, alignment: .bottom)
                        .modifier(MenuBarRail(dot: nil))
                }
            }
        }
    }

    private var nowLine: some View {
        let middle = Theme.MenuBar.gutter + Theme.MenuBar.rail / 2
        return Text(Clock.time(now))
            .font(.subheadline.weight(.bold).monospacedDigit())
            .foregroundStyle(Palette.high)
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .frame(width: Theme.MenuBar.gutter, height: Theme.MenuBar.nowLine, alignment: .trailing)
            .frame(maxWidth: .infinity, alignment: .leading)
            .overlay(alignment: .leading) {
                ZStack(alignment: .leading) {
                    Capsule().fill(Palette.high).frame(height: Theme.MenuBar.railLine)
                    Circle().fill(Palette.high).frame(width: Theme.MenuBar.dot, height: Theme.MenuBar.dot)
                }
                .padding(.leading, middle - Theme.MenuBar.dot / 2)
            }
            .padding(.bottom, Theme.MenuBar.blockGap)
            .accessibilityLabel("Now, \(Clock.time(now))")
    }
}

/// The day's line behind a row, with the row's dot on it.
private struct MenuBarRail: ViewModifier {
    @Environment(\.themeColors) private var themeColors
    let dot: Color?

    func body(content: Content) -> some View {
        let middle = Theme.MenuBar.gutter + Theme.MenuBar.rail / 2
        content
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(alignment: .topLeading) {
                ZStack(alignment: .topLeading) {
                    Rectangle().fill(Palette.border).frame(width: Theme.MenuBar.railLine).padding(.leading, middle - Theme.MenuBar.railLine / 2)
                    if let dot {
                        Circle().fill(dot).frame(width: Theme.MenuBar.dot, height: Theme.MenuBar.dot)
                            .padding(Theme.MenuBar.dotHalo)
                            .background(themeColors.background ?? Color(nsColor: .windowBackgroundColor), in: Circle())
                            .padding(.leading, middle - Theme.MenuBar.dot / 2 - Theme.MenuBar.dotHalo)
                            .padding(.top, (Theme.MenuBar.block - Theme.MenuBar.dot) / 2 - Theme.MenuBar.dotHalo)
                    }
                }
            }
    }
}

private struct MenuBarBlock: View {
    @Environment(TasksModel.self) private var tasks
    @Environment(\.colorScheme) private var scheme
    let line: MenuBarLine
    let over: Bool
    let soon: String?

    private var color: Color {
        if line.done { return Palette.done }
        if line.isTask, line.priority > 0 { return Palette.priority(line.priority) }
        return Color(hex: line.color) ?? .themeAccent
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.MenuBar.blockRadius, style: .continuous)
        let ticked = line.done || tasks.isCompleting(line.id)
        HStack(spacing: 0) {
            Text(line.start.map(Clock.time) ?? "")
                .font(.subheadline.weight(.medium).monospacedDigit())
                .foregroundStyle(over && !line.done && line.isTask ? Palette.overdue : Palette.secondaryText)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .frame(width: Theme.MenuBar.gutter, alignment: .trailing)
                .padding(.trailing, Theme.MenuBar.rail)
            HStack(spacing: Theme.MenuBar.gap) {
                if line.isTask, let task = tasks.index?.task(id: line.id) {
                    TaskRing(task: task, size: Theme.MenuBar.blockCheck, done: line.done ? Palette.done : nil)
                } else {
                    Image(systemName: "calendar").font(.body).foregroundStyle(color).frame(width: Theme.MenuBar.blockCheck)
                }
                Button { MenuBarActions.open(line.isTask ? .task(line.id) : .area(RailTab.calendar.rawValue)) } label: {
                    HStack(spacing: Theme.MenuBar.gap) {
                        Text(MenuBarActions.title(line)).font(.body.weight(.medium)).strikethrough(ticked).lineLimit(1)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        if let soon { Text(soon).font(.subheadline.weight(.medium).monospacedDigit()).foregroundStyle(Palette.secondaryText).fixedSize() }
                    }
                    .frame(height: Theme.MenuBar.block)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .help(MenuBarActions.title(line))
            }
            .padding(.horizontal, Theme.MenuBar.gap)
            .background(color.opacity(scheme == .dark ? Theme.MenuBar.washDark : Theme.MenuBar.washLight), in: shape)
            .background(.background, in: shape)
        }
        .opacity(line.done || (over && !line.isTask) ? Theme.MenuBar.past : 1)
        .padding(.bottom, Theme.MenuBar.blockGap)
        .modifier(MenuBarRail(dot: color))
    }
}

private struct MenuBarChip: View {
    @Environment(TasksModel.self) private var tasks
    let line: MenuBarLine
    let late: Bool

    var body: some View {
        let ticked = tasks.isCompleting(line.id)
        AtMost(width: Theme.MenuBar.inner) {
            HStack(spacing: Theme.MenuBar.chipGap) {
                if let task = tasks.index?.task(id: line.id) { TaskRing(task: task, size: Theme.MenuBar.chipCheck) }
                Button { MenuBarActions.open(.task(line.id)) } label: {
                    Text(MenuBarActions.title(line))
                        .font(.callout.weight(.medium))
                        .strikethrough(ticked)
                        .foregroundStyle(late ? AnyShapeStyle(Palette.overdue) : AnyShapeStyle(.foreground))
                        .lineLimit(1)
                        .frame(height: Theme.MenuBar.chip)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .help(help)
                .accessibilityLabel(help)
            }
            .padding(.leading, (Theme.MenuBar.chip - Theme.MenuBar.chipCheck) / 2)
            .padding(.trailing, Theme.MenuBar.gap)
            .background(.background, in: Capsule())
            .overlay(Capsule().strokeBorder(late ? (line.priority > 0 ? Palette.priority(line.priority) : Palette.overdue) : Palette.border, lineWidth: Theme.Card.border))
        }
        .opacity(ticked ? Theme.Opacity.card : 1)
    }

    /// The whole title, and for an overdue one its day.
    private var help: String {
        guard late, let task = tasks.index?.task(id: line.id), let day = tasks.day(of: task) else { return MenuBarActions.title(line) }
        return "\(MenuBarActions.title(line)), \(DateText.short(day: day, task: task))"
    }
}
