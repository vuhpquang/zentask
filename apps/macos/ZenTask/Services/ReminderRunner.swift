import AppKit
import Foundation
@preconcurrency import ZenTaskShared

/// What macOS can't schedule ahead: rules that depend on where the Mac is or on opening it, automatic scripts, and what
/// follows a finished habit. Looks once a minute; every reminder has an id that is the same all day, so none shows twice.
@MainActor
final class ReminderRunner {
    static let shared = ReminderRunner()

    private var core: ZenTaskCore?
    private var reminders: Reminders?
    private weak var habits: HabitsModel?
    private var lastMinute: Int?
    private var lastStamp: Int32 = 0

    private static let shownKey = "reminders.shown"
    private static let openedKey = "mac.openedOn"

    private init() {}

    func start(core: ZenTaskCore, reminders: Reminders, habits: HabitsModel) {
        guard self.core == nil else { return }
        self.core = core
        self.reminders = reminders
        self.habits = habits
        _Concurrency.Task.detached(priority: .utility) {
            core.habits.startRewards()
            _ = core.habits.settle()
        }
        // Turning the screen on is opening the Mac; so is starting the app at login.
        NSWorkspace.shared.notificationCenter.addObserver(forName: NSWorkspace.screensDidWakeNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { ReminderRunner.shared.opened() }
        }
        opened()
        _Concurrency.Task {
            while !_Concurrency.Task.isCancelled {
                await tick()
                // Just after the next full minute.
                let second = Date.now.timeIntervalSince1970.truncatingRemainder(dividingBy: 60)
                try? await _Concurrency.Task.sleep(for: .seconds(60 - second + 0.5), tolerance: .seconds(1))
            }
        }
    }

    // MARK: Every minute

    private func tick() async {
        guard let core else { return }
        let now = Calendar.current.dateComponents([.hour, .minute], from: .now)
        let minute = (now.hour ?? 0) * 60 + (now.minute ?? 0)
        let stamp = core.todayStamp()
        let newDay = stamp != lastStamp
        // After sleep or a slow minute, whatever came up in between still counts; yesterday's doesn't.
        let from = newDay ? minute : (lastMinute ?? minute - 1) + 1
        lastMinute = minute
        lastStamp = stamp
        let inside = WifiPlaces.shared.inside
        let (live, scripts) = await _Concurrency.Task.detached(priority: .utility) {
            if newDay { _ = core.habits.settle() }
            return (core.habits.hasLiveRules() ? core.habits.liveReminders(inside: inside, fromMinute: Int32(from)) : [], core.habits.scriptsDue())
        }.value
        for r in live { deliver(r) }
        for r in scripts where ScriptRunner.shared.runsHere(core.habits.habit(id: r.habitId)) { deliver(r) }
    }

    /// The screen came on, or the app started.
    private func opened() {
        guard let core else { return }
        let today = Int(core.todayStamp())
        let first = UserDefaults.standard.integer(forKey: Self.openedKey) != today
        UserDefaults.standard.set(today, forKey: Self.openedKey)
        for r in core.habits.macReminders(first: first) { deliver(r) }
    }

    /// Arrived at or left a place by Wi-Fi: scripts that wait for it.
    func place(_ placeId: String, trigger: String) {
        guard let core else { return }
        for r in core.habits.placeScripts(placeId: placeId, trigger: trigger) { deliver(r) }
    }

    /// Shows a reminder once a day, or runs its script when that is automatic here.
    private func deliver(_ r: PlannedReminder) {
        guard let core, firstTime(r.id) else { return }
        if r.script == HabitScript.companion.AUTO, let habit = core.habits.habit(id: r.habitId), ScriptRunner.shared.runsHere(habit) {
            ScriptRunner.shared.run(habit, asked: false)
        } else {
            reminders?.show(r)
        }
    }

    /// Remembers the ids of today.
    private func firstTime(_ id: String) -> Bool {
        let day = "\(core?.todayStamp() ?? 0)"
        var shown = UserDefaults.standard.stringArray(forKey: Self.shownKey) ?? []
        if shown.first != day { shown = [day] }
        guard !shown.contains(id) else { return false }
        UserDefaults.standard.set(shown + [id], forKey: Self.shownKey)
        return true
    }

    // MARK: A habit was finished on this Mac

    func finished(_ habitId: String) {
        guard let core, let reminders else { return }
        let done = core.habits.habit(id: habitId)
        for next in core.habits.nextInStack(habitId: habitId) { reminders.nextInStack(next.habit, after: done?.name ?? "", stamp: next.todayStamp) }
        for r in core.habits.doneReminders(habitId: habitId) { deliver(r) }
        // A whole stack pays; hidden screens don't reload, so do it here.
        _Concurrency.Task.detached(priority: .utility) { _ = core.habits.settle() }
    }

    // MARK: Waiting

    func waitOver(_ habit: Habit, at date: Date, minutes: Int32) { reminders?.waitOver(habit, at: date, minutes: minutes) }

    func cancelWait(_ habitId: String) { reminders?.cancelWait(habitId) }

    /// Answered in the notification.
    func waited(_ habitId: String, won: Bool) {
        guard let core else { return }
        habits?.forgetWait(habitId)
        if won { _ = core.habits.urgeWon(habitId: habitId) } else { core.habits.slip(habitId: habitId, stamp: core.todayStamp()) }
    }
}
