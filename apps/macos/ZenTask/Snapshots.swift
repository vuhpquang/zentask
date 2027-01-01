import AppKit
import Metal
import QuartzCore
import SwiftUI
@preconcurrency import ZenTaskShared

/// `ZENTASK_SNAPSHOT=<dir> ZenTask.app/Contents/MacOS/ZenTask` renders every screen in light and dark
/// to PNGs (offscreen, in-memory database, no Keychain) and exits. Used by the design check.
@MainActor
enum Snapshots {
    private static var sampleHabits: HabitsModel!
    private static let sampleSubs = SubsModel(core: ZenTaskCore.companion.open(dbPath: nil))

    static func render(to dir: URL) {
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        WidgetShots.render { view, size, name in both(view, size: size, name: name, dir: dir) }
        if only.isEmpty || only.contains(where: { $0.hasPrefix("menubar") }) { menuBarShots(dir: dir) }
        if only.isEmpty || only.contains(where: { $0.hasPrefix("subs") }) {
            SubShots.render(wanted: { name in only.isEmpty || only.contains { name.hasPrefix($0) } }, wait: wait) { view, size, name in both(view, size: size, name: name, dir: dir) }
        }
        if only.allSatisfy({ $0.hasPrefix("widget") || $0.hasPrefix("menubar") || $0.hasPrefix("subs") }), !only.isEmpty { return }
        // The task shots show the Lists area; Today has its own shots.
        UserDefaults.standard.set(RailTab.lists.rawValue, forKey: RailTab.storageKey)
        let model = AppModel(core: ZenTaskCore.companion.open(dbPath: nil),
                             keychain: Keychain(service: "com.vuhpquang.zentask.snapshot", directory: FileManager.default.temporaryDirectory.appendingPathComponent("zt-snapshot-secrets")))
        let tasks = TasksModel(core: model.core)
        sampleHabits = HabitsModel(core: model.core)
        let panel = PanelCalendar(core: model.core)
        let focusDefaults = UserDefaults(suiteName: "zt.snapshot.focus")!
        focusDefaults.removePersistentDomain(forName: "zt.snapshot.focus")
        let focus = FocusModel(core: model.core, defaults: focusDefaults)
        let settings: [(String, AnyView, CGSize)] = [
            ("settings-ticktick", AnyView(TickTickSettings().frame(width: Theme.Size.settingsWidth)), CGSize(width: 540, height: 520)),
            ("settings-smartlists", AnyView(SmartListSettings().frame(width: Theme.Size.settingsWidth)), CGSize(width: 540, height: 480)),
        ]
        for (name, view, size) in settings { both(view.environment(model), size: size, name: name, dir: dir) }
        accountShots(model, tasks, dir: dir)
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

    /// The menu bar panel at 10:05 with nothing left, a few tasks and thirty, in both layouts, and its three icons on menu bars.
    private static func menuBarShots(dir: URL) {
        let defaults = UserDefaults.standard
        let keys = [Theme.MenuBar.layoutKey, Theme.MenuBar.habitsKey, AppTheme.lightKey, AppTheme.darkKey]
        let kept = keys.map { defaults.object(forKey: $0) }
        defer { for (key, value) in zip(keys, kept) { defaults.set(value, forKey: key) } }
        keys.forEach { defaults.removeObject(forKey: $0) }
        let midnight = Calendar.current.startOfDay(for: .now)
        let clock = MenuBarClock(now: midnight.addingTimeInterval(10 * 3600 + 5 * 60))
        let evening = MenuBarClock(now: midnight.addingTimeInterval(16 * 3600 + 5 * 60))
        func shoot(_ name: String, _ tasks: TasksModel, _ habits: HabitsModel, layouts: [MenuBarLayout] = MenuBarLayout.allCases) {
            let clock = name == "evening" ? evening : clock
            for layout in layouts {
                defaults.set(layout.rawValue, forKey: Theme.MenuBar.layoutKey)
                both(AnyView(MenuBarPanel().environment(tasks).environment(habits).environment(clock)), size: nil, name: "menubar-\(layout.rawValue)-\(name)", dir: dir)
            }
        }
        for sample in ["empty", "few", "many", "events", "evening"] {
            let core = ZenTaskCore.companion.open(dbPath: nil)
            let tasks = TasksModel(core: core), habits = HabitsModel(core: core)
            if sample == "events" { SampleData.shared.addCalendar(core: core, dayStart: Int64(midnight.timeIntervalSince1970 * 1000)) }
            menuBarSample(core, habits, many: sample == "many" || sample == "evening", done: sample == "empty")
            wait { await tasks.reload() }
            shoot(sample, tasks, habits, layouts: sample == "events" ? [.timeline] : MenuBarLayout.allCases)
            guard sample == "few" else { continue }
            for (light, dark) in [("warm", "mocha"), ("default", "default"), ("nord", "nord")] {
                defaults.set(light, forKey: AppTheme.lightKey)
                defaults.set(dark, forKey: AppTheme.darkKey)
                shoot("few-\(light)", tasks, habits)
            }
            defaults.removeObject(forKey: AppTheme.lightKey)
            defaults.removeObject(forKey: AppTheme.darkKey)
        }
        for count in 1...3 {
            let core = ZenTaskCore.companion.open(dbPath: nil)
            let tasks = TasksModel(core: core), habits = HabitsModel(core: core)
            menuBarSample(core, habits, many: false, done: false, habitCount: count)
            wait { await tasks.reload() }
            shoot("habits\(count)", tasks, habits, layouts: [.list])
        }
        both(AnyView(MenuBarIconShot()), size: nil, name: "menubar-icon", dir: dir)
    }

    /// A made-up day for the real panel (`ZENTASK_OPEN_MENUBAR=sample`).
    static func menuBarDay() -> (TasksModel, HabitsModel) {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let tasks = TasksModel(core: core), habits = HabitsModel(core: core)
        menuBarSample(core, habits, many: false, done: false)
        _Concurrency.Task {
            await tasks.reload()
            for await _ in core.recordChanges { await tasks.reload() }
        }
        return (tasks, habits)
    }

    private static func menuBarSample(_ core: ZenTaskCore, _ habits: HabitsModel, many: Bool, done: Bool, habitCount: Int = 4) {
        let midnight = Calendar.current.startOfDay(for: .now)
        func add(_ title: String, _ priority: Int32 = 0, day: Int = 0, at hour: Double? = nil, done: Bool) {
            let ms = Int64(midnight.addingTimeInterval(Double(day) * 86_400 + (hour ?? 0) * 3_600).timeIntervalSince1970 * 1000)
            let t = core.actions.create(title: title, filter: nil, projectId: nil, priority: KotlinInt(int: priority), tags: [], due: KotlinLong(value: ms), allDay: hour == nil)
            if done { core.actions.complete(id: t.id) }
        }
        add("Tưới cây ban công", 1, at: 8, done: true)
        add("Gọi cho mẹ", done: true)
        add("Đóng tiền internet", 5, day: -2, done: done)
        add("Gọi thợ sửa máy giặt", 3, at: 10.5, done: done)
        add("Lấy áo ở tiệm giặt", 1, at: 14, done: done)
        add("Đặt bánh cho tối giao thừa", 5, at: 18.5, done: done)
        add("Viết thiệp năm mới", done: done)
        add("Dọn bàn làm việc", done: done)
        if many {
            for (i, title) in ["Mua pin cho đồng hồ treo tường", "Gửi ảnh cưới cho bà ngoại và cả nhà ở quê trước khi hết năm", "Đặt lịch rửa xe", "Đổi bóng đèn nhà tắm", "Trả sách thư viện",
                               "Thay nước hồ cá", "Chép ảnh ra ổ cứng", "Mua giấy gói quà"].enumerated() {
                add(title, [0, 1, 3][i % 3], at: 11 + Double(i), done: false)
                add(title + ", lần 2", [0, 5][i % 2], done: false)
                add(title + ", tuần trước", 0, day: -6, done: false)
            }
        }
        for (name, icon, tone, number) in [("Water", "glass", "blue", true), ("Walk", "shoe", "green", false), ("Read", "book", "amber", false), ("In bed by 23:00", "moon", "violet", false)].suffix(habitCount) {
            var d = HabitDraft()
            d.name = name; d.iconId = icon; d.tone = tone; d.isNumber = number
            if number { d.goal = 8; d.unit = "cups" }
            habits.save(d, original: nil)
        }
        if many {
            for (name, icon, tone) in [("Stretch", "stretch", "green"), ("Gym", "dumbbell", "pink"), ("Check the calendar", "calendar", "amber"), ("Practise the guitar", "guitar", "teal")] {
                var d = HabitDraft()
                d.name = name; d.iconId = icon; d.tone = tone
                habits.save(d, original: nil)
            }
        }
        let rows = core.habits.rows()
        if let water = rows.first(where: { $0.habit.name == "Water" }) { core.habitAdd(habitId: water.habit.id, stamp: core.todayStamp(), amount: 5) }
        if let walk = rows.first(where: { $0.habit.name == "Walk" }) { core.habitCheckIn(habitId: walk.habit.id, stamp: core.todayStamp()) }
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

    /// Habits, Rewards and countdowns with sample data (in-memory core only).
    private static func habitShots(_ model: AppModel, _ tasks: TasksModel, dir: URL) {
        let core = model.core
        let habits = HabitsModel(core: core)
        let countdowns = CountdownsModel(core: core)
        let ids = habitSamples(core, habits)
        let year = Calendar.current.component(.year, from: .now)
        _ = core.countdownActions.create(name: "Trip to Đà Lạt", date: habits.stamp(Calendar.current.date(byAdding: .day, value: 12, to: .now)!), type: "COUNTDOWN", repeat: "none", color: "#2E9E88", icon: "🏔️", note: "", showInCalendar: true)
        _ = core.countdownActions.create(name: "Mom's birthday", date: Int32(19601110), type: "BIRTHDAY", repeat: "yearly", color: "#EC4899", icon: nil, note: "", showInCalendar: true)
        _ = core.countdownActions.create(name: "Wedding anniversary", date: Int32(20160320), type: "ANNIVERSARY", repeat: "yearly", color: "#EF4444", icon: nil, note: "", showInCalendar: true)
        _ = core.countdownActions.create(name: "New year", date: Int32((year + 1) * 10_000 + 101), type: "HOLIDAY", repeat: "none", color: "#F59E0B", icon: "🎆", note: "", showInCalendar: false)
        _ = core.countdownActions.create(name: "Started ZenTask", date: Int32(20261108), type: "COUNTDOWN", repeat: "none", color: "#5B5FE9", icon: nil, note: "", showInCalendar: false)
        wait { await habits.reload(); await countdowns.reload() }
        let env = { (v: AnyView) in AnyView(v.environment(model).environment(tasks).environment(habits).environment(countdowns)) }
        let defaults = UserDefaults.standard
        let kept = (defaults.string(forKey: "habits.view"), defaults.string(forKey: "habits.review"))
        defer { defaults.set(kept.0, forKey: "habits.view"); defaults.set(kept.1, forKey: "habits.review") }
        for (view, name) in [("list", "habits"), ("day", "habits-day"), ("gallery", "habits-gallery")] {
            defaults.set(view, forKey: "habits.view")
            habits.selection = ids["read"]
            both(env(AnyView(HabitsView())), size: windowSize, name: name, dir: dir)
            both(env(AnyView(HabitsView())), size: CGSize(width: 1022, height: 720), name: name + "-small", dir: dir)
        }
        defaults.set("list", forKey: "habits.view")
        for (key, name) in [("news", "quit"), ("games", "limit"), ("epic", "chore"), ("water", "number")] {
            habits.selection = ids[key]
            both(env(AnyView(HabitsView())), size: windowSize, name: "habits-" + name, dir: dir)
        }
        habits.selection = ids["read"]
        for period in ["week", "month"] {
            defaults.set(period, forKey: "habits.review")
            both(env(AnyView(HabitReviewView(preloaded: core.habits.review(stamp: core.habits.reviewStart(month: period == "month"), month: period == "month")))), size: windowSize, name: "review-" + period, dir: dir)
        }
        both(env(AnyView(RewardsView())), size: windowSize, name: "rewards", dir: dir)
        both(env(AnyView(BadgesSheet())), size: nil, name: "sheet-badges", dir: dir)
        both(env(AnyView(RewardEditor(id: nil))), size: nil, name: "sheet-reward", dir: dir)
        for kind in HabitKind.allCases {
            guard let preset = HabitPreset.all(kind).first else { continue }
            let draft = preset.draft(kind, home: nil, part: nil)
            both(env(AnyView(HabitEditor(editing: .new, draft: draft, preset: preset.id))), size: nil, name: "sheet-habit-" + kind.rawValue, dir: dir)
        }
        if let id = ids["epic"] {
            both(env(AnyView(HabitEditor(editing: .edit(id)))), size: nil, name: "sheet-habit-edit", dir: dir)
            both(env(AnyView(HabitEditor(editing: .remind(id)))), size: nil, name: "sheet-remind", dir: dir)
            let draft = habits.row(id).map { HabitDraft(habit: $0.habit) } ?? HabitDraft()
            both(env(AnyView(ScriptEditor(draft: .constant(draft), names: habits.names, habitId: id, core: core))), size: nil, name: "sheet-script", dir: dir)
        }
        // The same editor for a task, and the calendar's habits of the day.
        both(AnyView(RemindRuleEditor(rule: .openMac().or(ReminderRule(cards: [[RuleLine(k: "before", v: ["30"])]], then: "once")), subtitle: "Review the TechDay slides, Today 14:00",
                                      subject: .task(day: true, time: true), core: core) { _ in }), size: nil, name: "sheet-remind-task", dir: dir)
        let calendar = CalendarModel(core: core)
        calendar.mode = .day
        wait { await calendar.reload() }
        both(env(AnyView(CalendarView().environment(calendar).environment(PanelCalendar(core: core)))), size: windowSize, name: "habits-calendar", dir: dir)
        both(AnyView(HabitIconPicker(iconId: .constant("book"), tone: .constant("violet"))), size: nil, name: "sheet-icons", dir: dir)
        both(env(AnyView(CountdownsView())), size: windowSize, name: "countdowns", dir: dir)
        both(env(AnyView(CountdownEditor(editing: .new))), size: CGSize(width: 500, height: 700), name: "sheet-countdown", dir: dir)
    }

    /// One habit of every kind, about two months of history. Returns their ids by short name.
    private static func habitSamples(_ core: ZenTaskCore, _ habits: HabitsModel) -> [String: String] {
        var ids: [String: String] = [:]
        let home = core.placeActions.create(name: "Home", kind: "home", latitude: 10.77, longitude: 106.70, radius: 150, wifi: [])
        func stamp(_ back: Int) -> Int32 { habits.stamp(Calendar.current.date(byAdding: .day, value: -back, to: .now)!) }
        func add(_ key: String, _ kind: HabitKind, _ name: String, _ icon: String, _ tone: String, _ edit: (inout HabitDraft) -> Void = { _ in }) {
            var d = HabitDraft()
            d.kind = kind; d.name = name; d.iconId = icon; d.tone = tone; d.isNumber = [.limit, .goal, .track].contains(kind)
            edit(&d)
            habits.save(d, original: nil)
            ids[key] = core.habits.rows().first { $0.habit.name == name }?.habit.id
        }
        add("water", .build, "Drink water", "glass", "blue") { $0.isNumber = true; $0.goal = 8; $0.unit = "cups"; $0.dayPart = "morning" }
        add("stretch", .build, "Stretch 5 minutes", "stretch", "green") { $0.dayPart = "morning"; $0.after = "moment:coffee"; $0.tiny = "One stretch" }
        add("daily", .build, "Daily Check-in", "calendar", "amber") { $0.dayPart = "morning" }
        add("walk", .build, "Walk after lunch", "shoe", "green") { $0.dayPart = "afternoon" }
        add("read", .build, "Read 20 pages", "book", "violet") { $0.dayPart = "evening"; $0.rule = .at("21:30") }
        add("sleep", .build, "In bed by 23:00", "moon", "violet") { $0.dayPart = "evening"; $0.after = ids["read"] }
        add("gym", .build, "Gym", "dumbbell", "pink") { $0.frequency = .timesAWeek(3) }
        add("news", .quit, "Doom scrolling", "phone", "amber") { $0.insteadId = ids["read"]; $0.askAt = "22:00" }
        add("games", .limit, "Games", "game", "blue") { $0.goal = 60; $0.unit = "min"; $0.step = 15; $0.askAt = "22:00" }
        add("epic", .chore, "Get Epic Store Games", "gift", "blue") {
            $0.frequency = .weekdays([5]); $0.fromLast = false
            $0.rule = ReminderRule(cards: [[RuleLine(k: "place", v: ["arrive", home.id]), RuleLine(k: "span", v: ["18:00", ""]), RuleLine(k: "undone", v: [])], [RuleLine(k: "time", v: ["21:00"])]], then: "nag")
            $0.script = HabitScript(cmd: "npm --prefix ~/games run claim", mode: "ask", checkIn: true, tellFail: true, stopAfter: 10)
        }
        add("watch", .chore, "Recharge Watch", "watch", "teal") { $0.frequency = .everyDays(2); $0.fromLast = true }
        add("saving", .goal, "Emergency fund", "piggy", "pink") { $0.goal = 20; $0.unit = "m"; $0.endDate = stamp(-120) }
        add("weight", .track, "Weight", "scale", "teal") { $0.unit = "kg" }
        for back in 1...62 {
            if back % 9 != 0 { core.habitAdd(habitId: ids["water"]!, stamp: stamp(back), amount: 8) }
            if back % 11 != 0 { core.habitCheckIn(habitId: ids["stretch"]!, stamp: stamp(back)) }
            if back != 1 { core.habitCheckIn(habitId: ids["daily"]!, stamp: stamp(back)) }
            if back % 5 != 0 { core.habitCheckIn(habitId: ids["walk"]!, stamp: stamp(back)) }
            if back > 14 || back != 9 { core.habitCheckIn(habitId: ids["read"]!, stamp: stamp(back)) }
            if back % 6 != 0 { core.habitCheckIn(habitId: ids["sleep"]!, stamp: stamp(back)) }
            if back % 2 == 0 { core.habitCheckIn(habitId: ids["gym"]!, stamp: stamp(back)); core.habitCheckIn(habitId: ids["watch"]!, stamp: stamp(back)) }
            if back % 4 == 0 { core.habitAdd(habitId: ids["games"]!, stamp: stamp(back), amount: back % 8 == 0 ? 90 : 45) }
            if Calendar.current.component(.weekday, from: habits.date(stamp(back))) == 5 { core.habitCheckIn(habitId: ids["epic"]!, stamp: stamp(back)); core.habitAdd(habitId: ids["saving"]!, stamp: stamp(back), amount: 1.5) }
            if back % 3 == 0 { core.habitAdd(habitId: ids["weight"]!, stamp: stamp(back), amount: 70 + Double(back) / 20) }
        }
        core.habits.slip(habitId: ids["news"]!, stamp: stamp(17))
        core.habitAdd(habitId: ids["water"]!, stamp: stamp(0), amount: 5)
        core.habitCheckIn(habitId: ids["stretch"]!, stamp: stamp(0))
        for (name, icon, tone, price) in [("Bubble tea", "boba", "amber", 80), ("Movie night", "movie", "violet", 150), ("New game", "game", "blue", 800), ("New headphones", "phones", "violet", 3000)] {
            core.habits.saveReward(id: nil, name: name, icon: icon, tone: tone, price: Int32(price), again: true)
        }
        core.habits.startRewards()
        core.habits.settle()
        return ids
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
        // The same task once a month, reminding from a few days before.
        core.actions.setRepeat(id: review.id, rule: "RRULE:FREQ=MONTHLY;INTERVAL=1;BYMONTHDAY=25", from: "due")
        core.actions.setReminders(id: review.id, triggers: ["TRIGGER:PT0S"])
        core.actions.setRemindFrom(id: review.id, day: 20)
        wait { await tasks.reload() }
        both(window(), size: CGSize(width: 1280, height: 800), name: "today-detail-monthly", dir: dir)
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

    /// Settings → Account & sync in the real window: every step of signing in with a phone, and the devices (made up).
    private static func accountShots(_ model: AppModel, _ tasks: TasksModel, dir: URL) {
        let calendar = CalendarModel(core: model.core)
        func shot(_ name: String) {
            UserDefaults.standard.set(SettingsPane.account.rawValue, forKey: SettingsPane.storageKey)
            both(AnyView(SettingsView().environment(model).environment(tasks).environment(calendar)),
                 size: CGSize(width: Theme.Size.settingsSidebar + Theme.Size.settingsWidth, height: Theme.Size.settingsHeight), name: "account-\(name)", dir: dir)
        }
        let link = QrLink.shared.of(server: model.core.serverUrl, code: "H4TN9WKC")
        let steps: [(String, AccountModel.Step)] = [
            ("scan", .scan(code: "H4TN9WKC", link: link, until: .now + 108)), ("pick", .pick(number: 47, until: .now + 81)), ("expired", .expired(link: link)),
            ("refused", .refused), ("done", .done), ("off", .off), ("problem", .problem("No connection to the server")),
        ]
        for (name, step) in steps { model.account.step = step; shot(name) }
        model.account.step = .off
        model.signInError = "Wrong password"
        shot("wrong")
        model.signInError = nil
        model.account.step = .asking
        func device(_ id: String, _ name: String, _ platform: String?, ago: Double, by: String? = nil, scope: String = "full", letIn: [String] = []) -> DeviceInfo {
            let at = Int64((Date.now.timeIntervalSince1970 - ago * 60) * 1000)
            return DeviceInfo(id: id, name: name, createdAt: at, lastSeenAt: at, scope: scope, platform: platform, madeBy: by == nil ? "password" : "qr", approvedBy: by.map { _ in "phone" },
                              approvedByName: by, place: nil, current: id == "mac", letIn: letIn)
        }
        model.account.info = AccountInfo(devices: [
            device("mac", "MacBook", "mac", ago: 0), device("phone", "Pixel 9", "phone", ago: 1, letIn: ["linux", "watch"]), device("linux", "Linux desktop", "linux", ago: 760, by: "Pixel 9"),
            device("watch", "Pixel Watch", "watch", ago: 3200, by: "Pixel 9"), device("ai", "Claude", nil, ago: 5000, scope: "mcp"),
        ], phoneSignIn: true)
        model.previewSignedIn()
        shot("devices")
        model.signOut()
    }

    private static let windowSize = CGSize(width: 1100, height: 720)
    /// `ZENTASK_SNAPSHOT_ONLY=today,calendar`: render only shots whose names start with one of these (data is still seeded).
    private static let only = (ProcessInfo.processInfo.environment["ZENTASK_SNAPSHOT_ONLY"] ?? "").split(separator: ",").map(String.init)

    /// [size] nil = the view's own size, as its window or sheet would have it.
    private static func both(_ view: some View, size: CGSize?, name: String, dir: URL) {
        if !only.isEmpty, !only.contains(where: { name.hasPrefix($0) }) { return }
        // Screens that show habits (the main window, Today) need the model; a view's own one wins.
        let view = view.environment(sampleHabits ?? HabitsModel(core: ZenTaskCore.companion.open(dbPath: nil))).environment(sampleSubs)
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

    private static func write(_ view: some View, size fixed: CGSize?, appearance: NSAppearance.Name, to url: URL) {
        // Themed() as every window has it (the theme's accent, background and card colours).
        let host = NSHostingView(rootView: view.frame(width: fixed?.width, height: fixed?.height).modifier(Themed()).background(Color(nsColor: .windowBackgroundColor)))
        host.appearance = NSAppearance(named: appearance)
        let size = fixed ?? host.fittingSize
        host.frame = CGRect(origin: .zero, size: size)
        let window = NSWindow(contentRect: host.frame, styleMask: [.borderless], backing: .buffered, defer: false)
        window.appearance = NSAppearance(named: appearance)
        window.contentView = host
        host.layoutSubtreeIfNeeded()
        RunLoop.current.run(until: Date().addingTimeInterval(0.2))
        if layers {
            try? layerImage(host, size: size)?.representation(using: .png, properties: [:])?.write(to: url)
            return
        }
        guard let rep = host.bitmapImageRepForCachingDisplay(in: host.bounds) else { return }
        host.cacheDisplay(in: host.bounds, to: rep)
        try? rep.representation(using: .png, properties: [:])?.write(to: url)
    }

    /// `ZENTASK_SNAPSHOT_LAYERS=1`: drawn by Core Animation at 1x, as a window on a 1x screen is. Edges and thin outlines
    /// look different there (a 1.5 pt outline had steps at its corners, 2026-12-28); the usual way draws them evenly.
    private static let layers = ProcessInfo.processInfo.environment["ZENTASK_SNAPSHOT_LAYERS"] == "1"

    private static func layerImage(_ host: NSView, size: CGSize) -> NSBitmapImageRep? {
        let width = Int(size.width.rounded(.up)), height = Int(size.height.rounded(.up))
        let format = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: .bgra8Unorm, width: width, height: height, mipmapped: false)
        format.usage = [.renderTarget, .shaderRead]
        format.storageMode = .shared
        guard let device = MTLCreateSystemDefaultDevice(), let texture = device.makeTexture(descriptor: format), let queue = device.makeCommandQueue() else { return nil }
        let renderer = CARenderer(mtlTexture: texture, options: [kCARendererMetalCommandQueue: queue])
        renderer.layer = host.layer
        renderer.bounds = CGRect(x: 0, y: 0, width: width, height: height)
        CATransaction.flush()
        renderer.beginFrame(atTime: CACurrentMediaTime(), timeStamp: nil)
        renderer.addUpdate(renderer.bounds)
        renderer.render()
        renderer.endFrame()
        // The frame is done once the queue has run what came after it.
        let last = queue.makeCommandBuffer()
        last?.commit()
        last?.waitUntilCompleted()
        guard let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: width, pixelsHigh: height, bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true,
                                         isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: width * 4, bitsPerPixel: 32), let data = rep.bitmapData else { return nil }
        // The view's rows run downwards, Core Animation's upwards.
        for y in 0..<height { texture.getBytes(data + y * width * 4, bytesPerRow: width * 4, from: MTLRegionMake2D(0, height - 1 - y, width, 1), mipmapLevel: 0) }
        // BGRA to RGBA.
        for i in stride(from: 0, to: width * height * 4, by: 4) { (data[i], data[i + 2]) = (data[i + 2], data[i]) }
        return rep
    }
}

/// The three menu bar icons on bars over different wallpapers, at the size they have there.
private struct MenuBarIconShot: View {
    private static let bars: [(String, Bool)] = [("#E9EEF6", false), ("#C9DDF7", false), ("#F2D9C4", false), ("#17191F", true), ("#2B4C9B", true), ("#5B3FA8", true), ("#1F5B4A", true)]

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Self.bars, id: \.0) { hex, dark in
                HStack(spacing: Theme.Space.l) {
                    ForEach(MenuBarIcon.allCases) { icon in
                        HStack(spacing: Theme.Space.xs) {
                            Image(nsImage: icon.image)
                            Text("6").font(.body.weight(.semibold).monospacedDigit())
                        }
                    }
                }
                .foregroundStyle(dark ? .white : .black)
                .frame(width: 220, height: 24)
                .background(Color(hex: hex) ?? .gray)
            }
        }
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
