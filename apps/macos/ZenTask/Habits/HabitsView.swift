import SwiftUI
@preconcurrency import ZenTaskShared

/// The Habits area (rail ⌘3): the same habits as a List, a Day board in three columns or a Gallery of cards, always with
/// the selected habit's details on the right; and the week or month in Review.
struct HabitsView: View {
    @Environment(HabitsModel.self) private var habits
    @Environment(TasksModel.self) private var tasks
    @AppStorage(HabitView.storageKey) private var view = HabitView.list
    @State private var width: CGFloat = 0

    var body: some View {
        Group {
            if habits.reviewing {
                HabitReviewView()
            } else if habits.rows.isEmpty {
                VStack(spacing: 0) {
                    HabitsHeader(view: $view).padding(.horizontal, Theme.Habits.edge).padding(.top, Theme.Habits.edge)
                    ContentUnavailableView {
                        Label("No habits yet", systemImage: "checkmark.circle")
                    } actions: {
                        Button("New habit") { habits.sheet = .new }.buttonStyle(.borderedProminent)
                    }
                }
            } else {
                HStack(spacing: 0) {
                    Group {
                        switch view {
                        case .list: HabitListView(view: $view)
                        case .day: HabitDayView(view: $view)
                        case .gallery: HabitGalleryView(view: $view)
                        }
                    }
                    .animation(Motion.fade, value: view)
                    .frame(minWidth: Theme.Habits.listMin, maxWidth: .infinity)
                    Divider().ignoresSafeArea(.container, edges: .top)
                    Group {
                        if let row = habits.selected {
                            HabitDetailPane(row: row)
                                .id(row.habit.id)
                                .transition(.opacity)
                        } else {
                            ContentUnavailableView("No habit selected", systemImage: "checkmark.circle")
                        }
                    }
                    .frame(width: detailWidth)
                    .animation(Motion.fade, value: habits.selected?.habit.id)
                }
                .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .animation(Motion.fade, value: habits.reviewing)
        .onAppear { habits.start(); habits.setVisible(true) }
        .onDisappear { habits.setVisible(false) }
        .modifier(HabitSheets(tasks: tasks))
    }

    /// The same in all three views; a small window gives the board its room first.
    private var detailWidth: CGFloat {
        width == 0 ? Theme.Habits.detailWidth : min(Theme.Habits.detailWidth, max(Theme.Habits.detailMin, width - Theme.Habits.boardWidth))
    }
}

extension View {
    /// ↑/↓ (or ←/→) pick a habit in the order it is shown, Space checks it in.
    func habitKeys(_ habits: HabitsModel, back: KeyEquivalent = .upArrow, on: KeyEquivalent = .downArrow, order: @escaping () -> [String]) -> some View {
        focusable()
            .focusEffectDisabled()
            .onKeyPress(on) { habits.moveSelection(1, in: order()); return .handled }
            .onKeyPress(back) { habits.moveSelection(-1, in: order()); return .handled }
            .onKeyPress(.space) {
                guard let row = habits.selected, !row.archived, !row.asksAmount, !row.kind.isAvoid else { return .ignored }
                habits.tap(row, stamp: habits.today)
                return .handled
            }
    }

    /// The outline of the habit shown on the right.
    func habitCardEdge(selected: Bool) -> some View {
        overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous)
            .strokeBorder(selected ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.border), lineWidth: selected ? Theme.Card.selected : Theme.Card.border))
            .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// The editor sheet and the delete question, wherever habits are shown.
private struct HabitSheets: ViewModifier {
    @Environment(HabitsModel.self) private var habits
    let tasks: TasksModel

    func body(content: Content) -> some View {
        content
            .sheet(item: Binding(get: { habits.sheet }, set: { habits.sheet = $0 })) { sheet in
                HabitEditor(editing: sheet).environment(habits).environment(tasks)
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

/// Title, coins, the view switch, Review and "+": the same on all three views.
struct HabitsHeader: View {
    @Environment(HabitsModel.self) private var habits
    @Binding var view: HabitView

    var body: some View {
        AreaHeader(title: "Habits", subtitle: Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide))) {
            Button { IntentBridge.openArea?(.rewards) } label: { CoinPill(text: habits.coins.formatted()) }
                .buttonStyle(.plain)
                .help("Rewards (⌘8)")
                .accessibilityLabel("\(habits.coins) coins, open Rewards")
            SegmentBar(items: [
                .init(value: .list, title: "List", symbol: "rectangle.grid.1x2"),
                .init(value: .day, title: "Day", symbol: "rectangle.split.3x1"),
                .init(value: .gallery, title: "Gallery", symbol: "square.grid.2x2"),
            ], selection: $view)
            IconButton(symbol: "chart.bar", help: "Review") {
                Usage.opened("habit_review")
                habits.reviewing = true
            }
            AddButton(help: "New habit") { habits.sheet = .new }
        }
    }
}

/// Everything a habit can do, for its context menus and the detail's "…".
struct HabitMenu: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    var body: some View {
        let habit = row.habit
        if !row.archived {
            if row.kind == .build || row.kind == .chore {
                Button(row.skippedToday ? "Undo skip" : "Skip today", systemImage: "forward.end") { habits.toggleSkipToday(row) }.disabled(row.doneToday)
                if !habit.tiny.isEmpty, !row.doneToday { Button("Tiny version: \(habit.tiny)", systemImage: "leaf") { habits.tiny(row) } }
            }
            if row.isNumber, row.todayValue > 0 { Button("Clear today", systemImage: "xmark.circle") { habits.clear(row, stamp: row.todayStamp) } }
        }
        Button("Edit…", systemImage: "pencil") { habits.sheet = .edit(habit.id) }
        Button("Remind me…", systemImage: "bell") { habits.sheet = .remind(habit.id) }.disabled(row.kind.isAvoid)
        Button(habit.archivedAt == nil ? "Archive" : "Unarchive", systemImage: habit.archivedAt == nil ? "archivebox" : "tray.and.arrow.up") { habits.archive(habit) }
        Divider()
        Button("Delete…", systemImage: "trash", role: .destructive) { habits.confirmDelete = habit }
    }
}

/// "I slipped" / "Undo" for a quit habit, "+ 5 min" for a limit.
struct AvoidButton: View {
    @Environment(HabitsModel.self) private var habits
    let row: HabitRow

    var body: some View {
        if row.kind == .quit {
            Button(row.slippedToday ? "Undo" : "I slipped") { habits.tap(row, stamp: row.todayStamp) }
                .buttonStyle(HabitButtonStyle())
                .help(row.slippedToday ? "Today stayed clean after all" : "Count today as a slip")
        } else {
            Button("+ " + HabitText.step(row.habit)) { habits.tap(row, stamp: row.todayStamp) }
                .buttonStyle(HabitButtonStyle())
                .contextMenu {
                    if row.todayValue > 0 { Button("Clear today", systemImage: "xmark.circle") { habits.clear(row, stamp: row.todayStamp) } }
                }
                .help("Add to today")
        }
    }
}
