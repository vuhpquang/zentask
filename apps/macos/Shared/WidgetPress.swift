import Foundation

/// One press on a widget, as a file in `widget-inbox/`: the widget can't open the database, so the app applies it through the
/// shared core (`WidgetRequests.kt`, which has the rules). It says the state wanted, never "flip".
struct WidgetPress: Codable, Equatable {
    enum Kind: String, Codable {
        case task, habit
        /// Moves overdue tasks to `day`.
        case today
        /// Paid, for the date `day`.
        case subscription
    }

    struct Item: Codable, Equatable {
        var id: String
        /// The date the widget showed the task with.
        var was: Int64?
    }

    var id = UUID().uuidString
    var kind: Kind
    var items: [Item]
    var done = true
    /// yyyyMMdd
    var day = 0
    /// Epoch milliseconds.
    var at: Int64

    /// How long a ticked task stays on the widget, checked, before it leaves the list. The app waits as long, so a slip of the
    /// hand can be taken back; macOS takes the next press only once the widget is drawn again, half a second or more after this one.
    static let linger: Int64 = 3000

    /// What the press is about: of two for the same thing only the later one counts.
    var subject: String { kind.rawValue + "|" + (kind == .today ? "" : items.first?.id ?? "") + (kind == .habit || kind == .subscription ? "@\(day)" : "") }
}

extension [WidgetPress] {
    /// The last press for each thing, in the order they were made.
    var latest: [WidgetPress] {
        var last: [String: WidgetPress] = [:]
        for p in self where last[p.subject].map({ $0.at <= p.at }) ?? true { last[p.subject] = p }
        return last.values.sorted { ($0.at, $0.id) < ($1.at, $1.id) }
    }
}

/// The folder of presses that wait for the app.
struct WidgetInbox {
    let folder: URL

    static let live = WidgetInbox(folder: WidgetSnapshot.inbox(dev: WidgetSnapshot.isDev))

    /// Every file, unreadable ones with nil.
    func files() -> [(url: URL, press: WidgetPress?)] {
        let urls = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil, options: .skipsHiddenFiles)) ?? []
        return urls.filter { $0.pathExtension == "json" }.map { url in
            (url, (try? Data(contentsOf: url)).flatMap { try? JSONDecoder().decode(WidgetPress.self, from: $0) })
        }
    }

    func pending() -> [WidgetPress] { files().compactMap(\.press).latest }

    /// The app makes the folder; the sandbox lets the widget write inside it only.
    func write(_ press: WidgetPress) throws {
        try JSONEncoder().encode(press).write(to: folder.appendingPathComponent(press.id + ".json"), options: .atomic)
    }
}
