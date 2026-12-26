import AppShellCore
import SettingsKit
import SwiftUI
import UpdaterKit
@preconcurrency import ZenTaskShared
import UniformTypeIdentifiers

/// The Settings panes, in sidebar order. Raw values are stored (`settings.pane`): add, never rename.
/// `updates` and `about` are the shared app-shell panes; SettingsShell draws them after ZenTask's own.
enum SettingsPane: String, CaseIterable, Identifiable {
    case general, account, ticktick, smartLists, notifications, calendars, dateTime, appearance, hotkeys, habits, updates, about, timeline
    var id: String { rawValue }

    /// Plain names (revamp 2026-12-19); the raw values stay as stored.
    var title: String {
        switch self {
        case .general: "General"
        case .account: "Account & sync"
        case .ticktick: "Import from TickTick"
        case .smartLists: "Lists & smart lists"
        case .notifications: "Reminders"
        case .calendars: "Calendar"
        case .timeline: "Timeline"
        case .dateTime: "Date & Time"
        case .appearance: "Look"
        case .hotkeys: "Keyboard shortcuts"
        case .habits: "Habits"
        case .updates: "Updates"
        case .about: "About"
        }
    }

    /// One line at the top of the pane: what it is for.
    var summary: String {
        switch self {
        case .general, .dateTime: "The app itself: starting up, sounds, dates."
        case .notifications: "When ZenTask notifies you, and what a new task gets by default."
        case .calendars: "Calendars shown next to your tasks, and how the calendar opens."
        case .timeline: "How long tasks take on Today's timeline, and when times are suggested."
        case .habits: "How habits show up and remind you."
        case .smartLists: "What the Lists tab shows, and how new tasks are read."
        case .appearance: "Light or dark, colours, and which tools sit in the rail."
        case .hotkeys: "Keys that work everywhere on this Mac, and inside ZenTask."
        case .account: "Your ZenTask server keeps the Mac and the phone in step."
        case .ticktick: "Copy your TickTick tasks and habits into ZenTask."
        case .updates, .about: ""
        }
    }

    var symbol: String {
        switch self {
        case .general: "gearshape"
        case .account: "person.crop.circle"
        case .ticktick: "square.and.arrow.down"
        case .smartLists: "list.bullet"
        case .notifications: "bell"
        case .calendars: "calendar"
        case .timeline: "calendar.day.timeline.left"
        case .dateTime: "clock"
        case .appearance: "paintpalette"
        case .hotkeys: "command"
        case .habits: "checkmark.circle"
        case .updates: "arrow.down.circle"
        case .about: "info.circle"
        }
    }

    static let storageKey = "settings.pane"

    /// ZenTask's own pages, in sidebar order (Date & Time is part of General now).
    static let own: [SettingsPane] = [.general, .notifications, .calendars, .timeline, .habits, .smartLists, .appearance, .hotkeys,
                                      .account, .ticktick]
}

/// A pane's one-line description above its form.
private struct PaneSummary: ViewModifier {
    let pane: SettingsPane

    func body(content: Content) -> some View {
        content.safeAreaInset(edge: .top, spacing: 0) {
            if !pane.summary.isEmpty {
                Text(pane.summary)
                    .font(.callout)
                    .foregroundStyle(Palette.secondaryText)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, Theme.Space.xl)
                    .padding(.top, Theme.Space.l)
            }
        }
    }
}

/// Settings window (⌘,): app-shell's SettingsShell — ZenTask's panes, then the shared Updates and About —
/// styled with the theme (tinted sidebar icons, theme backgrounds, ZenTask's own selection, fixed size).
struct SettingsView: View {
    @Environment(\.themeColors) private var themeColors
    @AppStorage(SettingsPane.storageKey) private var paneId = SettingsPane.general.rawValue

    var body: some View {
        shell.onAppear {
            if paneId == SettingsPane.dateTime.rawValue { paneId = SettingsPane.general.rawValue }
            Usage.opened("settings") // the Settings window was opened
        }
    }

    private var shell: some View {
        SettingsShell(
            app: .zenTask,
            updater: .shared,
            panes: SettingsPane.own.map { pane in
                SettingsKit.SettingsPane(id: pane.rawValue, title: pane.title, systemImage: pane.symbol) { content(pane).modifier(PaneSummary(pane: pane)) }
            },
            selection: $paneId,
            style: style
        )
    }

    private var style: SettingsShellStyle {
        let colors = themeColors
        return SettingsShellStyle(
            sidebarIconTint: colors.accent,
            detailBackground: colors.background,
            // A themed list background; no List selection, which would draw with the AccentColor asset, not the theme.
            // Sidebar list style, like the task sidebar: its row height and icon size (a plain List draws them small).
            decorateSidebar: { AnyView($0.listStyle(.sidebar).environment(\.sidebarRowSize, .medium).themedListBackground(colors, surface: true)) },
            sidebarRow: { label, selected, select in
                AnyView(label.modifier(SidebarSelect(selected: selected, count: 0, action: select)))
            },
            windowSize: CGSize(width: Theme.Size.settingsSidebar + Theme.Size.settingsWidth, height: Theme.Size.settingsHeight),
            sidebarWidth: Theme.Size.settingsSidebar
        )
    }

    @ViewBuilder
    private func content(_ pane: SettingsPane) -> some View {
        switch pane {
        case .general: GeneralSettings()
        case .account: AccountSettings()
        case .ticktick: TickTickSettings()
        case .smartLists: SmartListSettings()
        case .notifications: NotificationSettings()
        case .calendars: CalendarSettings()
        case .timeline: TimelineSettings()
        case .dateTime: GeneralSettings()
        case .habits: HabitSettings()
        case .appearance: AppearanceSettings()
        case .hotkeys: HotkeySettings()
        case .updates, .about: EmptyView() // drawn by SettingsShell
        }
    }
}

struct AccountSettings: View {
    @Environment(AppModel.self) private var model
    @State private var password = ""

    var body: some View {
        Form {
            Section {
                LabeledContent("Server", value: AppModel.serverHost)
                if model.signedIn {
                    LabeledContent("Status") {
                        if model.syncFailed {
                            ProblemLabel(text: model.syncText)
                        } else {
                            Label(model.syncText, systemImage: "checkmark.icloud").foregroundStyle(.secondary)
                        }
                    }
                    HStack {
                        Button("Sign out", role: .destructive) { model.signOut() }
                        Spacer()
                        Button("Sync now") { model.syncNow() }
                            .keyboardShortcut("r", modifiers: .command)
                    }
                } else {
                    SecureField("Password", text: $password)
                        .onSubmit(signIn)
                    if let error = model.signInError {
                        ProblemLabel(text: error)
                    }
                    HStack {
                        Spacer()
                        if model.signingIn { ProgressView().controlSize(.small) }
                        Button("Sign in", action: signIn)
                            .keyboardShortcut(.defaultAction)
                            .disabled(password.isEmpty || model.signingIn)
                    }
                }
            } header: {
                Text("ZenTask server")
            } footer: {
                Text("Your tasks are stored on this Mac and synced to your own server. Use the password from the server's .env file")
            }
        }
        .formStyle(.grouped)
    }

    private func signIn() {
        let typed = password
        _Concurrency.Task {
            await model.signIn(password: typed)
            if model.signedIn { password = "" }
        }
    }
}

struct TickTickSettings: View {
    @Environment(AppModel.self) private var model
    @State private var cookie = ""
    @State private var choosingCsv = false

    var body: some View {
        @Bindable var model = model
        Form {
            Section {
                if model.hasCookie {
                    LabeledContent("Cookie") {
                        HStack {
                            Label("Saved in Keychain", systemImage: "key")
                                .foregroundStyle(.secondary)
                            Button("Remove", role: .destructive) { model.removeCookie() }
                        }
                    }
                } else {
                    SecureField("Value of the t cookie", text: $cookie)
                        .onSubmit(saveCookie)
                    HStack {
                        Spacer()
                        Button("Save cookie", action: saveCookie)
                            .disabled(cookie.isEmpty)
                    }
                }
            } header: {
                Text("TickTick sign-in")
            } footer: {
                Text("Copy the value of the t cookie from ticktick.com in your browser. The setup guide, section 5, shows where to find it")
            }

            Section("Sync from TickTick") {
                LabeledContent("Last sync", value: Formatting.relative(model.ticktickLastSync))
                if let message = model.ticktickMessage {
                    Label(message, systemImage: "info.circle")
                        .foregroundStyle(.secondary)
                }
                if let error = model.ticktickError {
                    ProblemLabel(text: error)
                }
                HStack {
                    if model.ticktickBusy { ProgressView().controlSize(.small) }
                    Spacer()
                    Button("Check for changes") { _Concurrency.Task { await model.previewTickTick() } }
                        .disabled(!model.hasCookie || model.ticktickBusy)
                    Button("Sync from TickTick") { _Concurrency.Task { await model.applyTickTick(confirmed: false) } }
                        .keyboardShortcut(.defaultAction)
                        .disabled(model.pending == nil || model.ticktickBusy)
                }
            }

            if model.canImportCsv {
                Section {
                    HStack {
                        Spacer()
                        Button("Import CSV backup…") { choosingCsv = true }
                    }
                } header: {
                    Text("CSV backup")
                } footer: {
                    Text("Only for a first import without a cookie. Syncing with the cookie later moves CSV-imported tasks to Trash and brings in TickTick's own copies")
                }
            }
        }
        .formStyle(.grouped)
        .fileImporter(isPresented: $choosingCsv, allowedContentTypes: [.commaSeparatedText, .plainText]) { result in
            if case .success(let url) = result { _Concurrency.Task { await model.importCsv(from: url) } }
        }
        .confirmationDialog(
            "Move \(model.pending.map { Int($0.plan.trashed) } ?? 0) items to Trash?",
            isPresented: $model.confirmMassTrash
        ) {
            Button("Move to Trash", role: .destructive) { _Concurrency.Task { await model.applyTickTick(confirmed: true) } }
            Button("Cancel", role: .cancel) { model.confirmMassTrash = false }
        } message: {
            Text("TickTick no longer returns them. They stay in ZenTask's Trash and can be restored.")
        }
    }

    private func saveCookie() {
        model.saveCookie(cookie)
        cookie = ""
    }
}

/// An error line: the icon carries the warning colour, the text stays primary for contrast.
struct ProblemLabel: View {
    let text: String

    var body: some View {
        Label {
            Text(text)
        } icon: {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
        }
    }
}

/// Settings → Smart lists: which built-in lists the sidebar shows (as TickTick's Smart List settings).
struct SmartListSettings: View {
    @Environment(AppModel.self) private var app
    @AppStorage("quickadd.dates") private var recogniseDates = true
    @State private var modes: [SmartList: String] = [:]

    var body: some View {
        Form {
            Section {
                ForEach(TasksModel.allSmart, id: \.self) { list in
                    Picker(selection: Binding(get: { modes[list] ?? "show" }, set: { mode in
                        app.core.setSmartListMode(list: list, mode: mode)
                        modes[list] = mode
                    })) {
                        Text("Show").tag("show")
                        Text("If not empty").tag("nonempty")
                        Text("Hide").tag("hide")
                    } label: {
                        Label(TasksModel.title(list), systemImage: TasksModel.symbol(list))
                    }
                }
            } header: {
                Text("Smart lists")
            } footer: {
                Text("Your own smart lists are made with the + next to Smart lists in the sidebar. These choices sync to all your devices")
            }
            Section {
                Toggle("Understand dates while typing", isOn: $recogniseDates)
            } header: {
                Text("New tasks")
            } footer: {
                Text("\"tomorrow 9am\" or \"mai 9h\" becomes the task's date. Off: date words stay in the title. #tag, !priority and ~list always work")
            }
        }
        .formStyle(.grouped)
        .onAppear {
            modes = Dictionary(uniqueKeysWithValues: TasksModel.allSmart.map { ($0, app.core.smartListMode(list: $0)) })
        }
    }
}
