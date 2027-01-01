import AppKit
import Foundation
import SwiftUI
import Observation
@preconcurrency import ZenTaskShared

typealias ZTask = ZenTaskShared.Task

/// A sidebar entry, Swift-side (hashable for List selection), mapped to the shared TaskFilter.
enum SidebarItem: Hashable {
    case smart(SmartList)
    case project(String)
    case tag(String)
    case custom(String)

    /// A stable string for remembering a choice ("smart:TODAY", "project:<id>", "tag:x", "custom:<id>").
    var storageKey: String {
        switch self {
        case .smart(let list): "smart:\(list.name)"
        case .project(let id): "project:\(id)"
        case .tag(let name): "tag:\(name)"
        case .custom(let id): "custom:\(id)"
        }
    }

    init?(storageKey: String) {
        let parts = storageKey.split(separator: ":", maxSplits: 1).map(String.init)
        guard parts.count == 2 else { return nil }
        switch parts[0] {
        case "smart": guard let list = TasksModel.allSmart.first(where: { $0.name == parts[1] }) else { return nil }; self = .smart(list)
        case "project": self = .project(parts[1])
        case "tag": self = .tag(parts[1])
        case "custom": self = .custom(parts[1])
        default: return nil
        }
    }

    var filter: TaskFilter {
        switch self {
        case .smart(let list): TaskFilterSmart(list: list)
        case .project(let id): TaskFilterInProject(id: id)
        case .tag(let name): TaskFilterWithTag(name: name)
        case .custom(let id): TaskFilterCustom(id: id)
        }
    }
}

/// Sheets the Tasks screen can show (create/edit lists, folders, sections, smart lists).
enum ListSheet: Identifiable {
    case newList, editList(String), newFolder, renameFolder(String), newSection(String), renameSection(String, String), newFilter, editFilter(String), planDay, saveTemplate(String), templates, places

    var id: String {
        switch self {
        case .newList: "newList"
        case .editList(let id): "editList." + id
        case .newFolder: "newFolder"
        case .renameFolder(let id): "renameFolder." + id
        case .newSection(let id): "newSection." + id
        case .renameSection(let id, _): "renameSection." + id
        case .newFilter: "newFilter"
        case .editFilter(let id): "editFilter." + id
        case .planDay: "planDay"
        case .saveTemplate(let id): "saveTemplate." + id
        case .templates: "templates"
        case .places: "places"
        }
    }
}

/// State of the Tasks screen: the in-memory index (reloaded off the main thread when any record
/// changes), the selected list and task, and the actions the views call.
@MainActor
@Observable
final class TasksModel {
    let core: ZenTaskCore

    var sidebar: SidebarItem = .smart(.today) { didSet { showingSummary = false; showingStats = false; recompute(); if oldValue != sidebar { selection = nil; offerDayPlan() } } }
    /// Opening the detail pane (none → a task) is Pulse's `task_detail`; selecting a task just created isn't.
    var selection: String? { didSet { if oldValue == nil, selection != nil, !selectingCreated { Usage.opened("task_detail") } } }
    @ObservationIgnored private var selectingCreated = false

    private func selectCreated(_ id: String) {
        selectingCreated = true
        selection = id
        selectingCreated = false
    }
    var showCompleted = false
    /// The task a "Delete permanently" confirmation is open for.
    var confirmDelete: ZTask?
    /// The list a "Delete permanently" confirmation is open for.
    var confirmDeleteList: Project?
    /// The smart list a delete confirmation is open for.
    var confirmDeleteFilter: Filter?
    var sheet: ListSheet?

    /// Opens a `zentask://task/<id>` link: shows the task in All (or Trash).
    func open(_ url: URL) {
        guard url.scheme == "zentask", url.host() == "task", let id = url.pathComponents.dropFirst().first else { return }
        reveal(id)
    }

    /// Shows a task where it is actually listed (Trash, Won't do, Completed or its list), selects it and
    /// unfolds its group once the list is computed.
    func reveal(_ id: String) {
        guard let task = index?.task(id: id) else { return }
        let list = (index?.projects ?? []).first { $0.id == task.projectId }
        if task.trashedAt != nil || list?.trashedAt != nil {
            sidebar = .smart(.trash)
        } else if task.status == -1 {
            sidebar = .smart(.wontDo)
        } else if task.isDone {
            sidebar = .smart(.completed)
        } else {
            sidebar = .project(task.projectId)
        }
        selection = id
        pendingReveal = id
        _Concurrency.Task {
            await settle()
            unfold(id)
        }
    }

    /// Shows a task just made elsewhere (new-task card → Open full task) in Lists, in the main window.
    func openFull(_ id: String) {
        _Concurrency.Task {
            await reload()
            reveal(id)
            IntentBridge.openArea?(.lists)
            NSApp.activate()
            if let window = NSApp.windows.first(where: { $0.identifier?.rawValue.hasPrefix("main") == true && !($0 is NSPanel) }) {
                window.makeKeyAndOrderFront(nil)
            } else {
                MainWindowOpener.open?()
            }
        }
    }

    private var pendingReveal: String?

    private func unfold(_ id: String) {
        guard pendingReveal == id, let section = sections.first(where: { s in s.rows.contains { $0.task.id == id || $0.subtasks.contains { $0.id == id } } }) else { return }
        pendingReveal = nil
        if section.isCompleted { showCompleted = true } else if isCollapsed(section, in: sidebar.storageKey) { toggleCollapsed(section, in: sidebar.storageKey) }
    }
    private(set) var options = ViewOptions(sort: "", group: "", showCompleted: false, order: "", hideCompleted: false, hideDetails: false, view: "")

    /// The Summary page is shown in the list column instead of a list.
    var showingSummary = false { didSet { if showingSummary { showingStats = false; if !oldValue { Usage.opened("summary") } } } }
    var showingStats = false { didSet { if showingStats { showingSummary = false; if !oldValue { Usage.opened("stats") } } } }

    /// "list", "kanban" or "timeline" for the list being viewed (a project keeps its own, synced with TickTick).
    var viewMode: String {
        if case .project(let id) = sidebar { return projects.first { $0.id == id }?.viewMode ?? "list" }
        return options.view.isEmpty ? "list" : options.view
    }

    func setViewMode(_ mode: String) {
        if case .project(let id) = sidebar { core.listActions.setViewMode(id: id, mode: mode) } else { setOptions(options.with(view: mode == "list" ? "" : mode)) }
    }

    /// Kanban drops: a section (column) moves the task there, a priority group sets the priority, a list group moves it.
    @discardableResult
    func drop(_ ids: [String], into section: TaskSection) -> Bool {
        if section.columnId != nil || section.key == "col:none" { return drop(ids, intoColumn: section.columnId) }
        let live = ids.compactMap { index?.task(id: $0) }.filter { $0.trashedAt == nil && !$0.deleted }
        guard !live.isEmpty else { return false }
        if section.key.hasPrefix("prio:"), let p = Int32(section.key.dropFirst(5)) {
            live.forEach { core.actions.setPriority(id: $0.id, priority: p) }
            return true
        }
        if section.key.hasPrefix("list:") {
            let list = String(section.key.dropFirst(5))
            live.forEach { core.actions.move(id: $0.id, projectId: list) }
            return true
        }
        return false
    }

    /// Collapsed groups ("<list key>|<section key>"), remembered on this Mac.
    private(set) var collapsed: Set<String> = Set(UserDefaults.standard.stringArray(forKey: "tasks.collapsed") ?? [])
    /// The sidebar column (☰ in the list header toggles it).
    var columnVisibility: NavigationSplitViewVisibility = .all
    /// The calendar panel beside the task detail.
    var showCalendarPanel: Bool = UserDefaults.standard.bool(forKey: "tasks.calendarPanel") {
        didSet { UserDefaults.standard.set(showCalendarPanel, forKey: "tasks.calendarPanel") }
    }

    func isCollapsed(_ section: TaskSection, in scope: String) -> Bool { collapsed.contains("\(scope)|\(section.key)") }

    func toggleCollapsed(_ section: TaskSection, in scope: String) {
        let key = "\(scope)|\(section.key)"
        if collapsed.contains(key) { collapsed.remove(key) } else { collapsed.insert(key) }
        UserDefaults.standard.set(Array(collapsed).sorted(), forKey: "tasks.collapsed")
    }

    private(set) var index: TaskIndex?
    private(set) var sections: [TaskSection] = []
    private(set) var counts: [String: KotlinInt] = [:]
    private(set) var smartModes: [SmartList: String] = [:]
    private(set) var projects: [Project] = []
    private(set) var groups: [ProjectGroup] = []
    private(set) var tags: [Tag] = []
    private var started = false
    /// Set by the app (not in tests or snapshots): local notifications for task reminders.
    var reminders: Reminders?
    private var pendingReload: _Concurrency.Task<Void, Never>?

    /// Attachment bytes (cache + upload/download).
    let files: AttachmentFiles

    init(core: ZenTaskCore) {
        self.core = core
        files = AttachmentFiles(core: core)
    }

    func start() {
        guard !started else { return }
        started = true
        if ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil, ProcessInfo.processInfo.environment["ZENTASK_SNAPSHOT"] == nil {
            WifiPlaces.shared.start(core: core)
        }
        _Concurrency.Task { await reload() }
        _Concurrency.Task {
            for await _ in core.recordChanges { scheduleReload() }
        }
        // Today moves at midnight even when no record changes.
        _Concurrency.Task {
            for await _ in NotificationCenter.default.notifications(named: .NSCalendarDayChanged) { await reload() }
        }
    }

    // MARK: Today area

    /// The Today area's content (habits, schedule, any time, overdue), rebuilt with the index.
    private(set) var today: TodayBoard?
    /// The task shown beside Today (its own selection, so Lists keeps its own).
    var todaySelection: String? { didSet { if oldValue == nil, todaySelection != nil { Usage.opened("task_detail") } } }
    /// The Today area is on screen ("Plan my day" is offered there too).
    var todayShown: Bool { todayViews > 0 }
    /// Counted, not a Bool: while areas fade, a new Today can appear before the old one is gone.
    @ObservationIgnored private var todayViews = 0

    func showToday(_ on: Bool) {
        todayViews = max(0, todayViews + (on ? 1 : -1))
        if on { offerDayPlan() }
    }

    /// Streak, this week, daily goal and this month (Today's right side and the Progress sheet).
    private(set) var progress: DailyProgress?

    func reloadToday() async {
        guard let idx = index else { return }
        let core = self.core
        let (board, progress) = await _Concurrency.Task.detached(priority: .userInitiated) {
            (core.todayBoard(index: idx), core.progress(index: idx, monthOfMillis: nil))
        }.value
        today = board
        self.progress = progress
        let open = TimelineSuggest.shared.stillOpen(slots: suggested, board: board)
        if open != suggested { suggested = open }
    }

    // MARK: Timeline

    /// Times suggested for today's Any time tasks (not saved until accepted).
    private(set) var suggested: [SuggestedSlot] = []

    /// A short message at the bottom of Today / the Calendar, with Undo when something changed.
    struct Note {
        let id = UUID()
        let text: String
        var undo: (@MainActor () -> Void)?
    }
    var note: Note?
    @ObservationIgnored private var noteTimer: _Concurrency.Task<Void, Never>?

    func show(_ text: String, undo: (@MainActor () -> Void)? = nil) {
        noteTimer?.cancel()
        withMotion { note = Note(text: text, undo: undo) }
        noteTimer = _Concurrency.Task {
            try? await _Concurrency.Task.sleep(for: .seconds(Theme.Toast.seconds))
            guard !_Concurrency.Task.isCancelled else { return }
            withMotion { note = nil }
        }
    }

    func undoNote(_ id: UUID) {
        guard let n = note, n.id == id else { return }
        note = nil
        n.undo?()
    }

    func suggestTimes() {
        guard let today else { return }
        let slots = core.suggestTimes(board: today)
        withMotion { suggested = slots }
        if slots.isEmpty { show("No free time left today for these tasks") }
    }

    /// Snapshots: half-hour slots from [minute] on, whatever the time is now.
    func previewSuggestions(from minute: Int) {
        let start = Int64(Calendar.current.startOfDay(for: .now).timeIntervalSince1970 * 1000) + Int64(minute) * 60_000
        suggested = (today?.anyTime ?? []).enumerated().map { i, row in SuggestedSlot(row: row, start: start + Int64(i) * 1_800_000, end: start + Int64(i + 1) * 1_800_000) }
    }

    func dismissSuggestion(_ id: String) { withMotion { suggested.removeAll { $0.taskId == id } } }
    func dismissSuggestions() { withMotion { suggested = [] } }

    func moveSuggestion(_ id: String, start: Int64, end: Int64) {
        guard let i = suggested.firstIndex(where: { $0.taskId == id }) else { return }
        suggested[i] = suggested[i].at(start: start, end: end)
    }

    func accept(_ slot: SuggestedSlot) {
        withMotion { suggested.removeAll { $0.taskId == slot.taskId } }
        place(slot.taskId, start: slot.start, end: slot.end)
    }

    func acceptAll() {
        let slots = suggested
        withMotion { suggested = [] }
        let before = slots.compactMap { core.placeOnTimeline(taskId: $0.taskId, start: $0.start, end: $0.end) }
        guard !before.isEmpty else { return }
        let actions = core.actions
        show("Added \(Plural.count(before.count, "task")) to the timeline") { before.forEach { actions.restoreDates(before: $0) } }
    }

    /// Gives a task that time, with Undo.
    func place(_ id: String, start: Int64, end: Int64) {
        guard let before = core.placeOnTimeline(taskId: id, start: start, end: end) else { return }
        let actions = core.actions
        let verb = before.startDate == nil && (before.dueDate == nil || before.isAllDay) ? "Added at" : "Moved to"
        show("\(verb) \(Clock.time(start)) – \(Clock.time(end))") { actions.restoreDates(before: before) }
    }

    /// Today's Suggestions with or without a list (synced, Settings → Timeline).
    func setSuggests(_ projectId: String, _ on: Bool) {
        core.setTimelinePrefs(prefs: core.timelinePrefs().withSuggestions(projectId: projectId, on: on))
    }

    /// Puts a task on today's timeline at [minute], with its own length or the one from Settings → Timeline.
    func drop(_ id: String, atMinute minute: Int) {
        guard let task = index?.task(id: id) else { return }
        let start = Int64(Calendar.current.startOfDay(for: .now).addingTimeInterval(Double(minute) * 60).timeIntervalSince1970 * 1000)
        suggested.removeAll { $0.taskId == id }
        place(id, start: start, end: start + Int64(core.timelineMinutes(task: task)) * 60_000)
    }

    func setDailyGoal(_ goal: Int) {
        core.setDailyGoal(goal: Int32(goal))
        // The record and the index reload follow from the preference change; show the new goal at once.
        _Concurrency.Task { await reloadToday() }
    }

    /// The Progress sheet's month: another month is computed on demand.
    func progress(month: Date) async -> DailyProgress? {
        guard let idx = index else { return nil }
        let core = self.core
        let ms = KotlinLong(value: Int64(month.timeIntervalSince1970 * 1000))
        return await _Concurrency.Task.detached(priority: .userInitiated) { core.progress(index: idx, monthOfMillis: ms) }.value
    }

    /** Coalesces bursts of writes (an import, a sync page) into one reload. */
    private func scheduleReload() {
        pendingReload?.cancel()
        pendingReload = _Concurrency.Task {
            try? await _Concurrency.Task.sleep(for: .milliseconds(80))
            guard !_Concurrency.Task.isCancelled else { return }
            await reload()
        }
    }

    func reload() async {
        guard let idx = try? await core.loadIndex() else { return }
        index = idx
        projects = idx.projects.filter { $0.trashedAt == nil && !$0.deleted }
        tags = idx.tags.filter { !$0.deleted }
        groups = core.projectGroups()
        templates = core.templateActions.list()
        counts = core.sidebarCounts(index: idx)
        smartModes = Dictionary(uniqueKeysWithValues: TasksModel.allSmart.map { ($0, core.smartListMode(list: $0)) })
        recompute()
        await recomputeTask?.value
        await reloadToday()
        offerDayPlan()
        WidgetFeed.update(core: core, index: idx)
        CalSlideFeed.update(core: core, index: idx)
        if ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil { files.syncSoon() }
        await planReminders(idx)
    }

    private func planReminders(_ idx: TaskIndex) async {
        if let reminders { await reminders.reschedule(core.plannedReminders(index: idx, limit: 60, subscriptions: SubsModel.notifies)) }
    }

    /// Again, with the records as they are: what this device notifies about changed.
    func planReminders() { if let index { _Concurrency.Task { await planReminders(index) } } }

    private var recomputeTask: _Concurrency.Task<Void, Never>?
    /// The list the shown `sections` belong to (row animations only within one list).
    private var sectionsItem: SidebarItem?
    /// False for the moment between switching lists and showing the new rows (they fade in).
    private(set) var listShown = true
    private static let animatedRowLimit = 300

    /// Waits for the pending recompute (tests, snapshots).
    func settle() async { await recomputeTask?.value }

    var filters: [Filter] { index?.filters ?? [] }
    var archivedProjects: [Project] { projects.filter { $0.closed && !$0.isInbox }.sorted { $0.name < $1.name } }
    var trashedProjects: [Project] { (index?.projects ?? []).filter { $0.trashedAt != nil && !$0.deleted } }
    var currentProject: Project? { if case .project(let id) = sidebar { return projects.first { $0.id == id } }; return nil }

    func setSort(_ sort: String) { saveOptions(options.with(sort: sort)) }
    func setGroup(_ group: String) { saveOptions(options.with(group: group)) }
    func setOptions(_ o: ViewOptions) { saveOptions(o) }

    private func saveOptions(_ o: ViewOptions) {
        core.setViewOptions(filter: sidebar.filter, options: o)
        options = o
        recompute()
    }

    /// Sections for the selected list, computed off the main thread (the index is immutable).
    func recompute() {
        guard let index else { return }
        let core = self.core
        let filter = sidebar.filter
        let item = sidebar
        options = core.viewOptions(filter: filter)
        let opts = options
        recomputeTask?.cancel()
        recomputeTask = _Concurrency.Task {
            let result = await _Concurrency.Task.detached(priority: .userInitiated) { core.sections(index: index, filter: filter, options: opts) }.value
            guard !_Concurrency.Task.isCancelled, item == self.sidebar, index === self.index else { return }
            if item == self.sectionsItem {
                // Same list: rows slide in / out. Huge lists skip it (diffing thousands of rows stutters).
                let rows = result.reduce(0) { $0 + $1.rows.count }
                withAnimation(rows <= Self.animatedRowLimit ? Motion.rows : nil) { self.sections = result }
            } else {
                // Another list: fade the new one in.
                self.listShown = false
                self.sections = result
                self.sectionsItem = item
                withAnimation(Motion.fade) { self.listShown = true }
            }
        }
    }

    // MARK: Lookups

    var title: String { title(of: sidebar) }

    func title(of item: SidebarItem) -> String {
        switch item {
        case .smart(let list): Self.title(list)
        case .project(let id): projects.first { $0.id == id }?.name ?? "List"
        case .tag(let name): "#" + name
        case .custom(let id): filters.first { $0.id == id }?.name ?? "Smart list"
        }
    }

    func count(_ item: SidebarItem) -> Int {
        Int(counts[core.filterKey(filter: item.filter)]?.int32Value ?? 0)
    }

    var selectedTask: ZTask? {
        guard let selection else { return nil }
        return index?.task(id: selection)
    }

    func items(of task: ZTask) -> [ChecklistItem] { index?.items(taskId: task.id) ?? [] }
    func subtasks(of task: ZTask) -> [ZTask] { index?.subtasks(taskId: task.id) ?? [] }
    func projectName(_ id: String) -> String { projects.first { $0.id == id }?.name ?? "Inbox" }
    func tagColor(_ name: String) -> String? { tags.first { $0.name == name }?.color }

    func day(of task: ZTask) -> Date? {
        guard let index, let ms = core.taskDayMillis(index: index, task: task) else { return nil }
        return Date(timeIntervalSince1970: Double(ms.int64Value) / 1000)
    }

    var listProjects: [Project] {
        projects.filter { !$0.isInbox && !$0.closed }.sorted { $0.sortOrder < $1.sortOrder }
    }

    // MARK: Actions

    /// Lists quick add may file into: the Inbox and open (not archived) lists.
    var quickAddProjects: [Project] { projects.filter { !$0.closed } }

    func quickAdd(_ text: String, ignored: Set<Int> = []) {
        let skip = Set(withoutDates(text, ignored).map { KotlinInt(int: Int32($0)) })
        guard let task = core.quickAdd(text: text, filter: sidebar.filter, projects: quickAddProjects, ignored: skip) else { return }
        selectCreated(task.id)
    }

    /// Adds to today from outside the main window (the menu bar), whatever list is open there. False = nothing to add.
    @discardableResult
    func addToday(_ text: String) -> Bool {
        let skip = Set(withoutDates(text, []).map { KotlinInt(int: Int32($0)) })
        return core.quickAdd(text: text, filter: TaskFilterSmart(list: .today), projects: quickAddProjects, ignored: skip) != nil
    }

    func parse(_ text: String, ignored: Set<Int> = []) -> QuickAdd {
        core.parseQuickAdd(text: text, projects: quickAddProjects, ignored: Set(withoutDates(text, ignored).map { KotlinInt(int: Int32($0)) }))
    }

    /// With date recognition off (Settings → General), every date word is kept as text.
    private func withoutDates(_ text: String, _ ignored: Set<Int>) -> Set<Int> {
        guard UserDefaults.standard.object(forKey: "quickadd.dates") as? Bool == false else { return ignored }
        let first = core.parseQuickAdd(text: text, projects: quickAddProjects, ignored: Set(ignored.map { KotlinInt(int: Int32($0)) }))
        return ignored.union(first.tokens.filter { $0.kind == .date }.map { Int($0.start) })
    }

    /// The sound chosen in Settings → General for completing a task ("" = none).
    static func playCompletionSound() {
        let name = UserDefaults.standard.string(forKey: "sound.complete") ?? "Pop"
        guard !name.isEmpty else { return }
        NSSound(named: NSSound.Name(name))?.play()
    }

    /// Tasks just ticked: shown checked for a moment before they are completed (and leave the list).
    private(set) var completing: Set<String> = []

    func toggleComplete(_ task: ZTask) {
        if task.isDone || task.status == -1 { core.actions.uncomplete(id: task.id); return }
        guard !completing.contains(task.id) else { return }
        Self.playCompletionSound()
        guard !Motion.reduced else { core.actions.complete(id: task.id); return }
        withAnimation(Motion.pop) { _ = completing.insert(task.id) }
        let id = task.id
        let previous = completionTask
        completionTask = _Concurrency.Task {
            try? await _Concurrency.Task.sleep(for: Theme.Anim.completeDelay)
            await previous?.value
            core.actions.complete(id: id)
            completing.remove(id)
        }
    }

    private var completionTask: _Concurrency.Task<Void, Never>?

    /// Waits for ticked tasks to be completed (tests).
    func finishCompleting() async { await completionTask?.value }

    func isCompleting(_ id: String) -> Bool { completing.contains(id) }

    // MARK: Templates

    private(set) var templates: [TaskTemplate] = []

    /** A new task from a template, in the list being viewed; selects it. */
    func use(template: TaskTemplate) {
        guard let t = core.templateActions.use(id: template.id, filter: sidebar.filter, projectId: currentProject?.id) else { return }
        selectCreated(t.id)
    }

    // MARK: Plan my day

    /// Open tasks dated before today.
    var overdueCount: Int { index.map { Int(core.overdueCount(index: $0)) } ?? 0 }

    func moveOverdueToToday() {
        guard let index else { return }
        _ = core.moveOverdueToToday(index: index)
    }

    /// Settings → General: open "Plan my day" the first time Today is shown each day.
    static let planDayAutoKey = "planDay.auto"
    private static let planDayShownKey = "planDay.lastShown"

    /// Opens "Plan my day" once a day, on Today, when there is something to plan (and the setting is on).
    func offerDayPlan() {
        guard sidebar == .smart(.today) || todayShown, sheet == nil, let index,
              UserDefaults.standard.object(forKey: Self.planDayAutoKey) as? Bool ?? true,
              ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil,
              ProcessInfo.processInfo.environment["ZENTASK_SNAPSHOT"] == nil else { return }
        let today = Int(core.todayStamp())
        guard UserDefaults.standard.integer(forKey: Self.planDayShownKey) != today else { return }
        guard !core.dayPlan(index: index).isEmpty else { return }
        UserDefaults.standard.set(today, forKey: Self.planDayShownKey)
        sheet = .planDay
    }

    // MARK: Drag and drop

    /// Drops dragged task ids onto a sidebar item: a list moves them, Today/Tomorrow dates them,
    /// a tag tags them. Ids that no longer exist (or are in Trash) are ignored. Returns whether anything changed.
    @discardableResult
    func drop(_ ids: [String], onto item: SidebarItem) -> Bool {
        let live = ids.compactMap { index?.task(id: $0) }.filter { $0.trashedAt == nil && !$0.deleted }
        guard !live.isEmpty else { return false }
        let actions = core.actions
        for task in live {
            switch item {
            case .project(let id):
                if task.projectId == id { continue } // dropped on its own list: keep its section
                actions.move(id: task.id, projectId: id)
            case .smart(.inbox): actions.move(id: task.id, projectId: "inbox")
            case .smart(.today), .smart(.tomorrow):
                let day = Calendar.current.startOfDay(for: item == .smart(.today) ? .now : Calendar.current.date(byAdding: .day, value: 1, to: .now)!)
                actions.moveToDay(id: task.id, day: Int64(day.timeIntervalSince1970 * 1000))
            case .tag(let name): actions.setTags(id: task.id, tags: task.tags + [name])
            default: return false
            }
        }
        return true
    }

    /// Drops tasks onto a section header: they move into that section of the current list.
    @discardableResult
    func drop(_ ids: [String], intoColumn columnId: String?) -> Bool {
        let live = ids.compactMap { index?.task(id: $0) }.filter { $0.trashedAt == nil }
        guard case .project(let projectId) = sidebar, !live.isEmpty else { return false }
        let rows = sections.first { $0.columnId == columnId }?.rows ?? []
        var after = rows.last?.task.id
        for task in live {
            if task.projectId != projectId { core.actions.move(id: task.id, projectId: projectId) }
            core.listActions.reorderTask(id: task.id, after: after, before: nil, columnId: columnId, setColumn: true)
            after = task.id
        }
        return true
    }

    /// Reorders rows inside one section (List.onMove): places the moved task between its new neighbours.
    func move(in section: TaskSection, from source: IndexSet, to destination: Int) {
        var ids = section.rows.map(\.task.id)
        let moving = source.map { ids[$0] }
        ids.move(fromOffsets: source, toOffset: destination)
        for id in moving {
            guard let i = ids.firstIndex(of: id) else { continue }
            // Only a list's own sections set the column; any other grouping keeps the task's section.
            let columnSection = section.columnId != nil || (options.group.isEmpty || options.group == "column")
            core.listActions.reorderTask(
                id: id, after: i > 0 ? ids[i - 1] : nil, before: i + 1 < ids.count ? ids[i + 1] : nil,
                columnId: section.columnId, setColumn: columnSection
            )
        }
        if options.sort != "manual" && !isProjectDefaultManual { setSort("manual") }
    }

    /// Lists sort by hand-made order by default; a manual move elsewhere switches that list to manual.
    private var isProjectDefaultManual: Bool {
        if case .project = sidebar { return options.sort.isEmpty }
        return false
    }

    func trashSelected() {
        guard let task = selectedTask else { return }
        if task.trashedAt != nil { return }
        core.actions.trash(id: task.id)
        selection = nil
    }

    nonisolated static let allSmart: [SmartList] = [.today, .tomorrow, .next7Days, .inbox, .all, .completed, .wontDo, .trash]

    /// Sidebar visibility from Settings → Smart lists (Show / Show if not empty / Hide).
    func shows(_ list: SmartList) -> Bool {
        switch smartModes[list] ?? "show" {
        case "hide": return false
        case "nonempty": return count(.smart(list)) > 0 || sidebar == .smart(list)
        default: return true
        }
    }

    static func title(_ list: SmartList) -> String {
        switch list {
        case .all: "All"
        case .today: "Today"
        case .tomorrow: "Tomorrow"
        case .next7Days: "Next 7 days"
        case .inbox: "Inbox"
        case .completed: "Completed"
        case .wontDo: "Won't do"
        case .trash: "Trash"
        }
    }

    static func symbol(_ list: SmartList) -> String {
        switch list {
        case .all: "square.stack"
        case .today: "sun.max"
        case .tomorrow: "sunrise"
        case .next7Days: "calendar"
        case .inbox: "tray"
        case .completed: "checkmark.circle"
        case .wontDo: "xmark.circle"
        case .trash: "trash"
        }
    }
}

extension ZTask {
    var isDone: Bool { status == 2 || status == 1 }
}

extension ViewOptions {
    /// A copy with some fields changed (Kotlin data classes have no default arguments in Swift).
    func with(sort: String? = nil, group: String? = nil, order: String? = nil, hideCompleted: Bool? = nil, hideDetails: Bool? = nil, view: String? = nil) -> ViewOptions {
        ViewOptions(sort: sort ?? self.sort, group: group ?? self.group, showCompleted: showCompleted, order: order ?? self.order,
                    hideCompleted: hideCompleted ?? self.hideCompleted, hideDetails: hideDetails ?? self.hideDetails, view: view ?? self.view)
    }
}
