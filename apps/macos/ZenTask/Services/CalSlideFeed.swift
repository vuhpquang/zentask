import Foundation
@preconcurrency import ZenTaskShared

/// The JSON CalSlide reads (version 1). A file format: add fields, never rename. A nil `color` is omitted.
struct CalSlideFeedFile: Codable, Equatable {
    struct List: Codable, Equatable { var id: String; var name: String; var color: String? }
    struct Item: Codable, Equatable {
        var id: String; var taskId: String; var listId: String; var title: String
        var start: Int64; var end: Int64; var allDay: Bool; var done: Bool
    }
    var version = 1
    var generatedAt: Int64 = 0
    var lists: [List]
    var items: [Item]

    /// Equality that ignores `generatedAt`.
    func sameContent(as other: CalSlideFeedFile) -> Bool { version == other.version && lists == other.lists && items == other.items }

    static let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.outputFormatting = [.sortedKeys]
        return e
    }()
}

/// Builds, compares and writes the file, one job at a time (an actor), off the main thread.
private actor CalSlideFeedWriter {
    private var written: CalSlideFeedFile?
    private var diskChecked = false

    func write(core: ZenTaskCore, index: TaskIndex, url: URL) {
        if _Concurrency.Task.isCancelled { return }
        var feed = CalSlideFeed.make(core: core, index: index)
        if !diskChecked {
            diskChecked = true
            if let data = try? Data(contentsOf: url), let old = try? JSONDecoder().decode(CalSlideFeedFile.self, from: data) { written = old }
        }
        if let written, written.sameContent(as: feed), FileManager.default.fileExists(atPath: url.path) { return }
        feed.generatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        do {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try CalSlideFeedFile.encoder.encode(feed).write(to: url, options: .atomic)
            written = feed
        } catch {
            written = nil
        }
    }

    func remove(url: URL) {
        written = nil
        diskChecked = true
        try? FileManager.default.removeItem(at: url)
    }
}

/// Writes `calendar-feed.json` (next to `widget.json`) so CalSlide, the owner's read-only calendar viewer,
/// can show dated tasks on this Mac. Debounced ~1 s after the last reload, built off the main thread, only
/// rewritten when the content changed; deleted when sharing is turned off.
@MainActor
enum CalSlideFeed {
    static let settingKey = "calslide.feed"
    nonisolated static let fileName = "calendar-feed.json"

    private static let writer = CalSlideFeedWriter()
    private static var pending: _Concurrency.Task<Void, Never>?
    private static var source: (core: ZenTaskCore, index: TaskIndex)?
    private static let enabled: Bool = {
        let env = ProcessInfo.processInfo.environment
        return env["XCTestConfigurationFilePath"] == nil && env["ZENTASK_SNAPSHOT"] == nil
    }()

    static var isOn: Bool { UserDefaults.standard.object(forKey: settingKey) as? Bool ?? true }

    nonisolated static func fileURL() -> URL {
        let dev = Bundle.main.bundleIdentifier?.hasSuffix(".dev") == true
        let name = dev ? "ZenTask-dev" : "ZenTask"
        return FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent(name, isDirectory: true).appendingPathComponent(fileName)
    }

    static func update(core: ZenTaskCore, index: TaskIndex) {
        guard enabled else { return }
        source = (core, index)
        guard isOn else { return }
        schedule()
    }

    /// Call when the setting changes: writes the feed from the last known data, or deletes the file.
    static func settingChanged() {
        guard enabled else { return }
        pending?.cancel()
        if isOn {
            if source != nil { schedule(delay: .zero) }
        } else {
            let writer = writer
            let url = fileURL()
            let previous = pending
            // Runs after the job before it, so a write still in flight can't recreate the file afterwards.
            pending = _Concurrency.Task.detached(priority: .utility) {
                await previous?.value
                await writer.remove(url: url)
            }
        }
    }

    private static func schedule(delay: Duration = .seconds(1)) {
        guard let (core, index) = source else { return }
        pending?.cancel()
        let writer = writer
        let url = fileURL()
        let previous = pending
        // Jobs run in order (a cancelled write returns at once; a removal always finishes first), so the
        // last setting wins: off → on quickly ends with the file written.
        pending = _Concurrency.Task.detached(priority: .utility) {
            await previous?.value
            if delay > .zero { try? await _Concurrency.Task.sleep(for: delay) }
            if _Concurrency.Task.isCancelled { return }
            await writer.write(core: core, index: index, url: url)
        }
    }

    nonisolated static func make(core: ZenTaskCore, index: TaskIndex) -> CalSlideFeedFile {
        let f = core.calendarFeed(index: index)
        return CalSlideFeedFile(
            lists: f.lists.map { .init(id: $0.id, name: $0.name, color: $0.color) },
            items: f.items.map { .init(id: $0.id, taskId: $0.taskId, listId: $0.listId, title: $0.title, start: $0.start, end: $0.end, allDay: $0.allDay, done: $0.done) })
    }
}
