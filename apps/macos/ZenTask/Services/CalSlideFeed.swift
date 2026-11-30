import Foundation
@preconcurrency import ZenTaskShared

/// Writes `calendar-feed.json` (next to `widget.json`) so CalSlide, the owner's read-only calendar viewer,
/// can show dated tasks on this Mac. Only when the content changed; atomic; deleted when sharing is off.
/// The format is a file format (version 1): add fields, never rename.
@MainActor
enum CalSlideFeed {
    static let settingKey = "calslide.feed"
    static let fileName = "calendar-feed.json"

    struct Feed: Codable, Equatable {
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
        func sameContent(as other: Feed) -> Bool { version == other.version && lists == other.lists && items == other.items }
    }

    private static var latest: Feed?
    private static var written: Feed?
    private static let enabled: Bool = {
        let env = ProcessInfo.processInfo.environment
        return env["XCTestConfigurationFilePath"] == nil && env["ZENTASK_SNAPSHOT"] == nil
    }()

    static var isOn: Bool { UserDefaults.standard.object(forKey: settingKey) as? Bool ?? true }

    static func fileURL() -> URL {
        let dev = Bundle.main.bundleIdentifier?.hasSuffix(".dev") == true
        let name = dev ? "ZenTask-dev" : "ZenTask"
        return FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent(name, isDirectory: true).appendingPathComponent(fileName)
    }

    static func update(core: ZenTaskCore, index: TaskIndex) {
        guard enabled else { return }
        latest = make(core: core, index: index)
        sync()
    }

    /// Call when the setting changes: writes the last known feed, or deletes the file.
    static func settingChanged() {
        guard enabled else { return }
        sync()
    }

    private static func sync() {
        let url = fileURL()
        guard isOn else {
            written = nil
            try? FileManager.default.removeItem(at: url)
            return
        }
        guard var feed = latest else { return }
        if let written, written.sameContent(as: feed), FileManager.default.fileExists(atPath: url.path) { return }
        feed.generatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        do {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try encoder.encode(feed).write(to: url, options: .atomic)
            written = feed
        } catch {
            written = nil
        }
    }

    private static let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.outputFormatting = [.sortedKeys]
        return e
    }()

    static func make(core: ZenTaskCore, index: TaskIndex) -> Feed {
        let f = core.calendarFeed(index: index)
        return Feed(
            lists: f.lists.map { .init(id: $0.id, name: $0.name, color: $0.color) },
            items: f.items.map { .init(id: $0.id, taskId: $0.taskId, listId: $0.listId, title: $0.title, start: $0.start, end: $0.end, allDay: $0.allDay, done: $0.done) })
    }
}
