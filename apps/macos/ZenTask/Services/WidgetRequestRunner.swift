import Foundation
import WidgetKit
@preconcurrency import ZenTaskShared

/// Applies what was pressed on the widgets. They can't open the database (the app is the only one that writes it), so each
/// press waits as a file in `widget-inbox/`: applied within seconds while ZenTask runs, else when it opens.
@MainActor
final class WidgetRequestRunner {
    static let shared = WidgetRequestRunner()

    private var tasks: TasksModel?
    private var watch: DispatchSourceFileSystemObject?
    private var running: _Concurrency.Task<Void, Never>?
    private var again = false

    func start(tasks: TasksModel, signedIn: Bool) {
        guard WidgetFeed.enabled, self.tasks == nil else { return }
        self.tasks = tasks
        let folder = WidgetInbox.live.folder
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let fd = open(folder.path, O_EVTONLY)
        if fd >= 0 {
            let source = DispatchSource.makeFileSystemObjectSource(fileDescriptor: fd, eventMask: .write, queue: .main)
            source.setEventHandler { MainActor.assumeIsolated { WidgetRequestRunner.shared.run() } }
            source.setCancelHandler { close(fd) }
            source.activate()
            watch = source
        }
        _Concurrency.Task {
            // Presses from before the launch are old: what the phone changed since then has to be here first, to win.
            if signedIn { await firstSync(tasks.core) }
            run()
        }
    }

    /// The first answer of the server, or 8 seconds.
    private func firstSync(_ core: ZenTaskCore) async {
        await withTaskGroup(of: Void.self) { group in
            group.addTask {
                for await status in core.syncStatus {
                    switch onEnum(of: status) {
                    case .synced, .failed: return
                    default: continue
                    }
                }
            }
            group.addTask { try? await _Concurrency.Task.sleep(for: .seconds(8)) }
            await group.next()
            group.cancelAll()
        }
    }

    private func run() {
        guard running == nil else { again = true; return }
        running = _Concurrency.Task {
            repeat {
                again = false
                await pass()
            } while again
            running = nil
        }
    }

    private func pass() async {
        guard let tasks else { return }
        let now = Int64(Date.now.timeIntervalSince1970 * 1000)
        let files = WidgetInbox.live.files()
        guard !files.isEmpty else { return }
        // A ticked task stays on the widget for a moment and can be unticked there: only the last press counts.
        let wait = files.compactMap(\.press).map { min($0.at + WidgetPress.linger - now, WidgetPress.linger) }.max() ?? 0
        if wait > 0 {
            try? await _Concurrency.Task.sleep(for: .milliseconds(wait))
            again = true
            return
        }
        let applied = Self.apply(files, core: tasks.core)
        await tasks.reload()
        await WidgetFeed.flush()
        // Only now: without its file a tick would show open again until the new data is written.
        for f in files { try? FileManager.default.removeItem(at: f.url) }
        if !applied { WidgetCenter.shared.reloadAllTimelines() }
    }

    /// Applies the last press for each thing; false = something couldn't be, so the widgets show more than is true.
    static func apply(_ files: [(url: URL, press: WidgetPress?)], core: ZenTaskCore) -> Bool {
        var all = true
        for press in files.compactMap(\.press).latest {
            guard let data = try? JSONEncoder().encode(press), let request = core.widgetRequest(text: String(decoding: data, as: UTF8.self)) else { all = false; continue }
            var outcome = WidgetOutcome.broken
            if press.kind == .habit, let id = press.items.first?.id {
                CheckIns.change(core, habitId: id, stamp: Int32(press.day)) { outcome = core.applyWidgetRequest(request: request) }
            } else {
                outcome = core.applyWidgetRequest(request: request)
            }
            if outcome != .applied, outcome != .already { all = false }
        }
        return all
    }
}
