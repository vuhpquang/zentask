import Foundation

/// What the desktop widgets show, written by the app as JSON into its Application Support folder (`widget.json`) and read by
/// the sandboxed widget extension. It holds a week, so the widgets stay right when the day changes while ZenTask is closed.
/// `Shared/WidgetDay.swift` turns it into today at a given moment.
struct WidgetSnapshot: Codable, Equatable {
    /// A task, or an event of the calendar.
    struct Line: Codable, Equatable, Identifiable {
        var id: String
        var title: String
        var isTask = true
        /// 0 none, 1 low, 3 medium, 5 high.
        var priority = 0
        /// `#RRGGBB` of the calendar or the task's list.
        var color: String?
        /// The real times, epoch milliseconds (an event that began yesterday keeps its start); nil = no hour.
        var start: Int64?
        var end: Int64?
        /// The date of the task as stored (its start, else its due date): what a tick is checked against.
        var was: Int64?
        /// The day it was for (yyyyMMdd), only for overdue ones.
        var day: Int?
        /// Ticked on the widget a moment ago (never written by the app).
        var ticked = false

        private enum CodingKeys: String, CodingKey { case id, title, isTask, priority, color, start, end, was, day }

        /// When it stops being "now": a task with a time but no length counts as half an hour, like in the Calendar.
        var over: Int64 {
            let s = start ?? 0, e = end ?? 0
            return e > s ? e : s + 30 * 60_000
        }
    }

    struct Day: Codable, Equatable {
        /// yyyyMMdd
        var stamp: Int
        var allDay: [Line] = []
        /// In time order.
        var timed: [Line] = []
        var anyTime: [Line] = []
    }

    struct Habit: Codable, Equatable, Identifiable {
        var id: String
        var name: String
        /// A drawing of `habit-icons.json`, else an emoji.
        var icon: String?
        var emoji: String?
        var tone: String
        /// "12 days in a row", "5 of 8 glasses".
        var line: String
        /// Part of today's amount, 0…1; nil = a yes / no habit. Habits with an amount open the app.
        var share: Double?
        /// Days of the week ahead it is due (yyyyMMdd), today first when it is due or done today.
        var days: [Int]
        /// Done on the day of the snapshot.
        var done: Bool
    }

    /// A habit to stay away from.
    struct Quit: Codable, Equatable, Identifiable {
        var id: String
        var name: String
        var icon: String?
        var emoji: String?
        var tone: String
        /// Clean days, on the day of the snapshot.
        var count: Int
        /// "Wait 5 min".
        var wait: Int
    }

    struct Countdown: Codable, Equatable, Identifiable {
        var id: String
        var name: String
        /// The day (yyyyMMdd).
        var stamp: Int
    }

    /// A list the Today widget can show.
    struct List: Codable, Equatable, Identifiable {
        var id: String
        var name: String
        /// Its open tasks: the dated ones first.
        var lines: [Line]
    }

    /// A subscription and one of its dates.
    struct Sub: Codable, Equatable, Identifiable {
        var id: String
        var name: String
        /// A drawing of `habit-icons.json`, else the letter.
        var icon: String?
        var letter: String
        var tone: String
        /// The day (yyyyMMdd).
        var due: Int
        /// Paid by hand, so it can be ticked off; the others pay themselves.
        var byHand: Bool
        var late: Bool
        /// "2 days late", "Mon", "22 Jan".
        var line: String
        /// "Mon 18 Jan" and "in 4 days".
        var day: String
        var away: String
        /// Ticked on the widget a moment ago (never written by the app).
        var paid = false

        private enum CodingKeys: String, CodingKey { case id, name, icon, letter, tone, due, byHand, late, line, day, away }
    }

    /// The subscriptions as they stand on one day, so that the widget stays right while ZenTask is closed. No amounts.
    struct Subs: Codable, Equatable {
        /// yyyyMMdd
        var stamp: Int
        /// False until a currency is picked.
        var ready = true
        /// How many need an answer.
        var needs = 0
        /// The next date of all, whatever is late.
        var next: Sub?
        /// Late ones first, then by date; each subscription once.
        var rows: [Sub] = []
    }

    /// The colours of one look, `#RRGGBB`.
    struct Colours: Codable, Equatable {
        var card, window, text, secondary, track, line, accent, onAccent, soft, softInk, high, medium, low, none, done, overdue: String

        static let light = Colours(card: "#FBFBFC", window: "#E9E9EE", text: "#121219", secondary: "#3D3F50", track: "#DEDEE5", line: "#CFCFD9", accent: "#4044BE", onAccent: "#FFFFFF",
                                   soft: "#D9DAF4", softInk: "#2B2E86", high: "#C8403C", medium: "#CF7C31", low: "#3D70C6", none: "#8A8C9F", done: "#2D875E", overdue: "#982E31")
        static let dark = Colours(card: "#24262E", window: "#1B1C22", text: "#E7E8EF", secondary: "#B0B3C3", track: "#353744", line: "#353744", accent: "#8D91F2", onAccent: "#17181D",
                                  soft: "#33355E", softInk: "#BBBDFA", high: "#EF706B", medium: "#EFA35D", low: "#79A5EF", none: "#74778B", done: "#5BC394", overdue: "#F28984")
    }

    /// Raised when a widget of the version before can't read the file.
    static let version = 2
    var version = WidgetSnapshot.version
    /// The day it was written for (yyyyMMdd).
    var day: Int
    /// Tasks completed on that day.
    var doneToday = 0
    /// Open tasks dated before `day`.
    var overdue: [Line] = []
    /// `day` and the week after it.
    var days: [Day] = []
    var habits: [Habit] = []
    var quits: [Quit] = []
    var countdowns: [Countdown] = []
    var lists: [List] = []
    /// One for each day of `days`; nil in a file of a version without subscriptions.
    var subs: [Subs]?
    var light = Colours.light
    var dark = Colours.dark

    // MARK: File

    static let fileName = "widget.json"
    /// Where the widgets leave what was pressed (`WidgetRequest`).
    static let inboxName = "widget-inbox"

    /// `~/Library/Application Support/ZenTask[-dev]/` (the real home, also from inside the sandbox).
    static func folder(dev: Bool) -> URL {
        let home: String = {
            if let pw = getpwuid(getuid()), let dir = pw.pointee.pw_dir { return String(cString: dir) }
            return NSHomeDirectory()
        }()
        return URL(fileURLWithPath: home).appendingPathComponent("Library/Application Support/\(dev ? "ZenTask-dev" : "ZenTask")", isDirectory: true)
    }

    static func inbox(dev: Bool) -> URL { folder(dev: dev).appendingPathComponent(inboxName, isDirectory: true) }

    /// The debug app and its widgets keep their own folder.
    static let isDev: Bool = {
        let id = Bundle.main.bundleIdentifier ?? ""
        return id.hasSuffix(".dev") || id.contains(".dev.")
    }()

    /// nil = nothing written yet, or by another version of the app.
    static func load(dev: Bool) -> WidgetSnapshot? {
        guard let data = try? Data(contentsOf: folder(dev: dev).appendingPathComponent(fileName)) else { return nil }
        return decode(data)
    }

    static func decode(_ data: Data) -> WidgetSnapshot? {
        guard let s = try? JSONDecoder().decode(WidgetSnapshot.self, from: data), s.version == version else { return nil }
        return s
    }
}

/// Days as yyyyMMdd in the Mac's zone.
enum DayStamp {
    static func of(_ date: Date, _ calendar: Calendar = .current) -> Int {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return (c.year ?? 0) * 10_000 + (c.month ?? 0) * 100 + (c.day ?? 0)
    }

    /// Midnight of the day.
    static func date(_ stamp: Int, _ calendar: Calendar = .current) -> Date {
        calendar.date(from: DateComponents(year: stamp / 10_000, month: stamp / 100 % 100, day: stamp % 100)) ?? .distantPast
    }

    /// Days from one stamp to another.
    static func distance(_ from: Int, _ to: Int, _ calendar: Calendar = .current) -> Int {
        calendar.dateComponents([.day], from: date(from, calendar), to: date(to, calendar)).day ?? 0
    }
}

/// The names a widget's Edit panel offers and what they stand for; nil = the widget's default.
enum WidgetChoice {
    static let today = "Today", week = "Next 7 days", next = "Next one"

    static func lists(_ s: WidgetSnapshot?) -> [String] { unique([today, week] + (s?.lists ?? []).map(\.name)) }
    static func list(_ name: String?, _ s: WidgetSnapshot?) -> String? {
        switch name {
        case nil, today: nil
        case week: "week"
        default: s?.lists.first { $0.name == name }?.id
        }
    }

    static func quits(_ s: WidgetSnapshot?) -> [String] { unique((s?.quits ?? []).map(\.name)) }
    static func quit(_ name: String?, _ s: WidgetSnapshot?) -> String? { s?.quits.first { $0.name == name }?.id }

    static func countdowns(_ s: WidgetSnapshot?) -> [String] { unique([next] + (s?.countdowns ?? []).map(\.name)) }
    static func countdown(_ name: String?, _ s: WidgetSnapshot?) -> String? { name == next ? nil : s?.countdowns.first { $0.name == name }?.id }

    private static func unique(_ names: [String]) -> [String] {
        var seen: Set<String> = []
        return names.filter { seen.insert($0).inserted }
    }
}
