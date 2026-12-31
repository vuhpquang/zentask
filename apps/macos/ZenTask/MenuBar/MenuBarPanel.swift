import AboutKit
import AppShellCore
import SwiftUI
import UpdaterKit
@preconcurrency import ZenTaskShared

/// The minute the panel shows. Ticks only while the panel is open.
@MainActor
@Observable
final class MenuBarClock {
    private(set) var now: Date
    /// Counts the times the panel opened: each time its list starts at the top and folded.
    private(set) var opened = 0
    @ObservationIgnored private var ticking: _Concurrency.Task<Void, Never>?

    init(now: Date = .now) { self.now = now }

    var millis: Int64 { Int64(now.timeIntervalSince1970 * 1000) }

    func start() {
        stop()
        now = .now
        opened += 1
        ticking = _Concurrency.Task { [weak self] in
            while !_Concurrency.Task.isCancelled {
                try? await _Concurrency.Task.sleep(for: .seconds(60 - Date.now.timeIntervalSince1970.truncatingRemainder(dividingBy: 60) + 0.05))
                guard !_Concurrency.Task.isCancelled else { return }
                self?.now = .now
            }
        }
    }

    func stop() {
        ticking?.cancel()
        ticking = nil
    }
}

/// The menu bar panel: today's open tasks to tick, open and add to, as a list or along the day (Settings → General).
struct MenuBarPanel: View {
    @Environment(TasksModel.self) private var tasks
    @Environment(MenuBarClock.self) private var clock
    @AppStorage(Theme.MenuBar.layoutKey) private var layoutId = MenuBarLayout.list.rawValue
    @AppStorage(Theme.MenuBar.habitsKey) private var showHabits = true

    var body: some View {
        let layout = MenuBarLayout(rawValue: layoutId) ?? .list
        let day = tasks.today.map { MenuBarDay($0, length: Int(tasks.core.timelinePrefs().suggestMinutes), today: clock.now) }
        VStack(alignment: .leading, spacing: Theme.MenuBar.gap) {
            header(day, layout)
            if layout == .list { AddBar() }
            if let day {
                if day.isClear { ClearCard() }
                switch layout {
                case .list:
                    if !day.isClear { MenuBarList(day: day, now: clock.millis).id(clock.opened) }
                    if showHabits, let habits = tasks.today?.habits, !habits.isEmpty { MenuBarHabits(habits: habits) }
                case .timeline: MenuBarTimeline(day: day, now: clock.millis).id(clock.opened)
                }
            }
            if layout == .timeline { AddBar() }
            MenuBarFooter()
        }
        .padding(Theme.MenuBar.padding)
        .frame(width: Theme.MenuBar.width)
        .onExitCommand { MenuBarController.shared.close() }
    }

    private func header(_ day: MenuBarDay?, _ layout: MenuBarLayout) -> some View {
        HStack(spacing: Theme.Space.s) {
            VStack(alignment: .leading, spacing: 0) {
                Text("Today").font(.system(size: Theme.MenuBar.title, weight: .bold))
                Text(clock.now.formatted(.dateTime.weekday(.abbreviated).day().month(.wide))).font(.callout).foregroundStyle(Palette.secondaryText)
            }
            Spacer(minLength: Theme.Space.s)
            if let day, day.total > 0 {
                if layout == .timeline, !day.isClear {
                    Text("\(day.left) left").font(.callout.weight(.semibold).monospacedDigit()).foregroundStyle(Palette.secondaryText)
                } else {
                    Text("\(day.done)/\(day.total)").font(.body.weight(.semibold).monospacedDigit())
                        .foregroundStyle(day.isClear ? Palette.done : Palette.secondaryText)
                    ProgressDial(share: day.share, clear: day.isClear)
                }
            }
        }
        .padding(.horizontal, Theme.Space.xs)
        .padding(.top, Theme.Space.xxs)
        .accessibilityElement(children: .combine)
    }
}

/// How much of today is done.
private struct ProgressDial: View {
    let share: Double
    let clear: Bool

    var body: some View {
        ZStack {
            Circle().stroke(Palette.border, lineWidth: Theme.MenuBar.ringWidth)
            Circle().trim(from: 0, to: share)
                .stroke(clear ? AnyShapeStyle(Palette.done) : AnyShapeStyle(.tint), style: StrokeStyle(lineWidth: Theme.MenuBar.ringWidth, lineCap: .round))
                .rotationEffect(.degrees(-90))
        }
        .padding(Theme.MenuBar.ringWidth / 2 + 1)
        .frame(width: Theme.MenuBar.ring, height: Theme.MenuBar.ring)
        .animation(Motion.pop, value: share)
        .accessibilityHidden(true)
    }
}

/// Adds to today with the quick-add words ("Call Mom 5pm !high ~list").
private struct AddBar: View {
    @Environment(TasksModel.self) private var tasks
    @State private var text = ""
    @FocusState private var focused: Bool

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous)
        HStack(spacing: Theme.Space.s) {
            TextField("Add to Today", text: $text, prompt: Text("Add to Today").foregroundStyle(Palette.secondaryText.opacity(Theme.MenuBar.quiet)))
                .textFieldStyle(.plain)
                .font(.body)
                .focused($focused)
                .onSubmit(add)
            Button(action: add) {
                Image(systemName: "plus")
                    .font(.system(size: Theme.MenuBar.addIcon, weight: .bold))
                    .foregroundStyle(Palette.onAccent)
                    .frame(width: Theme.MenuBar.addButton, height: Theme.MenuBar.addButton)
                    .background(.tint, in: RoundedRectangle(cornerRadius: Theme.AddButton.radius, style: .continuous))
            }
            .buttonStyle(.plain)
            .help("Add task")
            .accessibilityLabel("Add task")
        }
        .padding(.leading, Theme.Space.m)
        .padding(.trailing, (Theme.MenuBar.addHeight - Theme.MenuBar.addButton) / 2)
        .frame(height: Theme.MenuBar.addHeight)
        .background(.background, in: shape)
        .overlay(shape.strokeBorder(focused ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.border), lineWidth: Theme.Card.border))
        .contentShape(shape)
        .onTapGesture { focused = true }
    }

    private func add() {
        if tasks.addToday(text) { text = "" }
        focused = true
    }
}

// MARK: List

private struct MenuBarList: View {
    @Environment(TasksModel.self) private var tasks
    let day: MenuBarDay
    let now: Int64
    @State private var allOverdue = false

    var body: some View {
        let list = day.list(max: Theme.MenuBar.maxRows, allOverdue: allOverdue)
        let next = day.next(at: now)?.id
        MenuBarScroll {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(list.sections, id: \.group) { section in
                    caption(section.group)
                    ForEach(section.lines) { line in
                        MenuBarRow(line: line, side: side(line, section.group, next: next))
                    }
                    if section.group == .overdue, list.folded > 0 {
                        MoreRow(count: list.folded, symbol: "chevron.down", help: "Show every overdue task") { withMotion { allOverdue = true } }
                    }
                }
                if list.rest > 0 {
                    MoreRow(count: list.rest, symbol: "arrow.up.forward", help: "Open Today") { MenuBarActions.open(.area(RailTab.today.rawValue)) }
                }
            }
            .padding(.vertical, Theme.Space.xs)
            .animation(Motion.rows, value: list.sections.flatMap { $0.lines.map(\.id) })
        }
        .modifier(MenuBarCard())
    }

    private func caption(_ group: MenuBarDay.Group) -> some View {
        let title = switch group {
        case .overdue: "Overdue"
        case .today: "Today"
        case .anyTime: "Any time"
        }
        return Text(title.uppercased())
            .font(.subheadline.weight(.semibold))
            .tracking(Theme.Card.captionTracking)
            .foregroundStyle(group == .overdue ? Palette.overdue : Palette.caption)
            .frame(height: Theme.MenuBar.caption, alignment: .bottom)
            .padding(.horizontal, Theme.Space.m)
            .accessibilityAddTraits(.isHeader)
    }

    private func side(_ line: MenuBarLine, _ group: MenuBarDay.Group, next: String?) -> MenuBarRow.Side {
        if group == .overdue {
            guard let task = tasks.index?.task(id: line.id), let day = tasks.day(of: task) else { return .none }
            return .late(DateText.short(day: day, task: task))
        }
        guard let start = line.start else { return .none }
        if line.id == next { return .pill(MenuBarWords.pill(start, now: now, time: Clock.time)) }
        return day.isLate(line, at: now) ? .late(Clock.time(start)) : .time(Clock.time(start))
    }
}

private struct MenuBarRow: View {
    enum Side { case none, time(String), late(String), pill(String) }

    @Environment(TasksModel.self) private var tasks
    let line: MenuBarLine
    let side: Side
    @State private var hover = false

    var body: some View {
        let ticked = tasks.isCompleting(line.id)
        HStack(spacing: Theme.MenuBar.gap) {
            if let task = tasks.index?.task(id: line.id) { TaskRing(task: task, size: Theme.MenuBar.check) }
            Button { MenuBarActions.open(.task(line.id)) } label: {
                HStack(spacing: Theme.MenuBar.gap) {
                    Text(MenuBarActions.title(line)).font(.body).strikethrough(ticked).lineLimit(1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    trailing
                }
                .frame(height: Theme.MenuBar.row)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help(MenuBarActions.title(line))
        }
        .opacity(ticked ? Theme.Opacity.card : 1)
        .padding(.horizontal, Theme.Space.m)
        .background(hover ? Palette.selectedRow : .clear)
        .onHover { hover = $0 }
    }

    @ViewBuilder
    private var trailing: some View {
        switch side {
        case .none: EmptyView()
        case .time(let text): Text(text).font(.callout.monospacedDigit()).foregroundStyle(Palette.secondaryText).fixedSize()
        case .late(let text): Text(text).font(.callout.weight(.medium).monospacedDigit()).foregroundStyle(Palette.overdue).fixedSize()
        case .pill(let text):
            Text(text)
                .font(.subheadline.weight(.semibold).monospacedDigit())
                .foregroundStyle(Palette.railSelectedInk)
                .padding(.horizontal, Theme.MenuBar.pillPadding)
                .padding(.vertical, Theme.Space.xxs)
                .background(Palette.railSelected, in: Capsule())
                .fixedSize()
        }
    }
}

/// "12 more": rows that are folded away.
private struct MoreRow: View {
    let count: Int
    let symbol: String
    let help: String
    let action: () -> Void
    @State private var hover = false

    var body: some View {
        Button(action: action) {
            HStack(spacing: Theme.MenuBar.gap) {
                Image(systemName: symbol).font(.subheadline.weight(.semibold)).frame(width: Theme.MenuBar.check)
                Text("\(count) more").font(.callout.monospacedDigit())
            }
            .foregroundStyle(Palette.secondaryText)
            .padding(.horizontal, Theme.Space.m)
            .frame(maxWidth: .infinity, minHeight: Theme.MenuBar.row, alignment: .leading)
            .background(hover ? Palette.selectedRow : .clear)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .onHover { hover = $0 }
        .help(help)
    }
}

private struct ClearCard: View {
    var body: some View {
        HStack(spacing: Theme.MenuBar.gap) {
            Image(systemName: "checkmark.circle.fill").font(.system(size: Theme.MenuBar.check)).foregroundStyle(Palette.onAccent, Palette.done)
            Text("Nothing left for today").foregroundStyle(Palette.secondaryText)
        }
        .padding(.horizontal, Theme.Space.m)
        .frame(maxWidth: .infinity, minHeight: Theme.MenuBar.clearRow, alignment: .leading)
        .padding(.vertical, Theme.Space.xs)
        .modifier(MenuBarCard())
    }
}

/// A card that also clips what scrolls inside it.
struct MenuBarCard: ViewModifier {
    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous)
        content.background(.background).clipShape(shape).overlay(shape.strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }
}

// MARK: Hugging

/// As high as what is in it, scrolling from `height` on, with the rows fading where there are more.
struct MenuBarScroll<Content: View>: View {
    var height = Theme.MenuBar.listHeight
    /// The row it opens at, instead of the first.
    var start: String?
    @ViewBuilder let content: Content
    @State private var more = Edges()

    private struct Edges: Equatable { var above = false, below = false }

    var body: some View {
        AtMost(height: height) {
            ScrollViewReader { proxy in
                ScrollView { content }
                    .scrollIndicators(.hidden)
                    .scrollBounceBehavior(.basedOnSize)
                    .onScrollGeometryChange(for: Edges.self) { g in
                        Edges(above: g.contentOffset.y > 1, below: g.contentSize.height - g.contentOffset.y - g.containerSize.height > 1)
                    } action: { _, edges in more = edges }
                    .onAppear { if let start { proxy.scrollTo(start, anchor: .top) } }
            }
            .mask {
                VStack(spacing: 0) {
                    LinearGradient(colors: [more.above ? .clear : .black, .black], startPoint: .top, endPoint: .bottom).frame(height: Theme.MenuBar.fade / 2)
                    Rectangle()
                    LinearGradient(colors: [.black, more.below ? .clear : .black], startPoint: .top, endPoint: .bottom).frame(height: Theme.MenuBar.fade)
                }
            }
        }
    }
}

/// Its one view at the size it wants, up to a limit. (`frame(maxHeight:)` makes a scroll view take all of it.)
struct AtMost: Layout {
    var width: CGFloat = .infinity
    var height: CGFloat = .infinity

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard let view = subviews.first else { return .zero }
        let room = min(proposal.width ?? .infinity, width)
        let size = view.sizeThatFits(ProposedViewSize(width: room.isFinite ? room : nil, height: nil))
        return CGSize(width: min(size.width, room), height: min(size.height, height))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        subviews.first?.place(at: bounds.origin, proposal: ProposedViewSize(bounds.size))
    }
}

// MARK: Habits

/// A few habits are tiles with their names and fill the row; from four on they are rings beside each other.
private struct MenuBarHabits: View {
    let habits: [HabitRow]

    var body: some View {
        if habits.count <= Theme.MenuBar.habitTiles {
            HStack(spacing: Theme.Space.s) { ForEach(habits, id: \.habit.id) { MenuBarHabit(row: $0, tile: true) } }
                .fixedSize(horizontal: false, vertical: true)
        } else {
            rings
        }
    }

    @ViewBuilder private var rings: some View {
        let columns = min(habits.count, Theme.MenuBar.habitsPerRow)
        let shown = Array(habits.prefix(columns * Theme.MenuBar.habitRows))
        let rows = stride(from: 0, to: shown.count, by: columns).map { Array(shown[$0..<min($0 + columns, shown.count)]) }
        VStack(spacing: Theme.Space.s) {
            ForEach(Array(rows.enumerated()), id: \.offset) { i, row in
                HStack(spacing: 0) {
                    ForEach(row, id: \.habit.id) { habit in
                        MenuBarHabit(row: habit)
                        Spacer(minLength: Theme.Space.xs)
                    }
                    ForEach(row.count..<max(columns, row.count), id: \.self) { _ in
                        Color.clear.frame(width: Theme.MenuBar.habit, height: Theme.MenuBar.habit)
                        Spacer(minLength: Theme.Space.xs)
                    }
                    count.opacity(i == 0 ? 1 : 0).accessibilityHidden(i > 0)
                }
            }
        }
        .padding(.horizontal, Theme.Space.xs + Theme.Space.xxs)
    }

    private var count: some View {
        Button { MenuBarActions.open(.area(RailTab.habits.rawValue)) } label: {
            Text("\(habits.filter(\.doneToday).count)/\(habits.count)")
                .font(.callout.weight(.semibold).monospacedDigit())
                .foregroundStyle(Palette.secondaryText)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .fixedSize()
        .help("Open Habits")
    }
}

/// One click checks in, as on Today; a habit that takes an amount asks for it.
private struct MenuBarHabit: View {
    @Environment(TasksModel.self) private var tasks
    let row: HabitRow
    var tile = false
    @State private var asking = false

    var body: some View {
        let share = row.doneToday ? 1 : row.share
        Button {
            if row.asksAmount { asking = true } else { CheckIns.toggle(tasks.core, habitId: row.habit.id, stamp: tasks.core.todayStamp()) }
        } label: {
            if tile {
                HStack(spacing: Theme.MenuBar.chipGap) {
                    ring(share)
                    Text(row.habit.name).font(.callout.weight(.medium)).lineLimit(2).allowsTightening(true).minimumScaleFactor(0.94).multilineTextAlignment(.leading)
                        .foregroundStyle(row.doneToday ? AnyShapeStyle(Palette.secondaryText) : AnyShapeStyle(.primary))
                }
                .padding(Theme.Space.xs)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                .modifier(MenuBarCard())
                .contentShape(Rectangle())
            } else {
                ring(share).contentShape(Circle())
            }
        }
        .buttonStyle(.plain)
        .help("\(row.habit.name): \(state)")
        .accessibilityLabel("\(row.habit.name), \(state)")
        .popover(isPresented: $asking, arrowEdge: .bottom) { AmountPopover(row: row, stamp: row.todayStamp) { asking = false } }
    }

    private func ring(_ share: Double) -> some View {
        let side = tile ? Theme.MenuBar.habitInTile : Theme.MenuBar.habit
        return ZStack {
            HabitIcon(habit: row.habit, size: side - (Theme.MenuBar.habit - Theme.MenuBar.habitTile), round: true)
            Circle().stroke(Palette.border, lineWidth: Theme.MenuBar.habitRing).padding(Theme.MenuBar.habitRing / 2 + 1)
            Circle().trim(from: 0, to: share)
                .stroke(DrawnArt.tone(HabitIcons.shared.toneFor(h: row.habit)).ink, style: StrokeStyle(lineWidth: Theme.MenuBar.habitRing, lineCap: .round))
                .rotationEffect(.degrees(-90))
                .padding(Theme.MenuBar.habitRing / 2 + 1)
        }
        .frame(width: side, height: side)
        .animation(Motion.pop, value: share)
    }

    private var state: String {
        if row.doneToday { return "done" }
        return row.isNumber && !row.asksAmount ? HabitText.amount(row) : HabitText.plain(row)
    }
}

// MARK: Footer

private struct MenuBarFooter: View {
    @State private var hover = false

    var body: some View {
        HStack(spacing: Theme.Space.xxs) {
            Button { MenuBarActions.openApp() } label: {
                HStack(spacing: Theme.Space.s) {
                    Image(nsImage: NSApp.applicationIconImage).resizable().frame(width: Theme.MenuBar.appIcon, height: Theme.MenuBar.appIcon)
                    Text("Open ZenTask").font(.body.weight(.medium))
                }
                .padding(.leading, Theme.Space.xs)
                .padding(.trailing, Theme.Space.s)
                .frame(height: Theme.IconButton.size)
                .background(hover ? AnyShapeStyle(Palette.border.opacity(Theme.IconButton.hover)) : AnyShapeStyle(.clear),
                            in: RoundedRectangle(cornerRadius: Theme.IconButton.radius, style: .continuous))
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .onHover { hover = $0 }
            Spacer(minLength: Theme.Space.s)
            IconButton(symbol: "timer", help: "Focus") { MenuBarActions.open(.area(RailTab.focus.rawValue)) }
            IconButton(symbol: "gearshape", help: "Settings (⌘,)") { MenuBarActions.openSettings() }
            more
        }
    }

    private var more: some View {
        Menu {
            if let title = WhatsNewTracker.shared.menuTitle {
                Button(title) {
                    MenuBarActions.leave { WhatsNewWindow.show(app: .zenTask, version: AppIdentity.zenTask.version, tracker: .shared) }
                }
                Divider()
            }
            Button("About ZenTask") { MenuBarActions.leave { AboutWindow.show(app: .zenTask, updater: .shared) } }
            Button("Check for Updates…") {
                MenuBarActions.openSettings(.updates)
                Updater.shared.check(userInitiated: true)
            }
            Button("Settings…") { MenuBarActions.openSettings() }.keyboardShortcut(",")
            Divider()
            Button("Quit ZenTask") { NSApp.terminate(nil) }.keyboardShortcut("q")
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
        .help("More")
        .accessibilityLabel("More")
    }
}

/// Where the panel's buttons lead. Each closes the panel first.
@MainActor
enum MenuBarActions {
    static func title(_ line: MenuBarLine) -> String { line.title.isEmpty ? "Untitled" : line.title }

    static func open(_ link: WidgetLink) {
        MenuBarController.shared.close()
        LinkRouter.open(link)
    }

    static func openApp() {
        MenuBarController.shared.close()
        showMainWindow()
    }

    static func leave(_ then: () -> Void) {
        MenuBarController.shared.close()
        NSApp.activate()
        then()
    }

    /// `openSettings` needs a view of a SwiftUI scene, which the panel isn't in: the app menu's own item opens the window.
    static func openSettings(_ pane: SettingsPane? = nil) {
        if let pane { UserDefaults.standard.set(pane.rawValue, forKey: SettingsPane.storageKey) }
        leave {
            guard let menu = NSApp.mainMenu?.items.first?.submenu, let item = menu.items.firstIndex(where: { $0.keyEquivalent == "," }) else { return }
            menu.performActionForItem(at: item)
        }
    }
}
