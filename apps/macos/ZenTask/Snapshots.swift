import AppKit
import SwiftUI
@preconcurrency import ZenTaskShared

/// `ZENTASK_SNAPSHOT=<dir> ZenTask.app/Contents/MacOS/ZenTask` renders every screen in light and dark
/// to PNGs (offscreen, in-memory database, no Keychain) and exits. Used by the design check.
@MainActor
enum Snapshots {
    static func render(to dir: URL) {
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        // The task shots show the Lists area; Today has its own shots.
        UserDefaults.standard.set(RailTab.lists.rawValue, forKey: RailTab.storageKey)
        let model = AppModel(core: ZenTaskCore.companion.open(dbPath: nil),
                             keychain: Keychain(service: "com.vuhpquang.zentask.snapshot", directory: FileManager.default.temporaryDirectory.appendingPathComponent("zt-snapshot-secrets")))
        let tasks = TasksModel(core: model.core)
        let panel = PanelCalendar(core: model.core)
        let focusDefaults = UserDefaults(suiteName: "zt.snapshot.focus")!
        focusDefaults.removePersistentDomain(forName: "zt.snapshot.focus")
        let focus = FocusModel(core: model.core, defaults: focusDefaults)
        let settings: [(String, AnyView, CGSize)] = [
            ("settings-account", AnyView(AccountSettings().frame(width: Theme.Size.settingsWidth)), CGSize(width: 540, height: 300)),
            ("settings-ticktick", AnyView(TickTickSettings().frame(width: Theme.Size.settingsWidth)), CGSize(width: 540, height: 520)),
            ("settings-smartlists", AnyView(SmartListSettings().frame(width: Theme.Size.settingsWidth)), CGSize(width: 540, height: 480)),
        ]
        for (name, view, size) in settings { both(view.environment(model), size: size, name: name, dir: dir) }
        both(AnyView(NotificationSettings().frame(width: Theme.Size.settingsWidth)).environment(model).environment(tasks), size: CGSize(width: 540, height: 760), name: "settings-notifications", dir: dir)
        wait { await tasks.reload() }
        both(AnyView(MainWindow()).environment(model).environment(tasks).environment(panel).environment(focus), size: windowSize, name: "tasks-empty", dir: dir)

        calendarShots(model, tasks, dir: dir)
        habitShots(model, tasks, dir: dir)
        todayShots(model, tasks, panel: panel, focus: focus, dir: dir)
        // Date popover: from the sample data when there is a dated task, else a sample one (no personal CSV needed).
        if let dated = tasks.index?.allTasks.first(where: { $0.dueDate != nil && $0.isOpen }) ?? sampleDatedTask(model, tasks) {
            both(AnyView(DueEditor(task: dated)).environment(tasks), size: CGSize(width: Theme.Detail.datePopoverWidth, height: 900), name: "date-popover", dir: dir)
        }
        if let csv = sampleCsv() {
            let core = model.core
            wait { _ = try? await core.importCsv(text: csv) }
            wait { await tasks.reload() }
            let shots: [(String, SidebarItem)] = [("tasks-inbox", .smart(.inbox)), ("tasks-all", .smart(.all)), ("tasks-completed", .smart(.completed))]
            for (name, item) in shots {
                tasks.sidebar = item
                wait { await tasks.settle() }
                both(AnyView(MainWindow()).environment(model).environment(tasks).environment(panel).environment(focus), size: windowSize, name: name, dir: dir)
            }
            if let project = tasks.listProjects.first(where: { $0.viewMode == "kanban" }) ?? tasks.listProjects.first {
                tasks.sidebar = .project(project.id)
                wait { await tasks.settle() }
                both(AnyView(MainWindow()).environment(model).environment(tasks).environment(panel).environment(focus), size: windowSize, name: "tasks-list", dir: dir)
            }
            tasks.sheet = nil
            for (name, view) in [("sheet-list", AnyView(ListEditor(project: nil))), ("sheet-filter", AnyView(FilterEditor(filter: nil)))] {
                both(view.environment(model).environment(tasks), size: CGSize(width: 480, height: 620), name: name, dir: dir)
            }
            let md = "# Trip to Đà Lạt\nPack **light**, check the _weather_ and `booking.pdf`.\n- Passport\n  - Copy in [Drive](https://drive.google.com)\n- [x] Visa\n- [ ] Tickets\n1. Book hotel\n2. Taxi\n> Leave by 6am\n```\nflight VN123\n```"
            both(AnyView(MarkdownNotes(text: md, toggle: { _ in }).padding(Theme.Space.l)), size: CGSize(width: 420, height: 420), name: "markdown-notes", dir: dir)
            if model.core.placeActions.list().isEmpty {
                _ = model.core.placeActions.create(name: "", kind: "home", latitude: 10.7769, longitude: 106.7009, radius: 150, wifi: ["HomeNet"])
                _ = model.core.placeActions.create(name: "Office", kind: "work", latitude: 10.78, longitude: 106.70, radius: 200, wifi: [])
            }
            both(AnyView(PlacesSheet()).environment(model).environment(tasks), size: CGSize(width: Theme.Places.width, height: Theme.Places.height), name: "sheet-places", dir: dir)
            both(AnyView(MenuBarPanel()).environment(model).environment(tasks), size: CGSize(width: Theme.MenuBar.width, height: 560), name: "menubar", dir: dir)
            both(AnyView(PlanDayView()).environment(model).environment(tasks), size: CGSize(width: Theme.PlanDay.width, height: Theme.PlanDay.height), name: "sheet-planday", dir: dir)
            both(AnyView(MatrixView(openTask: { _ in })).environment(model).environment(tasks), size: windowSize, name: "matrix", dir: dir)
            let now = Int64(Date.now.timeIntervalSince1970 * 1000)
            let sampleTask = tasks.index?.allTasks.first { $0.isOpen }?.id
            for (ago, length, kind) in [(200, 25, "pomo"), (150, 25, "pomo"), (60, 40, "stopwatch"), (1500, 25, "pomo")] {
                let start = now - Int64(ago) * 60_000
                _ = model.core.focusActions.record(start: start, end: start + Int64(length) * 60_000, kind: kind, taskId: sampleTask, note: "")
            }
            wait { await focus.reload() }
            both(AnyView(FocusView()).environment(model).environment(tasks).environment(focus), size: windowSize, name: "focus", dir: dir)
            
            if let sample = tasks.index?.allTasks.first(where: { !$0.content.isEmpty && $0.isOpen }) {
                both(AnyView(TaskQuickEditor(taskId: sample.id)).environment(tasks), size: CGSize(width: 440, height: 320), name: "calendar-task-card", dir: dir)
            }
            both(AnyView(HotkeySettings().frame(width: Theme.Size.settingsWidth)), size: CGSize(width: 540, height: 560), name: "settings-hotkeys", dir: dir)
            both(AnyView(SearchOverlay(open: { _, _ in }, openArea: { _ in }, close: {})).environment(tasks), size: CGSize(width: 600, height: 340), name: "search", dir: dir)
            both(AnyView(AppearanceSettings().frame(width: Theme.Size.settingsWidth)), size: CGSize(width: 540, height: 1000), name: "settings-appearance", dir: dir)
            both(AnyView(GeneralSettings().frame(width: Theme.Size.settingsWidth)).environment(CalendarModel(core: model.core)), size: CGSize(width: 540, height: 760), name: "settings-general", dir: dir)
            // The whole Settings window (app-shell's SettingsShell with ZenTask's style), incl. the shared panes.
            let shellCalendar = CalendarModel(core: model.core)
            for pane in SettingsPane.own + [.updates, .about] {
                UserDefaults.standard.set(pane.rawValue, forKey: SettingsPane.storageKey)
                both(AnyView(SettingsView().environment(model).environment(tasks).environment(shellCalendar).modifier(Themed())),
                     size: CGSize(width: Theme.Size.settingsSidebar + Theme.Size.settingsWidth, height: Theme.Size.settingsHeight),
                     name: "settings-shell-\(pane.rawValue)", dir: dir)
            }
            UserDefaults.standard.set(SettingsPane.general.rawValue, forKey: SettingsPane.storageKey)
            let cal0 = CalendarModel(core: model.core)
            // Light render = the light look, dark render = the dark look.
            for (lightId, darkId) in [("slate", "ocean"), ("warm", "mocha"), ("sage", "dim"), ("plum", "ocean"), ("default", "default"), ("dracula", "dracula"), ("nord", "nord")] {
                UserDefaults.standard.set(lightId, forKey: AppTheme.lightKey)
                UserDefaults.standard.set(darkId, forKey: AppTheme.darkKey)
                let themeId = lightId == darkId ? lightId : "\(lightId)-\(darkId)"
                both(AnyView(MainWindow().modifier(Themed())).environment(model).environment(tasks).environment(panel).environment(focus), size: windowSize, name: "theme-\(themeId)", dir: dir)
                both(AnyView(SettingsView().modifier(Themed())).environment(model).environment(tasks).environment(cal0), size: CGSize(width: Theme.Size.settingsSidebar + Theme.Size.settingsWidth, height: Theme.Size.settingsHeight), name: "settings-\(themeId)", dir: dir)
            }
            UserDefaults.standard.removeObject(forKey: AppTheme.lightKey)
            UserDefaults.standard.removeObject(forKey: AppTheme.darkKey)
            NSApp.appearance = nil
            tasks.sidebar = .smart(.all)
            wait { await tasks.settle() }
            if let checklist = tasks.sections.flatMap(\.rows).first(where: { $0.checklistTotal > 0 }) ?? tasks.sections.first?.rows.first {
                tasks.selection = checklist.task.id
                both(AnyView(MainWindow()).environment(model).environment(tasks).environment(panel).environment(focus), size: windowSize, name: "tasks-detail", dir: dir)
                UserDefaults.standard.set("nord", forKey: AppTheme.lightKey)
                UserDefaults.standard.set("nord", forKey: AppTheme.darkKey)
                both(AnyView(MainWindow().modifier(Themed())).environment(model).environment(tasks).environment(panel).environment(focus), size: windowSize, name: "theme-nord-selected", dir: dir)
                UserDefaults.standard.removeObject(forKey: AppTheme.lightKey)
                UserDefaults.standard.removeObject(forKey: AppTheme.darkKey)
                NSApp.appearance = nil
                // List grouped by list with one group folded, and the calendar panel open.
                let cal = CalendarModel(core: model.core)
                tasks.setOptions(tasks.options.with(sort: "priority", group: "list"))
                wait { await tasks.settle() }
                if let second = tasks.sections.dropFirst().first { tasks.toggleCollapsed(second, in: tasks.sidebar.storageKey) }
                tasks.showCalendarPanel = true
                wait { await panel.cal.reload() }
                both(AnyView(MainWindow()).environment(model).environment(tasks).environment(panel).environment(focus).environment(cal), size: CGSize(width: 1500, height: 820), name: "tasks-panel", dir: dir)
                tasks.showCalendarPanel = false
                for mode in ["kanban", "timeline"] {
                    tasks.setOptions(tasks.options.with(view: mode))
                    wait { await tasks.settle() }
                    both(AnyView(MainWindow()).environment(model).environment(tasks).environment(panel).environment(focus), size: CGSize(width: 1400, height: 760), name: "view-\(mode)", dir: dir)
                }
                tasks.setOptions(tasks.options.with(view: ""))
                tasks.showingSummary = true
                both(AnyView(MainWindow()).environment(model).environment(tasks).environment(panel).environment(focus), size: windowSize, name: "summary", dir: dir)
                tasks.showingSummary = false
                if let index = tasks.index {
                    both(AnyView(StatsView(preloaded: model.core.productivity(index: index)).modifier(Themed())).environment(model).environment(tasks), size: CGSize(width: 520, height: 720), name: "stats", dir: dir)
                }
                if let second = tasks.sections.dropFirst().first { tasks.toggleCollapsed(second, in: tasks.sidebar.storageKey) }
                tasks.setOptions(tasks.options.with(sort: "", group: ""))
            }
        }
    }

    /// Week and month with a few sample events (offscreen, in-memory core only).
    private static func calendarShots(_ model: AppModel, _ tasks: TasksModel, dir: URL) {
        let core = model.core
        let cal = CalendarModel(core: core)
        let day = Calendar.current.startOfDay(for: .now)
        SampleData.shared.addCalendar(core: core, dayStart: Int64(day.timeIntervalSince1970 * 1000))
        wait { await tasks.reload(); await cal.reload() }
        // A task's end being dragged, and the Undo toast after the release.
        cal.mode = .day
        wait { await cal.reload() }
        if let placed = cal.days.first?.timed.first(where: { $0.entry.kind == "task" && !$0.entry.done }), let shown = cal.days.first {
            let own = MinuteSpan(start: placed.startMinute, end: placed.endMinute)
            cal.resize = .init(id: placed.entry.id, dayStart: shown.dayStart, original: own, span: SpanDrag.shared.end(span: own, delta: 45))
            tasks.show("10:30 – 11:45", undo: {})
            both(AnyView(CalendarView()).environment(model).environment(tasks).environment(cal).environment(PanelCalendar(core: core)), size: windowSize, name: "calendar-resize", dir: dir)
            cal.resize = nil
            tasks.note = nil
        }
        for mode in [CalendarModel.Mode.week, .month, .agenda] {
            cal.mode = mode
            wait { await cal.reload() }
            both(AnyView(CalendarView()).environment(model).environment(tasks).environment(cal).environment(PanelCalendar(core: core)), size: windowSize, name: "calendar-\(mode.rawValue.lowercased())", dir: dir)
        }
        both(AnyView(CalendarSettings().frame(width: Theme.Size.settingsWidth)).environment(model).environment(cal), size: CGSize(width: 540, height: 420), name: "settings-calendars", dir: dir)
        cal.mode = .week
        wait { await cal.reload() }
        UserDefaults.standard.set(true, forKey: "calendar.showSideBar")
        both(AnyView(CalendarView()).environment(model).environment(tasks).environment(cal).environment(PanelCalendar(core: core)), size: CGSize(width: 1400, height: 760), name: "calendar-sidebar", dir: dir)
        UserDefaults.standard.removeObject(forKey: "calendar.showSideBar")
        both(AnyView(CalendarViewOptionsSheet()).environment(cal), size: CGSize(width: 520, height: 700), name: "sheet-calendar-options", dir: dir)
        // Modern style with icons and a second time zone.
        let plain = cal.viewOptions
        cal.setViewOptions(plain.with(itemStyle: "modern", extraZone: "Asia/Tokyo"))
        wait { await cal.reload() }
        both(AnyView(CalendarView()).environment(model).environment(tasks).environment(cal).environment(PanelCalendar(core: core)), size: windowSize, name: "calendar-modern", dir: dir)
        cal.setViewOptions(plain)
        wait { await cal.reload() }
        cal.mode = .year
        wait { await cal.reload() }
        both(AnyView(CalendarView()).environment(model).environment(tasks).environment(cal).environment(PanelCalendar(core: core)), size: windowSize, name: "calendar-year", dir: dir)
        cal.mode = .week
        wait { await cal.reload() }
        // A range being dragged out at 10:00–11:30 on the third day.
        if cal.days.count > 2 { cal.newRange = .init(dayStart: cal.days[2].dayStart, start: 600, end: 690) }
        both(AnyView(CalendarView()).environment(model).environment(tasks).environment(cal).environment(PanelCalendar(core: core)), size: windowSize, name: "calendar-new-range", dir: dir)
        cal.newRange = nil
    }

    /// Habits and countdowns with sample data (in-memory core only).
    private static func habitShots(_ model: AppModel, _ tasks: TasksModel, dir: URL) {
        let core = model.core
        let habits = HabitsModel(core: core)
        let countdowns = CountdownsModel(core: core)
        let read = core.habitActions.create(name: "Read 20 pages", icon: "📚", color: "#5B5FE9", type: "BOOLEAN", goal: 1, step: 1, unit: "", repeatRule: "RRULE:FREQ=DAILY;INTERVAL=1")
        let water = core.habitActions.create(name: "Drink water", icon: nil, color: "#3B82F6", type: "REAL", goal: 8, step: 1, unit: "cups", repeatRule: "RRULE:FREQ=DAILY;INTERVAL=1")
        _ = core.habitActions.create(name: "Gym", icon: nil, color: "#EC4899", type: "BOOLEAN", goal: 1, step: 1, unit: "", repeatRule: "RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR")
        _ = core.habitActions.create(name: "Meditate", icon: nil, color: "#8B5CF6", type: "BOOLEAN", goal: 1, step: 1, unit: "", repeatRule: "RRULE:FREQ=WEEKLY;TT_TIMES=3")
        let today = core.todayStamp()
        for back in [0, 1, 2, 3, 5, 6, 8, 9, 10, 11, 12] {
            core.habitCheckIn(habitId: read.id, stamp: habits.stamp(Calendar.current.date(byAdding: .day, value: -back, to: .now)!))
        }
        core.habitAdd(habitId: water.id, stamp: today, amount: 3)
        let year = Calendar.current.component(.year, from: .now)
        _ = core.countdownActions.create(name: "Trip to Đà Lạt", date: habits.stamp(Calendar.current.date(byAdding: .day, value: 12, to: .now)!), type: "COUNTDOWN", repeat: "none", color: "#2E9E88", icon: "🏔️", note: "", showInCalendar: true)
        _ = core.countdownActions.create(name: "Mom's birthday", date: Int32(19601110), type: "BIRTHDAY", repeat: "yearly", color: "#EC4899", icon: nil, note: "", showInCalendar: true)
        _ = core.countdownActions.create(name: "Wedding anniversary", date: Int32(20160320), type: "ANNIVERSARY", repeat: "yearly", color: "#EF4444", icon: nil, note: "", showInCalendar: true)
        _ = core.countdownActions.create(name: "New year", date: Int32((year + 1) * 10_000 + 101), type: "HOLIDAY", repeat: "none", color: "#F59E0B", icon: "🎆", note: "", showInCalendar: false)
        _ = core.countdownActions.create(name: "Started ZenTask", date: Int32(20261108), type: "COUNTDOWN", repeat: "none", color: "#5B5FE9", icon: nil, note: "", showInCalendar: false)
        wait { await habits.reload(); await countdowns.reload() }
        habits.selection = read.id
        let env = { (v: AnyView) in AnyView(v.environment(model).environment(tasks).environment(habits).environment(countdowns)) }
        both(env(AnyView(HabitsView())), size: windowSize, name: "habits", dir: dir)
        habits.selection = water.id
        both(env(AnyView(HabitsView())), size: windowSize, name: "habits-number", dir: dir)
        both(env(AnyView(CountdownsView())), size: windowSize, name: "countdowns", dir: dir)
        both(env(AnyView(HabitEditor(editing: .new, tasks: tasks))), size: CGSize(width: 560, height: 700), name: "sheet-habit", dir: dir)
        // A counted habit with several reminder times and a place: the editor that once overflowed its sheet.
        let gym = core.placeActions.create(name: "Gym", kind: Place.companion.KIND_CUSTOM, latitude: 10.77, longitude: 106.70, radius: 150, wifi: ["GymWifi"])
        let weekly = core.habitActions.create(name: "Vào PMP mỗi tuần", icon: nil, color: nil, type: Habit.companion.TYPE_BOOLEAN, goal: 1, step: 1, unit: "", repeatRule: "RRULE:FREQ=MONTHLY;TT_TIMES=2")
        core.habitActions.setReminders(id: weekly.id, times: ["09:00", "10:00", "12:30", "18:00", "21:15"])
        core.habitActions.setRemindFrom(id: weekly.id, day: KotlinInt(value: 101))
        core.habitActions.setPlace(id: weekly.id, placeId: gym.id, trigger: Place.companion.LEAVE, mode: nil, from: nil, to: nil)
        wait { await habits.reload() }
        both(env(AnyView(HabitEditor(editing: .edit(weekly.id), tasks: tasks))), size: CGSize(width: 560, height: 760), name: "sheet-habit-edit", dir: dir)
        both(env(AnyView(CountdownEditor(editing: .new))), size: CGSize(width: 500, height: 700), name: "sheet-countdown", dir: dir)
    }

    /// Today with lists, today's tasks, overdue ones and a selected task (after the calendar and habit samples).
    private static func todayShots(_ model: AppModel, _ tasks: TasksModel, panel: PanelCalendar, focus: FocusModel, dir: URL) {
        let core = model.core
        let personal = core.listActions.createList(name: "Personal", color: "#E39A52", groupId: nil)
        let works = core.listActions.createList(name: "Works", color: "#5F8FE0", groupId: nil)
        _ = core.listActions.createList(name: "2026 Yearly Goal", color: "#9479E0", groupId: nil)
        let midnight = Calendar.current.startOfDay(for: .now)
        func ms(_ days: Int, _ hours: Double = 0) -> KotlinLong {
            KotlinLong(value: Int64(midnight.addingTimeInterval(Double(days) * 86_400 + hours * 3_600).timeIntervalSince1970 * 1000))
        }
        let review = core.actions.create(title: "Review the TechDay slides", filter: nil, projectId: works.id, priority: 5, tags: [], due: ms(0, 14), allDay: false)
        _ = core.actions.addItem(taskId: review.id, title: "Collect every team's slides")
        _ = core.actions.addItem(taskId: review.id, title: "Check the timing of each part")
        _ = core.actions.create(title: "Check the savings rate", filter: nil, projectId: personal.id, priority: 0, tags: [], due: ms(0), allDay: true)
        _ = core.actions.create(title: "Update the CV", filter: nil, projectId: personal.id, priority: 0, tags: [], due: ms(0), allDay: true)
        _ = core.actions.create(title: "Apply the dynamic UI flow", filter: nil, projectId: works.id, priority: 0, tags: [], due: ms(-12), allDay: true)
        _ = core.actions.create(title: "Take photos of the keepsakes", filter: nil, projectId: personal.id, priority: 1, tags: [], due: ms(-9), allDay: true)
        for title in ["Send the TechDay agenda", "Book the dentist"] {
            let t = core.actions.create(title: title, filter: nil, projectId: personal.id, priority: 0, tags: [], due: ms(0), allDay: true)
            core.actions.complete(id: t.id)
        }
        wait { await tasks.reload() }
        let window = { AnyView(MainWindow().modifier(Themed())).environment(model).environment(tasks).environment(panel).environment(focus) }
        UserDefaults.standard.set(RailTab.today.rawValue, forKey: RailTab.storageKey)
        both(window(), size: CGSize(width: 1280, height: 800), name: "today", dir: dir)
        both(window(), size: CGSize(width: 1640, height: 1000), name: "today-wide", dir: dir)
        // Composer: empty, filled by words, and with the ~ list open.
        for (name, text) in [("composer", ""), ("composer-words", "Chỉnh 404 playground mai 9h !high"), ("composer-list", "Weekly report ~w")] {
            both(AnyView(TaskComposer(start: .allDay(.now), text: text) {}).environment(tasks), size: CGSize(width: Theme.Composer.width, height: name == "composer-list" ? 260 : 190), name: name, dir: dir)
        }
        for (title, list, priority) in [("Weekly report", works.id, 0), ("Learn to drive", personal.id, 0), ("Review the portfolio template", works.id, 3)] {
            _ = core.actions.create(title: title, filter: nil, projectId: list, priority: KotlinInt(int: Int32(priority)), tags: [], due: nil, allDay: true)
        }
        // Suggested times (any hour of the day, so the shot doesn't depend on when it runs).
        core.setTimelinePrefs(prefs: core.timelinePrefs().withHours(projectId: works.id, value: SuggestHours(days: [1, 2, 3, 4, 5].map { KotlinInt(int: $0) }, from: 540, to: 1080)))
        wait { await tasks.reload() }
        tasks.previewSuggestions(from: 8 * 60 + 30)
        both(window(), size: CGSize(width: 1640, height: 1000), name: "today-suggested", dir: dir)
        both(window(), size: CGSize(width: 1280, height: 800), name: "today-suggested-narrow", dir: dir)
        tasks.dismissSuggestions()
        let chips = VStack(spacing: Theme.Space.s) {
            ForEach(tasks.today?.anyTime.map(\.task) ?? [], id: \.id) { DragChipShot(task: $0) }
            SuggestionListToggles().toggleStyle(.checkbox).frame(maxWidth: .infinity, alignment: .leading)
        }
        both(AnyView(chips.padding()).environment(tasks), size: CGSize(width: 360, height: 260), name: "today-suggested-pieces", dir: dir)
        both(AnyView(TimelineSettings().frame(width: Theme.Size.settingsWidth)).environment(tasks), size: CGSize(width: 540, height: 640), name: "settings-timeline", dir: dir)
        both(AnyView(ProgressSheet()).environment(tasks), size: CGSize(width: Theme.Progress.sheetWidth, height: Theme.Progress.sheetHeight), name: "today-progress", dir: dir)
        if let p = tasks.progress {
            both(AnyView(RecordCard(progress: p) {}), size: CGSize(width: Theme.Progress.recordWidth, height: 420), name: "today-record", dir: dir)
        }
        tasks.todaySelection = review.id
        both(window(), size: CGSize(width: 1280, height: 800), name: "today-detail", dir: dir)
        tasks.todaySelection = nil
        UserDefaults.standard.set(RailTab.lists.rawValue, forKey: RailTab.storageKey)
        tasks.sidebar = .project(personal.id)
        wait { await tasks.settle() }
        both(window(), size: windowSize, name: "lists", dir: dir)
        // Every Settings pane in the real window (app-shell's shell + ZenTask's style).
        let shellCalendar = CalendarModel(core: core)
        for pane in SettingsPane.own + [.updates, .about] {
            UserDefaults.standard.set(pane.rawValue, forKey: SettingsPane.storageKey)
            both(AnyView(SettingsView().environment(model).environment(tasks).environment(shellCalendar)),
                 size: CGSize(width: Theme.Size.settingsSidebar + Theme.Size.settingsWidth, height: Theme.Size.settingsHeight),
                 name: "settings-pane-\(pane.rawValue)", dir: dir)
        }
        UserDefaults.standard.set(SettingsPane.general.rawValue, forKey: SettingsPane.storageKey)
    }

    private static let windowSize = CGSize(width: 1100, height: 720)
    /// `ZENTASK_SNAPSHOT_ONLY=today,calendar`: render only shots whose names start with one of these (data is still seeded).
    private static let only = (ProcessInfo.processInfo.environment["ZENTASK_SNAPSHOT_ONLY"] ?? "").split(separator: ",").map(String.init)

    private static func both(_ view: some View, size: CGSize, name: String, dir: URL) {
        if !only.isEmpty, !only.contains(where: { name.hasPrefix($0) }) { return }
        for (suffix, appearance) in [("light", NSAppearance.Name.aqua), ("dark", .darkAqua)] {
            write(view, size: size, appearance: appearance, to: dir.appendingPathComponent("\(name)-\(suffix).png"))
        }
    }

    /// Runs async work to completion while keeping the main run loop turning.
    private static func wait(_ work: @escaping @MainActor () async -> Void) {
        var done = false
        _Concurrency.Task { @MainActor in await work(); done = true }
        while !done { RunLoop.current.run(until: Date().addingTimeInterval(0.02)) }
    }

    /// A dated task for the date popover when the sample data has none (the sample CSV is a personal file).
    private static func sampleDatedTask(_ model: AppModel, _ tasks: TasksModel) -> ZTask? {
        let day = Int64(Calendar.current.startOfDay(for: .now).timeIntervalSince1970 * 1000)
        let task = model.core.addTask(parsed: tasks.parse("Chụp hình đồ kỉ niệm"), day: KotlinLong(value: day), minute: KotlinInt(value: 960), minutes: 0,
                                      projectId: nil, priority: 0, tags: [], notes: "")
        wait { await tasks.reload() }
        return task
    }

    private static func sampleCsv() -> String? {
        let url = FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("Downloads/TickTick-backup-2026-11-08.csv")
        return try? String(contentsOf: url, encoding: .utf8)
    }

    private static func write(_ view: some View, size: CGSize, appearance: NSAppearance.Name, to url: URL) {
        // Themed() as every window has it (the theme's accent, background and card colours).
        let host = NSHostingView(rootView: view.frame(width: size.width, height: size.height).modifier(Themed()).background(Color(nsColor: .windowBackgroundColor)))
        host.appearance = NSAppearance(named: appearance)
        host.frame = CGRect(origin: .zero, size: size)
        let window = NSWindow(contentRect: host.frame, styleMask: [.borderless], backing: .buffered, defer: false)
        window.appearance = NSAppearance(named: appearance)
        window.contentView = host
        host.layoutSubtreeIfNeeded()
        RunLoop.current.run(until: Date().addingTimeInterval(0.2))
        guard let rep = host.bitmapImageRepForCachingDisplay(in: host.bounds) else { return }
        host.cacheDisplay(in: host.bounds, to: rep)
        try? rep.representation(using: .png, properties: [:])?.write(to: url)
    }
}

/// What a dragged Today row looks like under the pointer.
private struct DragChipShot: View {
    @Environment(\.self) private var env
    let task: ZTask

    var body: some View {
        TimelineDragChip(title: task.title, tone: Tone(task.priority > 0 ? Palette.priority(task.priority) : .themeAccent, in: env, block: true))
    }
}
