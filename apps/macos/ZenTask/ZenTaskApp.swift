import AboutKit
import AppShellCore
import SwiftUI
import TelemetryKit
import UpdaterKit

@main
struct ZenTaskApp: App {
    @State private var model: AppModel
    @State private var tasks: TasksModel
    @State private var calendar: CalendarModel
    @State private var habits: HabitsModel
    @State private var countdowns: CountdownsModel
    @State private var subs: SubsModel
    @State private var panelCalendar: PanelCalendar
    @State private var focus: FocusModel

    init() {
        // Usage analytics first, so Settings → Updates (incl. the snapshots of it) has the Privacy switch.
        if ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil {
            Telemetry.startZenTask()
            TitleBarZone.install() // double-click on the top strip zooms the main window (see TitleBarZone)
        }
        if let dir = ProcessInfo.processInfo.environment["ZENTASK_SNAPSHOT"] {
            Snapshots.render(to: URL(fileURLWithPath: dir))
            exit(0)
        }
        #if DEBUG
        if ProcessInfo.processInfo.environment["ZENTASK_UPDATE_DRYRUN"] != nil {
            let done = DispatchSemaphore(value: 0)
            Task { @MainActor in print(await Updater.shared.dryRun()); done.signal() }
            while done.wait(timeout: .now()) == .timedOut { RunLoop.main.run(until: Date().addingTimeInterval(0.1)) }
            exit(0)
        }
        #endif
        let model = AppModel.live()
        _model = State(initialValue: model)
        let tasks = TasksModel(core: model.core)
        _tasks = State(initialValue: tasks)
        _calendar = State(initialValue: CalendarModel(core: model.core))
        _habits = State(initialValue: HabitsModel(core: model.core))
        _countdowns = State(initialValue: CountdownsModel(core: model.core))
        let subs = SubsModel(core: model.core)
        subs.note = { [weak tasks] text, undo in tasks?.show(text, undo: undo) }
        _subs = State(initialValue: subs)
        _panelCalendar = State(initialValue: PanelCalendar(core: model.core))
        _focus = State(initialValue: FocusModel(core: model.core))
        if ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil {
            let reminders = Reminders(core: model.core)
            tasks.reminders = reminders
            reminders.watchDevices()
            DateMenuPopover.start()
            model.start()
            ScriptRunner.shared.start(core: model.core, reminders: reminders)
            ReminderRunner.shared.start(core: model.core, reminders: reminders, habits: _habits.wrappedValue)
            IntentBridge.tasks = tasks
            IntentBridge.focus = _focus.wrappedValue
            Updater.shared.startAutomaticChecks()
            WhatsNewTracker.showAfterUpdate()
            _focus.wrappedValue.start() // a running pomo keeps ticking and is recorded even before Focus is opened
            HotKeys.shared.start(handlers: [
                .quickAdd: { tasks.start(); QuickAddWindow.shared.show(tasks: tasks) },
                .toggleWindow: { toggleMainWindow() },
            ])
            MenuBarController.shared.start(tasks: tasks, habits: _habits.wrappedValue)
            LinkRouter.start(tasks: tasks)
            WidgetRequestRunner.shared.start(tasks: tasks, signedIn: model.signedIn)
        }
    }

    var body: some Scene {
        WindowGroup(id: "main") {
            MainWindow()
                .environment(model)
                .environment(tasks)
                .environment(calendar)
                .environment(habits)
                .environment(countdowns)
                .environment(subs)
                .environment(panelCalendar)
                .environment(focus)
                .modifier(Themed())
        }
        .defaultSize(width: 1100, height: 720)
        // No title bar: the traffic lights sit over the rail, like the window's own chrome (every area).
        .windowStyle(.hiddenTitleBar)
        .commands { TaskCommands() }

        Settings {
            SettingsView()
                .environment(model)
                .environment(tasks)
                .environment(calendar)
                .environment(subs)
                .modifier(Themed())
        }
    }
}

/// Menu bar: Task menu with keyboard shortcuts.
struct TaskCommands: Commands {
    @FocusedValue(\.focusQuickAdd) private var focusQuickAdd

    var body: some Commands {
        CommandGroup(replacing: .appInfo) {
            Button("About ZenTask") { AboutWindow.show(app: .zenTask, updater: .shared) }
            CheckForUpdatesButton()
            Button("What's New") {
                WhatsNewWindow.show(app: .zenTask, version: AppIdentity.zenTask.version, tracker: .shared)
            }
        }
        CommandGroup(replacing: .newItem) {
            Button("New Task") { focusQuickAdd?() }
                .keyboardShortcut("n")
                .disabled(focusQuickAdd == nil)
        }
    }
}

/// App menu → Check for Updates…: opens Settings → Updates and checks.
private struct CheckForUpdatesButton: View {
    @Environment(\.openSettings) private var openSettings

    var body: some View {
        Button("Check for Updates…") {
            UserDefaults.standard.set(SettingsPane.updates.rawValue, forKey: SettingsPane.storageKey)
            openSettings()
            Updater.shared.check(userInitiated: true)
        }
    }
}

/// Rail + the selected area.
struct MainWindow: View {
    @Environment(\.openWindow) private var openWindow
    @Environment(TasksModel.self) private var tasks
    @Environment(FocusModel.self) private var focusModel
    @Environment(HabitsModel.self) private var habits
    @Environment(SubsModel.self) private var subs
    @State private var tab: RailTab = {
        #if DEBUG
        if let area = ProcessInfo.processInfo.environment["ZENTASK_OPEN_AREA"], let tab = RailTab(rawValue: area) { return tab }
        #endif
        return UserDefaults.standard.string(forKey: RailTab.storageKey).flatMap(RailTab.init(rawValue:)) ?? .today
    }()
    @State private var searching = false

    var body: some View {
        HStack(spacing: 0) {
            AppRail(tab: $tab)
                .ignoresSafeArea(.container, edges: .top) // only the rail reaches under the traffic lights
            Divider().ignoresSafeArea(.container, edges: .top)
            CrossFade(tab) { tab in
                switch tab {
                case .today: TodayView()
                case .calendar: CalendarView()
                case .habits: HabitsView()
                case .subs: SubsView()
                case .rewards: RewardsView()
                case .countdown: CountdownsView()
                case .matrix: MatrixView(openTask: { id in open(nil, id) })
                case .focus: FocusView()
                case .lists: TasksView()
                }
            }
        }
        .onChange(of: tab) { _, t in
            UserDefaults.standard.set(t.rawValue, forKey: RailTab.storageKey)
            Usage.opened(t.feature)
        }
        .modifier(SubSheets())
        .onChange(of: searching) { _, open in if open { Usage.opened("search") } }
        .environment(\.openSearch) { withMotion { searching = true } }
        .environment(\.searchOpen, searching)
        .onAppear {
            Usage.opened(tab.feature) // the area the window opens on
            IntentBridge.openArea = { tab = $0 }
            IntentBridge.openHabit = { id in
                habits.selection = id
                habits.reviewing = false
                UserDefaults.standard.set(HabitView.list.rawValue, forKey: HabitView.storageKey)
                tab = .habits
            }
            let open = openWindow
            MainWindowOpener.open = { open(id: "main") }
            IntentBridge.openSmart = { tasks.sidebar = .smart($0) }
            LinkRouter.show = show
            LinkRouter.windowReady()
        }
        .environment(\.openTask) { id in open(nil, id) }
        .environment(\.startFocus) { id in
            tab = .focus
            if focusModel.phase == .idle { focusModel.mode = .pomo; focusModel.begin(task: id) } else { focusModel.taskId = id }
        }
        .overlay(alignment: .top) {
            if searching {
                ZStack(alignment: .top) {
                    Color.black.opacity(Theme.Opacity.scrim).ignoresSafeArea()
                        .onTapGesture { withMotion { searching = false } }
                    SearchOverlay(open: { item, id in open(item, id) }, openArea: { tab = $0 }, close: { withMotion { searching = false } })
                        .padding(.top, Theme.Search.topInset)
                }
                .transition(.opacity)
            }
        }
    }

    /// A `zentask://` link, whatever area is open.
    private func show(_ link: WidgetLink) {
        switch link {
        case .task(let id): open(nil, id)
        case .area(let name): if let area = RailTab(rawValue: name) { tab = area }
        case .week: open(.smart(.next7Days), nil)
        case .habit(let id): IntentBridge.openHabit?(id)
        case .newHabit:
            tab = .habits
            habits.sheet = .new
        case .wait(let id):
            IntentBridge.openHabit?(id)
            _Concurrency.Task { await habits.wait(id) }
        case .subscription(let id, let cancel):
            tab = .subs
            guard let sub = tasks.core.subscriptions.sub(id: id) else { return } // deleted since
            subs.selection = id
            if sub.cancelledOn != nil { subs.showsCancelled = true } else if cancel { subs.sheet = .cancel(id) }
        case .add: break // only the card, no window (LinkRouter)
        }
    }

    /// Shows a list (and a task in it) in the Lists area.
    private func open(_ item: SidebarItem?, _ taskId: String?) {
        tab = .lists
        if let taskId {
            tasks.reveal(taskId)
        } else if let item {
            tasks.sidebar = item
        }
    }
}
