import SwiftUI
@preconcurrency import ZenTaskShared

/// Main areas of the app, switched from the rail (spec 2026-12-19 §2). Today, Calendar, Habits, Subs and Lists are always
/// there; Rewards, Countdown, Focus and Matrix are tools at the rail's bottom that Settings → Look can hide.
enum RailTab: String, Hashable, CaseIterable {
    case today, calendar, habits, rewards, lists, countdown, focus, matrix
    case subs = "subscriptions"

    /// The old Tasks area is Lists now (intents and tests still say `.tasks`).
    static let tasks = RailTab.lists

    /// Pulse `feature_opened` id (same as the Android tabs/tools); a dashboard key, never rename.
    var feature: String {
        switch self {
        case .today: "today"
        case .calendar: "calendar"
        case .habits: "habits"
        case .rewards: "rewards"
        case .lists: "lists"
        case .countdown: "countdown"
        case .focus: "focus"
        case .matrix: "matrix"
        case .subs: SubUsage.shared.PAGE
        }
    }

    var title: String {
        switch self {
        case .today: "Today"
        case .calendar: "Calendar"
        case .habits: "Habits"
        case .rewards: "Rewards"
        case .lists: "Lists"
        case .countdown: "Countdown"
        case .matrix: "Matrix"
        case .focus: "Focus"
        case .subs: "Subs"
        }
    }

    var symbol: String {
        switch self {
        case .today: "sun.max"
        case .calendar: "calendar"
        case .habits: "checkmark.circle"
        case .rewards: "gift"
        case .lists: "list.bullet"
        case .countdown: "hourglass"
        case .matrix: "square.grid.2x2"
        case .focus: "timer"
        case .subs: "creditcard"
        }
    }

    /// The main areas, labelled at the top of the rail.
    static let main: [RailTab] = [.today, .calendar, .habits, .subs, .lists]
    /// Icon-only tools at the bottom.
    static let tools: [RailTab] = [.rewards, .countdown, .focus, .matrix]

    /// Settings → Look can hide the tools; the main areas always show.
    var canHide: Bool { Self.tools.contains(self) }
    /// Stored keys from before the revamp (`features.countdown` …): add, never rename.
    var featureKey: String { "features.\(rawValue)" }
    var isShown: Bool { !canHide || (UserDefaults.standard.object(forKey: featureKey) as? Bool ?? true) }

    /// Name and key, as its tooltip says it.
    var help: String { "\(self == .subs ? "Subscriptions" : title) (⌘\(String(shortcut.character)))" }

    var shortcut: KeyEquivalent {
        switch self {
        case .today: "1"
        case .calendar: "2"
        case .habits: "3"
        case .lists: "4"
        case .countdown: "5"
        case .focus: "6"
        case .matrix: "7"
        // Added later: the others keep their numbers.
        case .rewards: "8"
        case .subs: "9"
        }
    }

    /// UserDefaults: the area shown last, opened again at launch.
    static let storageKey = "main.area"
}

/// The rail on the window's left edge: the main areas as icon + label, the tools as icons at the bottom,
/// then Settings. Above the tools: Search (⌘K, ⌘P) and Sync (⌘S; red when it needs attention, details in its tooltip).
struct AppRail: View {
    @Environment(AppModel.self) private var app
    /// Re-render when a tool is shown or hidden in Settings.
    @AppStorage("features.countdown") private var f1 = true
    @AppStorage("features.matrix") private var f2 = true
    @AppStorage("features.focus") private var f3 = true
    @AppStorage("features.rewards") private var f4 = true
    @Environment(\.themeColors) private var themeColors
    @Environment(\.openSettings) private var openSettings
    @Environment(\.openSearch) private var openSearch
    @Binding var tab: RailTab

    private var warning: Bool { app.syncFailed || !app.signedIn }

    private func sync() {
        if app.signedIn { app.syncNow(); return }
        UserDefaults.standard.set(SettingsPane.account.rawValue, forKey: SettingsPane.storageKey)
        openSettings()
    }

    var body: some View {
        VStack(spacing: Theme.Space.xs) {
            ForEach(RailTab.main, id: \.self) { item in
                RailItem(tab: item, selected: tab == item) { tab = item }
            }
            Spacer(minLength: Theme.Space.l)
            RailIcon(symbol: "magnifyingglass", title: "Search (⌘K or ⌘P)", selected: false, action: openSearch)
                .keyboardShortcut("k", modifiers: .command)
                // A button takes one shortcut; this one only carries the second.
                .background { Button("Search", action: openSearch).keyboardShortcut("p", modifiers: .command).hidden().accessibilityHidden(true) }
            RailIcon(symbol: warning ? "exclamationmark.arrow.triangle.2.circlepath" : "arrow.triangle.2.circlepath",
                     title: app.signedIn ? "Sync now (⌘S) · \(app.syncText)" : "Not signed in. Open Settings", selected: false, warning: warning, spinning: app.syncing, action: sync)
                .keyboardShortcut("s", modifiers: .command)
            ForEach(RailTab.tools.filter { $0.isShown || $0 == tab }, id: \.self) { item in
                RailIcon(symbol: item.symbol, title: item.title, help: item.help, selected: tab == item) { tab = item }
                    .keyboardShortcut(item.shortcut, modifiers: .command)
            }
            Rectangle().fill(Palette.border).frame(width: Theme.Rail.dividerWidth, height: 1).padding(.vertical, Theme.Space.xs)
            SettingsLink {
                Image(systemName: "gearshape")
                    .font(.system(size: Theme.Rail.toolIcon))
                    .foregroundStyle(Palette.railInk)
                    .frame(width: Theme.Rail.toolHit, height: Theme.Rail.toolHit)
                    .contentShape(RoundedRectangle(cornerRadius: Theme.Rail.toolRadius, style: .continuous))
            }
            .buttonStyle(.plain)
            .help("Settings")
        }
        .padding(.top, Theme.Rail.topInset)
        .padding(.bottom, Theme.Space.m)
        .frame(width: Theme.Rail.width)
        .frame(maxHeight: .infinity)
        .background(themeColors.surface ?? Color(nsColor: .underPageBackgroundColor))
    }
}

/// A main area: icon over a small label, the selected one on an accent-tinted pill.
private struct RailItem: View {
    let tab: RailTab
    let selected: Bool
    let action: () -> Void
    @Environment(\.themeColors) private var themeColors

    var body: some View {
        Button(action: action) {
            VStack(spacing: Theme.Space.xxs + 1) {
                Image(systemName: tab.symbol)
                    .font(.system(size: Theme.Rail.icon))
                    .frame(height: Theme.Rail.icon + 2)
                Text(tab.title)
                    .font(.caption2.weight(selected ? .semibold : .regular))
                    .lineLimit(1)
            }
            .foregroundStyle(selected ? AnyShapeStyle(railInk) : AnyShapeStyle(Palette.railInk))
            .frame(width: Theme.Rail.itemWidth)
            .padding(.vertical, Theme.Space.s - 1)
            .background(
                RoundedRectangle(cornerRadius: Theme.Rail.radius, style: .continuous)
                    .fill(selected ? AnyShapeStyle(railPill) : AnyShapeStyle(.clear))
            )
            .contentShape(RoundedRectangle(cornerRadius: Theme.Rail.radius, style: .continuous))
        }
        .buttonStyle(.plain)
        .keyboardShortcut(tab.shortcut, modifiers: .command)
        .help(tab.help)
        .accessibilityLabel(tab.title)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    /// ZenTask's own looks (palette themes, Classic) use their palette's pill colours; other themes tint with their accent.
    private var hasPalette: Bool { themeColors.paletteId != nil }
    private var railPill: Color { hasPalette ? Palette.railSelected : themeColors.accent.opacity(Theme.Opacity.pill) }
    private var railInk: Color { hasPalette ? Palette.railSelectedInk : themeColors.accent }
}

/// A tool, Search or Sync: icon only, with a tooltip.
private struct RailIcon: View {
    let symbol: String
    let title: String
    var help: String? = nil
    let selected: Bool
    var warning = false
    var spinning = false
    let action: () -> Void
    @Environment(\.themeColors) private var themeColors

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: Theme.Rail.toolIcon))
                .symbolEffect(.rotate, isActive: spinning && !Motion.reduced)
                .foregroundStyle(warning ? AnyShapeStyle(Palette.high) : selected ? AnyShapeStyle(themeColors.accent) : AnyShapeStyle(Palette.railInk))
                .frame(width: Theme.Rail.toolHit, height: Theme.Rail.toolHit)
                .background(
                    RoundedRectangle(cornerRadius: Theme.Rail.toolRadius, style: .continuous)
                        .fill(selected ? AnyShapeStyle(themeColors.accent.opacity(Theme.Opacity.chip)) : AnyShapeStyle(.clear))
                )
                .contentShape(RoundedRectangle(cornerRadius: Theme.Rail.toolRadius, style: .continuous))
        }
        .buttonStyle(.plain)
        .help(help ?? title)
        .accessibilityLabel(title)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
