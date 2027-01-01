import Foundation

/// A made-up day, for the widget gallery, the design check and the tests: 10:20 on [stamp].
struct WidgetSample {
    let stamp: Int
    var calendar = Calendar.current

    init(stamp: Int = DayStamp.of(.now), calendar: Calendar = .current) {
        self.stamp = stamp
        self.calendar = calendar
    }

    func day(_ offset: Int) -> Date { calendar.date(byAdding: .day, value: offset, to: DayStamp.date(stamp, calendar)) ?? .distantPast }
    func stamp(_ offset: Int) -> Int { DayStamp.of(day(offset), calendar) }
    func at(_ offset: Int, _ hour: Int, _ minute: Int = 0) -> Date { calendar.date(bySettingHour: hour, minute: minute, second: 0, of: day(offset)) ?? day(offset) }
    func ms(_ offset: Int, _ hour: Int, _ minute: Int = 0) -> Int64 { Int64(at(offset, hour, minute).timeIntervalSince1970 * 1000) }

    var date: Date { at(0, 10, 20) }

    static let violet = "#9479E0", amber = "#E39A52", pink = "#DD78A8", green = "#6CBF7A", blue = "#5F8FE0"

    func task(_ title: String, _ priority: Int = 0, day offset: Int = 0, at hour: Int? = nil, _ minute: Int = 0, until end: Int? = nil, color: String? = nil) -> WidgetSnapshot.Line {
        let start = hour.map { ms(offset, $0, minute) }
        return .init(id: title, title: title, priority: priority, color: color, start: start, end: end.map { ms(offset, $0) }, was: start ?? ms(offset, 0))
    }

    func event(_ title: String, _ color: String, day offset: Int = 0, _ hour: Int, until end: Int, _ minute: Int = 0) -> WidgetSnapshot.Line {
        .init(id: title, title: title, isTask: false, color: color, start: ms(offset, hour), end: ms(offset, end, minute))
    }

    func late(_ title: String, _ priority: Int, days ago: Int) -> WidgetSnapshot.Line {
        var l = task(title, priority, day: -ago)
        l.day = stamp(-ago)
        return l
    }

    func habit(_ id: String, _ name: String, _ icon: String, _ tone: String, _ line: String, share: Double? = nil, done: Bool = false) -> WidgetSnapshot.Habit {
        .init(id: id, name: name, icon: icon, tone: tone, line: line, share: share, days: (0...7).map(stamp), done: done)
    }

    /// [away] days from today; less than 0 = late.
    func sub(_ name: String, _ icon: String?, _ tone: String, away: Int, byHand: Bool = false, seen offset: Int = 0) -> WidgetSnapshot.Sub {
        let due = stamp(away), words = WidgetWords(calendar: calendar, locale: Locale(identifier: "en_GB")), left = away - offset
        return .init(id: name, name: name, icon: icon, letter: String(name.prefix(1)), tone: tone, due: due, byHand: byHand, late: left < 0,
                     line: left == -1 ? "1 day late" : left < 0 ? "\(-left) days late" : left == 0 ? "Today" : left < 7 ? String(words.long(due).prefix(3)) : words.short(due),
                     day: words.long(due), away: left == 0 ? "today" : left == 1 ? "tomorrow" : "in \(left) days")
    }

    /// What stands there on the day `offset` days from now.
    private func subs(_ offset: Int) -> WidgetSnapshot.Subs {
        let rows = [sub("Internet", "house", "blue", away: -2, byHand: true, seen: offset), sub("iCloud+ 2 TB", "drive", "teal", away: 4, seen: offset),
                    sub("Mobile plan", "phone", "blue", away: 5, byHand: true, seen: offset), sub("Notion", nil, "amber", away: 7, seen: offset), sub("Gym", "dumbbell", "pink", away: 9, byHand: true, seen: offset)]
        let shown = rows.filter { $0.byHand || !$0.late }
        return .init(stamp: stamp(offset), needs: 4 + shown.filter(\.late).count, next: shown.first { !$0.late }, rows: shown)
    }

    var snapshot: WidgetSnapshot {
        var s = WidgetSnapshot(day: stamp)
        s.overdue = [late("Book the train to Đà Lạt", 5, days: 2)]
        s.days = (0...7).map { WidgetSnapshot.Day(stamp: stamp($0)) }
        s.days[0].anyTime = [task("Fix the bike light", 3), task("Order film for the camera", 1), task("Renew the passport photos")]
        s.days[0].timed = [
            event("Guitar lesson", Self.violet, 10, until: 11),
            task("Pick up the framed photos", 3, at: 11, 30, color: Self.amber),
            event("Lunch with Grandma", Self.pink, 13, until: 14, 30),
            task("Repot the monstera", at: 15, until: 16, color: Self.green),
            task("Return the library books", 1, at: 17, color: Self.blue),
            event("Film night", Self.violet, 19, until: 21),
        ]
        s.days[1].timed = [task("Buy flowers for the table", day: 1, at: 9), event("New Year's Eve dinner", Self.pink, day: 1, 19, until: 22)]
        s.days[1].anyTime = [task("Wrap the gifts", 3, day: 1)]
        s.days[2].timed = [task("Call Grandpa", day: 2, at: 10)]
        s.days[3].timed = [task("Bake banana bread", day: 3, at: 16)]
        s.days[3].anyTime = [task("Wash the bike", 1, day: 3)]
        s.days[5].timed = [task("Collect the winter coat", 3, day: 5, at: 17, 30)]
        s.habits = [
            habit("water", "Drink water", "glass", "blue", "5 of 8 glasses", share: 0.625),
            habit("stretch", "Stretch", "stretch", "green", "12 days in a row", done: true),
            habit("walk", "Walk after lunch", "shoe", "teal", "4 days in a row"),
            habit("read", "Read 20 pages", "book", "violet", "34 days in a row"),
            habit("plants", "Water plants", "plant", "green", "3 weeks in a row", done: true),
            habit("bed", "In bed by 23:00", "moon", "violet", "6 days in a row"),
        ]
        s.quits = [.init(id: "drinks", name: "No sugary drinks", icon: "can", tone: "amber", count: 18, wait: 5)]
        s.countdowns = [
            .init(id: "trip", name: "Trip to Đà Lạt", stamp: stamp(12)),
            .init(id: "birthday", name: "Mum's birthday", stamp: stamp(24)),
            .init(id: "passport", name: "Passport expires", stamp: stamp(51)),
        ]
        s.subs = (0...7).map(subs)
        s.lists = [.init(id: "home", name: "Home", lines: s.overdue + s.days[0].anyTime + s.days[1].anyTime)]
        return s
    }
}
