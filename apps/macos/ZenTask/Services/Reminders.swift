import AppKit
import Foundation
import UserNotifications
@preconcurrency import ZenTaskShared

/// Schedules ZenTask's local notifications (task and habit reminders, subscriptions, countdowns, the morning summary;
/// planned in shared `NotificationPlanner`) and handles their actions (Complete, Check in, Snooze…).
/// Planned requests have ids starting `zt.` so rescheduling replaces exactly those; snoozes use `zs.`, what the Mac
/// says by itself (scripts, stacks, waits) `zn.`; both survive reschedules.
@MainActor
final class Reminders: NSObject, UNUserNotificationCenterDelegate {
    private enum Category {
        static let task = "zentask.task"
        static let habit = "zentask.habit"
        static let plain = "zentask.plain"
        static let countdown = "zentask.countdown"
        static let script = "zentask.script"
        static let scriptDone = "zentask.script.done"
        static let scriptFailed = "zentask.script.failed"
        static let scriptGoing = "zentask.script.going"
        static let askQuit = "zentask.ask.quit"
        static let askLimit = "zentask.ask.limit"
        static let wait = "zentask.wait"
        static let device = "zentask.device"
    }
    /// Actions of a notification (their ids are only read back by this version's handler).
    private enum Act {
        static let complete = "complete"
        static let checkIn = "checkin"
        static let undo = "undo"
        static let run = "script.run"
        static let stop = "script.stop"
        static let extend = "script.extend"
        static let log = "script.log"
        static let clean = "ask.clean"
        static let slipped = "ask.slipped"
        static let amount = "ask.amount"
        static let won = "wait.won"
        static let gaveIn = "wait.gavein"
        static let knownDevice = "device.known"
        static let signItOut = "device.signout"
    }
    /// Kinds only this Mac makes, next to `PlannedReminder.KIND_*`.
    private enum Kind {
        static let script = "script"
        static let wait = "wait"
        static let device = "device"
    }
    private static let snoozePrefix = "snooze."
    /// Louder and longer than the default sound ("loudly, like an alarm"); made by scripts/make-alarm.py.
    private static let alarm = UNNotificationSound(named: UNNotificationSoundName("alarm.caf"))

    private let center = UNUserNotificationCenter.current()
    private let core: ZenTaskCore

    init(core: ZenTaskCore) {
        self.core = core
        super.init()
        center.delegate = self
        let snoozes = Snooze.shared.ALL.map { UNNotificationAction(identifier: Self.snoozePrefix + $0, title: Snooze.shared.title(option: $0)) }
        func category(_ id: String, _ actions: [UNNotificationAction]) -> UNNotificationCategory {
            UNNotificationCategory(identifier: id, actions: actions, intentIdentifiers: [])
        }
        func action(_ id: String, _ title: String) -> UNNotificationAction { UNNotificationAction(identifier: id, title: title) }
        center.setNotificationCategories(Set([
            category(Category.task, [action(Act.complete, "Complete")] + snoozes),
            category(Category.habit, [action(Act.checkIn, "Done")] + snoozes),
            category(Category.plain, []),
            category(Category.countdown, snoozes),
            // A script may need the screen (a browser it opens), so Run brings nothing forward by itself.
            category(Category.script, [action(Act.run, "Run"), action(Self.snoozePrefix + Snooze.shared.ONE_HOUR, "Later")]),
            category(Category.scriptDone, [action(Act.undo, "Undo")]),
            category(Category.scriptFailed, [action(Act.run, "Try again"), action(Act.log, "Show log")]),
            category(Category.scriptGoing, [action(Act.extend, "Give it time"), action(Act.stop, "Stop")]),
            category(Category.askQuit, [action(Act.clean, "Stayed clean"), action(Act.slipped, "I slipped")]),
            category(Category.askLimit, [UNTextInputNotificationAction(identifier: Act.amount, title: "Add", options: [], textInputButtonTitle: "Add", textInputPlaceholder: "Amount"), action(Act.clean, "None")]),
            category(Category.wait, [action(Act.won, "I made it"), action(Act.gaveIn, "I slipped")]),
            category(Category.device, [action(Act.knownDevice, "It was me"), UNNotificationAction(identifier: Act.signItOut, title: "Sign it out", options: .destructive)]),
        ] + SubNotice.categories))
    }

    /// Replaces our pending notifications with [planned]. Asks for permission the first time there is one to show.
    func reschedule(_ planned: [PlannedReminder]) async {
        let ours = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix("zt.") }
        center.removePendingNotificationRequests(withIdentifiers: ours)
        // This Mac runs these by itself when their time comes (ReminderRunner).
        let planned = planned.filter { $0.script != HabitScript.companion.AUTO || !ScriptRunner.shared.runsHere(core.habits.habit(id: $0.habitId)) }
        await clearAnswered()
        syncBeforeSubscriptions(planned)
        guard !planned.isEmpty else { return }
        guard await authorized(ask: true) else { return }
        let sound = core.notificationPrefs().sound
        for reminder in planned {
            let date = Date(timeIntervalSince1970: Double(reminder.fireAt) / 1000)
            try? await center.add(request(id: reminder.id, content: content(for: reminder, at: date, sound: sound), at: date))
        }
    }

    /// Takes away what was said about a subscription and no longer holds: paid, kept, moved or cancelled, here or on another device.
    private func clearAnswered() async {
        let again = "zs." // put off until tomorrow
        func outdated(_ ids: [String]) -> [String] {
            let gone = Set(core.subscriptions.outdated(shown: ids.map { $0.hasPrefix(again) ? String($0.dropFirst(again.count)) : $0 }))
            return ids.filter { gone.contains($0.hasPrefix(again) ? String($0.dropFirst(again.count)) : $0) }
        }
        center.removeDeliveredNotifications(withIdentifiers: outdated(await center.deliveredNotifications().map(\.request.identifier)))
        center.removePendingNotificationRequests(withIdentifiers: outdated(await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(again) }))
    }

    private var earlySync: _Concurrency.Task<Void, Never>?

    /// Syncs just before the next one about a subscription, so that what was paid on the phone this morning isn't said here.
    private func syncBeforeSubscriptions(_ planned: [PlannedReminder]) {
        earlySync?.cancel()
        let early = Int64(Theme.Subs.syncAhead * 1000)
        guard let next = planned.filter({ $0.id.hasPrefix(SubReminders.shared.PREFIX) }).map(\.fireAt).min() else { return }
        let wait = next - early - Int64(Date.now.timeIntervalSince1970 * 1000)
        guard wait > 0 else { return }
        earlySync = _Concurrency.Task { [core] in
            try? await _Concurrency.Task.sleep(for: .milliseconds(wait))
            if !_Concurrency.Task.isCancelled { core.requestSync() }
        }
    }

    /// The system's notification permission for ZenTask.
    func permission() async -> UNAuthorizationStatus {
        await center.notificationSettings().authorizationStatus
    }

    /// Whether notifications may be shown; asks once when [ask] and the user hasn't decided yet.
    func authorized(ask: Bool) async -> Bool {
        var status = await center.notificationSettings().authorizationStatus
        if status == .notDetermined && ask {
            _ = try? await center.requestAuthorization(options: [.alert, .sound])
            status = await center.notificationSettings().authorizationStatus
        }
        return status == .authorized || status == .provisional
    }

    private func content(for r: PlannedReminder, at date: Date, sound: Bool) -> UNMutableNotificationContent {
        let content = UNMutableNotificationContent()
        switch r.kind {
        case PlannedReminder.companion.KIND_TASK:
            content.title = r.title.isEmpty ? "Task" : r.title
            content.body = date.formatted(date: .omitted, time: .shortened)
            content.categoryIdentifier = Category.task
        case PlannedReminder.companion.KIND_HABIT:
            content.title = r.title
            content.body = r.body
            content.categoryIdentifier = r.script == HabitScript.companion.ASK || r.script == HabitScript.companion.AUTO ? Category.script : Category.habit
        case PlannedReminder.companion.KIND_ASK:
            content.title = r.title
            content.body = r.body
            content.categoryIdentifier = core.habits.habit(id: r.habitId)?.kind == HabitKind.limit.rawValue ? Category.askLimit : Category.askQuit
        case PlannedReminder.companion.KIND_COUNTDOWN:
            content.title = r.title
            content.body = r.body
            content.categoryIdentifier = Category.countdown
        default:
            content.title = r.title
            content.body = r.body
            content.categoryIdentifier = SubNotice.category(r.buttons) ?? Category.plain
        }
        content.sound = r.loud ? Self.alarm : sound ? .default : nil
        content.interruptionLevel = r.loud ? .timeSensitive : .active
        content.userInfo = [
            "loud": r.loud, "kind": r.kind, "taskId": r.taskId, "habitId": r.habitId, "subId": r.subId, "stamp": Int(r.stamp),
            "title": content.title, "body": content.body, "category": content.categoryIdentifier,
        ]
        return content
    }

    private func request(id: String, content: UNNotificationContent, at date: Date) -> UNNotificationRequest {
        let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute, .second], from: date)
        return UNNotificationRequest(identifier: id, content: content, trigger: UNCalendarNotificationTrigger(dateMatching: parts, repeats: false))
    }

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .sound, .list]
    }

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        let action = response.actionIdentifier
        let requestId = response.notification.request.identifier
        let payload = Payload(info, text: (response as? UNTextInputNotificationResponse)?.userText ?? "")
        await MainActor.run { handle(action: action, requestId: requestId, payload: payload) }
    }

    /// The parts of a notification's userInfo the actions need (Sendable copy).
    private struct Payload: Sendable {
        let kind: String
        let taskId: String
        let habitId: String
        let subId: String
        let deviceId: String
        let stamp: Int32
        let title: String
        let body: String
        let category: String
        let loud: Bool
        /// Typed into the notification.
        let text: String

        init(_ info: [AnyHashable: Any], text: String) {
            self.text = text
            loud = info["loud"] as? Bool ?? false
            kind = info["kind"] as? String ?? PlannedReminder.companion.KIND_TASK
            taskId = info["taskId"] as? String ?? ""
            habitId = info["habitId"] as? String ?? ""
            subId = info["subId"] as? String ?? ""
            deviceId = info["deviceId"] as? String ?? ""
            stamp = Int32(info["stamp"] as? Int ?? 0)
            title = info["title"] as? String ?? ""
            body = info["body"] as? String ?? ""
            category = info["category"] as? String ?? Category.task
        }
    }

    private func handle(action: String, requestId: String, payload: Payload) {
        if let outcome = SubNotice.answer(action, id: payload.subId, due: payload.stamp, center: core.subscriptions) {
            switch outcome {
            case .done: break
            case .tomorrow: snooze(payload, option: Snooze.shared.TOMORROW, requestId: requestId)
            case .cancel: LinkRouter.open(.subscription(payload.subId, cancel: true))
            }
            return
        }
        switch action {
        case Act.complete:
            if !payload.taskId.isEmpty { core.actions.complete(id: payload.taskId) }
        case Act.checkIn:
            guard !payload.habitId.isEmpty else { return }
            CheckIns.change(core, habitId: payload.habitId, stamp: payload.stamp) { core.habitMarkDone(habitId: payload.habitId, stamp: payload.stamp) }
        case Act.undo: core.habitClear(habitId: payload.habitId, stamp: payload.stamp)
        case Act.run: if let habit = core.habits.habit(id: payload.habitId) { ScriptRunner.shared.run(habit, asked: true) }
        case Act.stop: ScriptRunner.shared.stop(payload.habitId)
        case Act.extend: ScriptRunner.shared.extend(payload.habitId)
        case Act.log: ScriptRunner.shared.showLog(payload.habitId)
        case Act.clean: core.habits.clean(habitId: payload.habitId, stamp: payload.stamp)
        case Act.slipped: core.habits.slip(habitId: payload.habitId, stamp: payload.stamp)
        case Act.amount:
            if let amount = AmountPopover.number(payload.text), amount > 0 { core.habitAdd(habitId: payload.habitId, stamp: payload.stamp, amount: amount) } else { NSApp.activate() }
        case Act.won: ReminderRunner.shared.waited(payload.habitId, won: true)
        case Act.gaveIn: ReminderRunner.shared.waited(payload.habitId, won: false)
        case Act.knownDevice: break
        case Act.signItOut:
            // With whatever it let in itself. If it can't be reached now, the devices page says so.
            _Concurrency.Task { do { try await core.account.signOut(id: payload.deviceId, withLetIn: true) } catch { MenuBarActions.openSettings(.account) } }
        case let a where a.hasPrefix(Self.snoozePrefix):
            snooze(payload, option: String(a.dropFirst(Self.snoozePrefix.count)), requestId: requestId)
        case UNNotificationDefaultActionIdentifier:
            open(payload)
        default:
            break
        }
    }

    /// Shows the same notification again later, under a `zs.` id that reschedules leave alone.
    private func snooze(_ p: Payload, option: String, requestId: String) {
        let date = Date(timeIntervalSince1970: Double(core.snoozeUntil(option: option)) / 1000)
        let content = UNMutableNotificationContent()
        content.title = p.title
        content.body = p.body
        content.categoryIdentifier = p.category
        content.sound = p.loud ? Self.alarm : core.notificationPrefs().sound ? .default : nil
        content.interruptionLevel = p.loud ? .timeSensitive : .active
        content.userInfo = ["loud": p.loud, "kind": p.kind, "taskId": p.taskId, "habitId": p.habitId, "subId": p.subId, "stamp": Int(p.stamp), "title": p.title, "body": p.body, "category": p.category]
        let base = requestId.hasPrefix("zs.") ? String(requestId.dropFirst(3)) : requestId
        center.add(request(id: "zs.\(base)", content: content, at: date))
    }

    private func open(_ p: Payload) {
        if p.kind == Kind.device { return MenuBarActions.openSettings(.account) }
        if [PlannedReminder.companion.KIND_SUB, PlannedReminder.companion.KIND_SUB_ASK, PlannedReminder.companion.KIND_SUB_SUMMARY].contains(p.kind) {
            return LinkRouter.open(p.subId.isEmpty ? .area(RailTab.subs.rawValue) : .subscription(p.subId))
        }
        if p.kind == PlannedReminder.companion.KIND_TASK, !p.taskId.isEmpty, let url = URL(string: "zentask://task/\(p.taskId)") {
            NSWorkspace.shared.open(url)
        } else {
            NSApp.activate()
            if !p.habitId.isEmpty { IntentBridge.openHabit?(p.habitId) }
        }
    }

    // MARK: Shown right away

    /// A reminder whose moment is now (ReminderRunner), if that sort of notification is on.
    func show(_ r: PlannedReminder) {
        let prefs = core.notificationPrefs()
        guard r.kind == PlannedReminder.companion.KIND_TASK ? prefs.tasks : prefs.habits else { return }
        post(r.id, content(for: r, at: .now, sound: prefs.sound))
    }

    /// The next one in the stack.
    func nextInStack(_ habit: Habit, after: String, stamp: Int32) {
        let hasScript = HabitScript.companion.parse(json: habit.script) != nil
        guard core.notificationPrefs().habits else { return }
        post("zn.stack.\(habit.id).\(stamp)", content(habit, title: habit.name, body: "After \(after)", category: hasScript ? Category.script : Category.habit, stamp: stamp))
    }

    /// "Wait 5 min" is over.
    func waitOver(_ habit: Habit, at date: Date, minutes: Int32) {
        let content = content(habit, title: habit.name, body: "\(minutes) min are over. Did it pass?", category: Category.wait, kind: Kind.wait, stamp: core.todayStamp())
        _Concurrency.Task {
            guard await authorized(ask: true) else { return }
            try? await center.add(request(id: "zn.wait.\(habit.id)", content: content, at: date))
        }
    }

    func cancelWait(_ habitId: String) { center.removePendingNotificationRequests(withIdentifiers: ["zn.wait.\(habitId)"]) }

    // MARK: Devices

    /// "MacBook signed in", on every device but the phone that let it in. Told only once it was really handed to the system; until then the core keeps it.
    func watchDevices() {
        _Concurrency.Task {
            for await devices in core.account.arrivals {
                for device in devices where await deviceCameIn(device) { core.account.acknowledge(ids: [device.id]) }
            }
        }
    }

    private func deviceCameIn(_ device: DeviceInfo) async -> Bool {
        guard await authorized(ask: true) else { return false }
        let content = UNMutableNotificationContent()
        content.title = "\(device.name) signed in"
        content.body = DeviceText.shared.arrival(device: device)
        content.categoryIdentifier = Category.device
        content.sound = .default
        content.userInfo = ["kind": Kind.device, "deviceId": device.id]
        do {
            try await center.add(UNNotificationRequest(identifier: "zn.device.\(device.id)", content: content, trigger: nil))
            return true
        } catch {
            return false
        }
    }

    // MARK: Scripts

    private static func scriptId(_ habitId: String) -> String { "zn.script.\(habitId)" }

    func scriptWorked(_ habit: Habit, stamp: Int32, seconds: Double) {
        let row = core.habits.rows().first { $0.habit.id == habit.id }
        let run = row.flatMap { $0.stats.currentStreak > 1 ? HabitText.run($0) + ". " : nil } ?? ""
        post(Self.scriptId(habit.id), content(habit, title: "\(habit.name) is done", body: run + "Took \(Self.duration(seconds)).", category: Category.scriptDone, kind: Kind.script, stamp: stamp))
    }

    func scriptFailed(_ habit: Habit, reason: String, line: String) {
        let content = content(habit, title: "The \(habit.name) script failed", body: line.isEmpty ? reason : reason + "\n" + line, category: Category.scriptFailed, kind: Kind.script, stamp: core.todayStamp())
        post(Self.scriptId(habit.id), content)
    }

    func scriptStillGoing(_ habit: Habit, minutes: Int) {
        post(Self.scriptId(habit.id), content(habit, title: "The \(habit.name) script has run for \(minutes) min", body: "ZenTask stops it in 1 min.", category: Category.scriptGoing, kind: Kind.script, stamp: core.todayStamp()))
    }

    /// Takes "still going" away once it isn't.
    func scriptEnded(_ habitId: String) { center.removeDeliveredNotifications(withIdentifiers: [Self.scriptId(habitId)]) }

    /// "48 s", "1 min 48 s".
    static func duration(_ seconds: Double) -> String {
        let s = max(1, Int(seconds.rounded()))
        return s < 60 ? "\(s) s" : s % 60 == 0 ? "\(s / 60) min" : "\(s / 60) min \(s % 60) s"
    }

    private func content(_ habit: Habit, title: String, body: String, category: String, kind: String = PlannedReminder.companion.KIND_HABIT, stamp: Int32) -> UNMutableNotificationContent {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.categoryIdentifier = category
        content.sound = core.notificationPrefs().sound ? .default : nil
        content.userInfo = ["kind": kind, "taskId": "", "habitId": habit.id, "stamp": Int(stamp), "title": title, "body": body, "category": category]
        return content
    }

    private func post(_ id: String, _ content: UNNotificationContent) {
        _Concurrency.Task {
            guard await authorized(ask: true) else { return }
            try? await center.add(UNNotificationRequest(identifier: id, content: content, trigger: nil))
        }
    }

    /// A test notification (Settings → Notifications), in five seconds.
    func sendTest() async -> Bool {
        guard await authorized(ask: true) else { return false }
        let content = UNMutableNotificationContent()
        content.title = "ZenTask"
        content.body = "Notifications are on"
        content.sound = core.notificationPrefs().sound ? .default : nil
        content.categoryIdentifier = Category.plain
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)
        try? await center.add(UNNotificationRequest(identifier: "zs.test", content: content, trigger: trigger))
        return true
    }
}
