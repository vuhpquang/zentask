import AppKit
import CryptoKit
import Darwin
import Foundation
import Observation
@preconcurrency import ZenTaskShared

/// Runs the commands habits carry. Habits sync, so a command may come from another device: one runs here only after it was
/// approved on this Mac for that habit (typed in this Mac's editor, or confirmed in the alert that shows it). Running by
/// itself is approved separately, so a synced change from "On click" to "Automatic" still asks.
@MainActor
@Observable
final class ScriptRunner {
    static let shared = ScriptRunner()

    struct Run {
        let started: Date
        let stamp: Int32
        fileprivate let process: Process
        /// When it is stopped unless it is given more time.
        fileprivate(set) var limit: Date
        fileprivate var warned = false
        fileprivate var ending: Ending?
    }

    fileprivate enum Ending { case stopped, tooLong }

    /// How the last run went; kept on this Mac.
    struct Last: Codable {
        let at: Date
        let worked: Bool
        let stopped: Bool
        let seconds: Double
        /// The last lines it printed.
        let tail: String
    }

    private(set) var running: [String: Run] = [:]
    private(set) var last: [String: Last]
    @ObservationIgnored private var core: ZenTaskCore?
    @ObservationIgnored private var reminders: Reminders?
    /// The command being tried in the editor.
    @ObservationIgnored private var trying: Process?

    private static let approvedKey = "script.approved"
    private static let runsKey = "script.runs"
    /// How long before the limit it says so.
    private static let notice: TimeInterval = 60

    private init() {
        last = UserDefaults.standard.data(forKey: Self.runsKey).flatMap { try? JSONDecoder().decode([String: Last].self, from: $0) } ?? [:]
    }

    func start(core: ZenTaskCore, reminders: Reminders) {
        guard self.core == nil else { return }
        self.core = core
        self.reminders = reminders
        // Nothing keeps running (and nobody would hear how it went) once the app is gone.
        NotificationCenter.default.addObserver(forName: NSApplication.willTerminateNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated {
                let all = ScriptRunner.shared.running.values.map(\.process) + [ScriptRunner.shared.trying].compactMap { $0 }
                for process in all where process.isRunning { ProcessTree.signal(process.processIdentifier, SIGTERM) }
            }
        }
    }

    // MARK: Approval

    nonisolated static func hash(_ cmd: String) -> String {
        SHA256.hash(data: Data(cmd.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    /// One habit's command, and whether it may run by itself.
    nonisolated static func approvalKey(_ habitId: String, _ cmd: String, automatic: Bool) -> String {
        hash([habitId, automatic ? "auto" : "run", cmd.trimmingCharacters(in: .whitespacesAndNewlines)].joined(separator: "\0"))
    }

    func isApproved(_ habitId: String, _ script: HabitScript, automatic: Bool = false) -> Bool {
        (UserDefaults.standard.stringArray(forKey: Self.approvedKey) ?? []).contains(Self.approvalKey(habitId, script.cmd, automatic: automatic))
    }

    func approve(_ habitId: String, _ script: HabitScript, automatic: Bool) {
        var all = UserDefaults.standard.stringArray(forKey: Self.approvedKey) ?? []
        for key in Set([false, automatic]).map({ Self.approvalKey(habitId, script.cmd, automatic: $0) }) where !all.contains(key) { all.append(key) }
        UserDefaults.standard.set(all, forKey: Self.approvedKey)
    }

    /// Saved in this Mac's editor. Only what was changed there counts: a command that came with sync, or was switched to
    /// automatic elsewhere, still asks.
    func approveEdited(_ habitId: String, _ script: HabitScript, was old: HabitScript?) {
        let typed = script.cmd.trimmingCharacters(in: .whitespacesAndNewlines) != old?.cmd.trimmingCharacters(in: .whitespacesAndNewlines)
        if typed || (script.mode != old?.mode && isApproved(habitId, script)) { approve(habitId, script, automatic: script.isAutomatic) }
    }

    /// An automatic script this Mac runs by itself: its reminder isn't shown.
    func runsHere(_ habit: Habit?) -> Bool {
        guard let habit, let script = HabitScript.companion.parse(json: habit.script) else { return false }
        return script.isAutomatic && isApproved(habit.id, script, automatic: true)
    }

    private enum Answer { case cancel, once, always }

    /// Shows the command exactly as it would run. Return does nothing here: running it takes a click.
    private func confirm(_ habit: Habit, _ script: HabitScript) -> Answer {
        let alert = NSAlert()
        alert.messageText = "Run this script on this Mac?"
        let box = Self.commandBox(Self.visible(script.cmd))
        alert.informativeText = "For the habit \u{201C}\(Self.shortName(habit.name))\u{201D}." + (box.overflows ? " The command is longer than the box: scroll to read all of it." : "")
        alert.accessoryView = box.view
        alert.addButton(withTitle: script.isAutomatic ? "Run Automatically" : "Run").keyEquivalent = ""
        if script.isAutomatic { alert.addButton(withTitle: "Run Once") }
        alert.addButton(withTitle: "Cancel").keyEquivalent = "\u{1B}"
        NSApp.activate()
        switch alert.runModal() {
        case .alertFirstButtonReturn: return .always
        case .alertSecondButtonReturn: return script.isAutomatic ? .once : .cancel
        default: return .cancel
        }
    }

    private static func commandBox(_ text: String) -> (view: NSView, overflows: Bool) {
        let size = NSSize(width: Theme.Habits.confirmWidth, height: Theme.Habits.confirmHeight)
        let scroll = NSTextView.scrollableTextView()
        scroll.frame = NSRect(origin: .zero, size: size)
        scroll.borderType = .bezelBorder
        scroll.autohidesScrollers = false
        guard let view = scroll.documentView as? NSTextView else { return (scroll, false) }
        view.string = text
        view.font = .monospacedSystemFont(ofSize: NSFont.systemFontSize, weight: .regular)
        view.isEditable = false
        view.textContainerInset = NSSize(width: Theme.Space.xs, height: Theme.Space.s)
        guard let layout = view.layoutManager, let container = view.textContainer else { return (scroll, false) }
        layout.ensureLayout(for: container)
        return (scroll, layout.usedRect(for: container).height + 2 * Theme.Space.s > size.height)
    }

    /// Control, direction-changing and invisible characters written out, so a command can't look like another one.
    nonisolated static func visible(_ text: String) -> String {
        text.unicodeScalars.map { s in
            if s == "\n" || s == "\t" { return String(s) }
            switch s.properties.generalCategory {
            case .control, .format, .lineSeparator, .paragraphSeparator, .privateUse, .unassigned: return "\\u{" + String(s.value, radix: 16, uppercase: true) + "}"
            case .spaceSeparator where s != " ": return "\\u{" + String(s.value, radix: 16, uppercase: true) + "}"
            default: return String(s)
            }
        }.joined()
    }

    nonisolated static func shortName(_ name: String) -> String {
        let line = visible(name.split(whereSeparator: \.isWhitespace).joined(separator: " "))
        return line.count > 60 ? line.prefix(59) + "…" : line
    }

    // MARK: Running

    /// [asked] = the user pressed Run. Otherwise only an approved command starts.
    func run(_ habit: Habit, asked: Bool) {
        guard running[habit.id] == nil, let core, let script = HabitScript.companion.parse(json: habit.script) else { return }
        if !isApproved(habit.id, script, automatic: script.isAutomatic) {
            guard asked else { return }
            switch confirm(habit, script) {
            case .cancel: return
            case .once: break
            case .always: approve(habit.id, script, automatic: script.isAutomatic)
            }
            // The alert waits for an answer; it may have been started elsewhere by then.
            guard running[habit.id] == nil else { return }
        }
        let id = habit.id, log = Self.logFile(id), started = Date.now
        do {
            let process = try Self.launch(script.cmd, log: log) { code in
                _Concurrency.Task { @MainActor in ScriptRunner.shared.finished(id, code: code) }
            }
            running[id] = Run(started: started, stamp: core.todayStamp(), process: process, limit: started.addingTimeInterval(Double(script.stopAfter) * 60 + Self.notice))
            Usage.opened("habit_script_run")
            watch(id, started: started)
        } catch {
            keep(id, Last(at: started, worked: false, stopped: false, seconds: 0, tail: error.localizedDescription))
            if script.tellFail { reminders?.scriptFailed(habit, reason: "It couldn't start.", line: error.localizedDescription) }
        }
    }

    /// Stops exactly this script and what it started.
    func stop(_ id: String) { end(id, .stopped) }

    /// "Give it time": as long again.
    func extend(_ id: String) {
        guard let script = HabitScript.companion.parse(json: core?.habits.habit(id: id)?.script) else { return }
        running[id]?.limit = Date.now.addingTimeInterval(Double(script.stopAfter) * 60 + Self.notice)
        running[id]?.warned = false
    }

    private func end(_ id: String, _ why: Ending) {
        guard let run = running[id], run.ending == nil else { return }
        running[id]?.ending = why
        ProcessTree.stop(run.process.processIdentifier)
    }

    /// Says so a minute before the limit, then stops it.
    private func watch(_ id: String, started: Date) {
        _Concurrency.Task {
            while let run = running[id], run.started == started {
                if Date.now >= run.limit { end(id, .tooLong); return }
                if !run.warned, Date.now >= run.limit.addingTimeInterval(-Self.notice) {
                    running[id]?.warned = true
                    if let habit = core?.habits.habit(id: id) {
                        reminders?.scriptStillGoing(habit, minutes: Int(Date.now.timeIntervalSince(started) / 60))
                    }
                }
                try? await _Concurrency.Task.sleep(for: .seconds(1))
            }
        }
    }

    private func finished(_ id: String, code: Int32) {
        guard let run = running.removeValue(forKey: id), let core else { return }
        let seconds = Date.now.timeIntervalSince(run.started)
        let worked = code == 0 && run.ending == nil
        let tail = Self.tail(of: Self.logFile(id))
        keep(id, Last(at: run.started, worked: worked, stopped: run.ending != nil, seconds: seconds, tail: tail))
        reminders?.scriptEnded(id)
        guard let habit = core.habits.habit(id: id), let script = HabitScript.companion.parse(json: habit.script) else { return }
        if worked {
            guard script.checkIn else { return }
            let before = CheckIns.isDone(core, id, run.stamp)
            CheckIns.change(core, habitId: id, stamp: run.stamp) { core.habitMarkDone(habitId: id, stamp: run.stamp) }
            if !before { reminders?.scriptWorked(habit, stamp: run.stamp, seconds: seconds) }
        } else if script.tellFail, run.ending != .stopped {
            let reason = run.ending == .tooLong ? "Not checked in. It ran too long, so ZenTask stopped it." : "Not checked in. It stopped with exit code \(code)."
            reminders?.scriptFailed(habit, reason: reason, line: tail.split(separator: "\n").last.map(String.init) ?? "")
        }
    }

    private func keep(_ id: String, _ run: Last) {
        last[id] = run
        if let data = try? JSONEncoder().encode(last) { UserDefaults.standard.set(data, forKey: Self.runsKey) }
    }

    func showLog(_ id: String) { NSWorkspace.shared.open(Self.logFile(id)) }

    // MARK: Trying a command in the editor

    /// Runs [cmd] once without checking anything in.
    func test(_ cmd: String, minutes: Int32) async -> Last {
        let log = Self.logFile("test"), started = Date.now
        do {
            let code: Int32 = try await withCheckedThrowingContinuation { next in
                let process: Process
                do { process = try Self.launch(cmd, log: log) { next.resume(returning: $0) } } catch { next.resume(throwing: error); return }
                trying = process
                _Concurrency.Task {
                    try? await _Concurrency.Task.sleep(for: .seconds(Double(minutes) * 60))
                    if process.isRunning { ProcessTree.stop(process.processIdentifier) }
                }
            }
            return Last(at: started, worked: code == 0, stopped: false, seconds: Date.now.timeIntervalSince(started), tail: Self.tail(of: log))
        } catch {
            return Last(at: started, worked: false, stopped: false, seconds: 0, tail: error.localizedDescription)
        }
    }

    // MARK: Process

    /// The user's own login shell, so `npm`, `brew` tools and paths work as in their terminal. Output goes to [log].
    private static func launch(_ cmd: String, log: URL, done: @escaping @Sendable (Int32) -> Void) throws -> Process {
        try FileManager.default.createDirectory(at: log.deletingLastPathComponent(), withIntermediateDirectories: true)
        FileManager.default.createFile(atPath: log.path, contents: nil, attributes: [.posixPermissions: 0o600])
        let out = try FileHandle(forWritingTo: log)
        let process = Process()
        process.executableURL = URL(fileURLWithPath: ProcessInfo.processInfo.environment["SHELL"] ?? "/bin/zsh")
        process.arguments = ["-ilc", cmd]
        process.currentDirectoryURL = FileManager.default.homeDirectoryForCurrentUser
        process.standardInput = FileHandle.nullDevice
        process.standardOutput = out
        process.standardError = out
        process.terminationHandler = { p in
            try? out.close()
            done(p.terminationReason == .uncaughtSignal ? 128 + p.terminationStatus : p.terminationStatus)
        }
        try process.run()
        return process
    }

    /// The id as a file name. Ids sync too, so one that isn't plain letters and digits is replaced by its hash.
    nonisolated static func logName(_ id: String) -> String {
        let plain = !id.isEmpty && id.utf8.count <= 80 && id.unicodeScalars.allSatisfy { $0.isASCII && ($0.properties.isAlphabetic || ("0"..."9").contains($0) || $0 == "_" || $0 == "-") }
        return (plain ? id : hash(id)) + ".log"
    }

    /// Application Support/ZenTask/scripts/<habit id>.log: the last run only.
    static func logFile(_ id: String) -> URL {
        let folder = (Bundle.main.bundleIdentifier ?? "").hasSuffix(".dev") ? "ZenTask-dev" : "ZenTask"
        return FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent(folder).appendingPathComponent("scripts").appendingPathComponent(logName(id))
    }

    /// The last printed lines, without terminal colours.
    nonisolated static func tail(of url: URL, lines: Int = 4) -> String {
        guard let handle = try? FileHandle(forReadingFrom: url) else { return "" }
        defer { try? handle.close() }
        let end = (try? handle.seekToEnd()) ?? 0
        try? handle.seek(toOffset: end > 4096 ? end - 4096 : 0)
        let text = String(decoding: (try? handle.readToEnd()) ?? Data(), as: UTF8.self)
        return clean(text).split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.suffix(lines).joined(separator: "\n")
    }

    nonisolated static func clean(_ text: String) -> String {
        text.replacingOccurrences(of: "\u{1B}\\[[0-9;?]*[A-Za-z]", with: "", options: .regularExpression)
            .replacingOccurrences(of: "\u{1B}\\][^\u{07}]*\u{07}", with: "", options: .regularExpression)
    }
}

/// One process and everything it started, found through the system's process table: never by name.
enum ProcessTree {
    private struct Member: Hashable { let pid: pid_t; let started: UInt64 }

    /// Asks the tree to end, and ends what is still there after three seconds.
    static func stop(_ root: pid_t) {
        let members = tree(root)
        for m in members { kill(m.pid, SIGTERM) }
        DispatchQueue.global().asyncAfter(deadline: .now() + 3) {
            // The same process, not a newer one that got its number.
            for m in members where started(m.pid) == m.started { kill(m.pid, SIGKILL) }
        }
    }

    static func signal(_ root: pid_t, _ sig: Int32) { for m in tree(root) { kill(m.pid, sig) } }

    static func pids(_ root: pid_t) -> [pid_t] { tree(root).map(\.pid) }

    private static func tree(_ root: pid_t) -> [Member] {
        guard root > 1, let at = started(root) else { return [] }
        var out = [Member(pid: root, started: at)], next = 0
        while next < out.count {
            for child in children(out[next].pid) where !out.contains(where: { $0.pid == child }) {
                if let at = started(child) { out.append(Member(pid: child, started: at)) }
            }
            next += 1
        }
        return out
    }

    private static func children(_ pid: pid_t) -> [pid_t] {
        var buffer = [pid_t](repeating: 0, count: 512)
        let count = proc_listchildpids(pid, &buffer, Int32(buffer.count * MemoryLayout<pid_t>.size))
        return count > 0 ? buffer.prefix(Int(count)).filter { $0 > 1 } : []
    }

    private static func started(_ pid: pid_t) -> UInt64? {
        var info = proc_bsdinfo()
        let size = Int32(MemoryLayout<proc_bsdinfo>.size)
        guard proc_pidinfo(pid, PROC_PIDTBSDINFO, 0, &info, size) == size else { return nil }
        return info.pbi_start_tvsec * 1_000_000 + info.pbi_start_tvusec
    }
}
