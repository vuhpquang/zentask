import Foundation

/// Where a click on a widget goes: `zentask://…?from=widget`, read by `WidgetLink.init(url:)` in the app.
enum WidgetLink: Equatable {
    case task(String)
    /// An area of the main window (`RailTab`'s raw values: today, calendar, habits, countdown…).
    case area(String)
    case week
    case habit(String)
    case newHabit
    /// Opens the habit and starts its wait.
    case wait(String)
    /// A subscription's details; [cancel] also opens its two steps.
    case subscription(String, cancel: Bool = false)
    /// The new-task card, for today, or with a day (yyyyMMdd) and maybe an hour (minutes after midnight).
    case add(day: Int?, minute: Int?)

    var url: URL {
        var c = URLComponents()
        c.scheme = "zentask"
        var query: [URLQueryItem] = []
        switch self {
        case .task(let id): c.host = "task"; c.path = "/" + id
        case .area(let name): c.host = "area"; c.path = "/" + name
        case .week: c.host = "week"
        case .habit(let id): c.host = "habit"; c.path = "/" + id
        case .newHabit: c.host = "habit"
        case .wait(let id): c.host = "wait"; c.path = "/" + id
        case .subscription(let id, let cancel):
            c.host = "subscription"; c.path = "/" + id
            if cancel { query.append(.init(name: "cancel", value: "1")) }
        case .add(let day, let minute):
            c.host = "add"
            if let day { query.append(.init(name: "day", value: "\(day)")) }
            if let minute { query.append(.init(name: "at", value: "\(minute)")) }
        }
        c.queryItems = query + [.init(name: "from", value: "widget")]
        return c.url!
    }

    init?(url: URL) {
        guard url.scheme == "zentask", let c = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return nil }
        let id = c.path.split(separator: "/").first.map(String.init)
        func number(_ name: String) -> Int? { c.queryItems?.first { $0.name == name }?.value.flatMap(Int.init) }
        switch (c.host, id) {
        case ("task", let id?): self = .task(id)
        case ("area", let name?): self = .area(name)
        case ("today", _): self = .area("today")
        case ("week", _): self = .week
        case ("habit", let id?): self = .habit(id)
        case ("habit", nil): self = .newHabit
        case ("wait", let id?): self = .wait(id)
        case ("subscription", let id?): self = .subscription(id, cancel: number("cancel") == 1)
        case ("add", _):
            let day = number("day").flatMap { DayStamp.of(DayStamp.date($0)) == $0 ? $0 : nil }
            self = .add(day: day, minute: number("at").flatMap { (0..<24 * 60).contains($0) ? $0 : nil })
        default: return nil
        }
    }

    static func isFromWidget(_ url: URL) -> Bool {
        URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.contains { $0.name == "from" && $0.value == "widget" } ?? false
    }
}
