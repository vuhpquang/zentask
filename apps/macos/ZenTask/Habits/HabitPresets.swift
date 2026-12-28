import Foundation
@preconcurrency import ZenTaskShared

/// The six examples of each kind in New habit: one click fills the whole form.
@MainActor
struct HabitPreset: Identifiable {
    let name: String
    let iconId: String
    let tone: String
    /// One data line under the name.
    let line: String
    let fill: (inout HabitDraft) -> Void

    nonisolated var id: String { name }

    /// A new habit from this preset. [home] = the place of kind home, for "when I get home".
    func draft(_ kind: HabitKind, home: String?, part: String?) -> HabitDraft {
        var d = HabitDraft()
        d.kind = kind
        d.name = name
        d.iconId = iconId
        d.tone = tone
        d.dayPart = part
        fill(&d)
        if atHome.contains(name) { d.rule = home.map(Self.whenHome) ?? .at("20:00") }
        return d
    }

    private var atHome: Set<String> { ["Recharge Watch", "Water the plants"] }

    private static func whenHome(_ place: String) -> ReminderRule {
        ReminderRule(cards: [[RuleLine(k: RuleKind.shared.PLACE, v: [Place.companion.ARRIVE, place]), RuleLine(k: RuleKind.shared.UNDONE, v: [])]], then: ReminderRule.companion.ONCE)
    }

    static func all(_ kind: HabitKind) -> [HabitPreset] {
        switch kind {
        case .build: build
        case .quit: quit
        case .limit: limit
        case .chore: chore
        case .goal: goal
        case .track: track
        }
    }

    private static func number(_ d: inout HabitDraft, _ goal: Double, _ unit: String, step: Double = 1) {
        d.isNumber = true
        d.goal = goal
        d.unit = unit
        d.step = step
    }

    private static func moment(_ id: String) -> String { HabitStacks.shared.MOMENT + id }

    private static let build: [HabitPreset] = [
        .init(name: "Read", iconId: "book", tone: "amber", line: "20 pages a day") { d in
            number(&d, 20, "pages", step: 5); d.after = moment("coffee"); d.rule = .at("08:00"); d.tiny = "1 page"
        },
        .init(name: "Run", iconId: "shoe", tone: "green", line: "30 min, 3 times a week") { d in
            number(&d, 30, "min", step: 30); d.frequency = .timesAWeek(3); d.rule = .at("17:30"); d.tiny = "Put my shoes on"
        },
        .init(name: "Drink water", iconId: "glass", tone: "blue", line: "8 cups a day") { d in
            number(&d, 8, "cups"); d.rule = .every(2, from: "08:00", to: "20:00"); d.tiny = "1 cup"
        },
        .init(name: "Meditate", iconId: "calm", tone: "violet", line: "10 min a day") { d in
            number(&d, 10, "min", step: 10); d.after = moment("coffee"); d.rule = .at("07:00"); d.tiny = "1 min"
        },
        .init(name: "English", iconId: "speak", tone: "teal", line: "15 min a day") { d in
            number(&d, 15, "min", step: 15); d.rule = .at("21:00"); d.tiny = "1 sentence"
        },
        .init(name: "Journal", iconId: "pen", tone: "pink", line: "Every evening") { d in
            d.rule = .at("22:00"); d.tiny = "1 line"
        },
    ]

    private static func quitting(_ name: String, _ icon: String, _ tone: String, _ wait: Int32, _ ask: String) -> HabitPreset {
        .init(name: name, iconId: icon, tone: tone, line: "Ask at \(ask)") { d in d.waitMinutes = wait; d.askAt = ask }
    }

    private static let quit: [HabitPreset] = [
        quitting("Doom scrolling", "phone", "pink", 5, "22:00"),
        quitting("Junk food", "fries", "amber", 10, "20:00"),
        quitting("Sugary drinks", "can", "teal", 5, "20:00"),
        quitting("Smoking", "smoke", "gold", 10, "22:00"),
        quitting("Late nights", "moon", "violet", 2, "08:00"),
        quitting("Impulse buying", "cart", "green", 15, "21:00"),
    ]

    private static func limiting(_ name: String, _ icon: String, _ tone: String, _ line: String, _ goal: Double, _ unit: String, step: Double = 1, weekly: Bool = false) -> HabitPreset {
        .init(name: name, iconId: icon, tone: tone, line: line) { d in number(&d, goal, unit, step: step); d.weekly = weekly; d.askAt = "22:00" }
    }

    private static let limit: [HabitPreset] = [
        limiting("Social media", "chat", "blue", "30 min a day", 30, "min", step: 5),
        limiting("Reading the news", "news", "amber", "2 times a day", 2, "times"),
        limiting("YouTube", "tv", "violet", "45 min a day", 45, "min", step: 15),
        limiting("Games", "game", "violet", "1 hour a day", 60, "min", step: 15),
        limiting("Coffee", "coffee", "amber", "2 cups a day", 2, "cups"),
        limiting("Beer", "beer", "gold", "2 cans a week", 2, "cans", weekly: true),
    ]

    private static let chore: [HabitPreset] = [
        .init(name: "Epic free games", iconId: "game", tone: "violet", line: "Every week, script") { d in
            d.frequency = .weekdays([5]); d.rule = .at("23:30", days: [4])
            d.script = HabitScript(cmd: "", mode: HabitScript.companion.ASK, checkIn: true, tellFail: true, stopAfter: 10)
        },
        .init(name: "Recharge Watch", iconId: "watch", tone: "teal", line: "Every day") { d in d.fromLast = true },
        .init(name: "Laundry", iconId: "washer", tone: "blue", line: "Every week") { d in d.frequency = .everyDays(7); d.fromLast = true; d.rule = .at("09:00") },
        .init(name: "Water the plants", iconId: "plant", tone: "green", line: "Every 3 days") { d in d.frequency = .everyDays(3); d.fromLast = true },
        .init(name: "Change the sheets", iconId: "bed", tone: "violet", line: "Every 2 weeks") { d in d.frequency = .everyDays(14); d.fromLast = true; d.rule = .at("10:00") },
        .init(name: "Back up the Mac", iconId: "drive", tone: "teal", line: "Every month") { d in
            d.frequency = .timesAMonth(1); d.rule = .openMac()
            d.script = HabitScript(cmd: "", mode: HabitScript.companion.AUTO, checkIn: true, tellFail: true, stopAfter: 60)
        },
    ]

    private static func reaching(_ name: String, _ icon: String, _ tone: String, _ line: String, _ goal: Double, _ unit: String, step: Double = 1, by month: Int, _ day: Int) -> HabitPreset {
        .init(name: name, iconId: icon, tone: tone, line: line) { d in
            number(&d, goal, unit, step: step); d.endDate = next(month, day); d.rule = .at("20:00", days: [7])
        }
    }

    /// The next [month]/[day] at least two months away, as yyyyMMdd.
    static func next(_ month: Int, _ day: Int, from now: Date = .now) -> Int32 {
        let cal = Calendar(identifier: .gregorian)
        let year = cal.component(.year, from: now)
        let soon = cal.date(byAdding: .month, value: 2, to: now) ?? now
        let this = cal.date(from: DateComponents(year: year, month: month, day: day)) ?? now
        return Int32((this >= soon ? year : year + 1) * 10_000 + month * 100 + day)
    }

    private static let goal: [HabitPreset] = [
        reaching("Read 12 books", "book", "amber", "12 books", 12, "books", by: 12, 31),
        reaching("Run 100 km", "shoe", "green", "100 km", 100, "km", step: 5, by: 3, 31),
        reaching("English", "speak", "teal", "50 hours", 50, "hours", by: 6, 30),
        reaching("Save 50 million", "save", "gold", "\(50_000_000.formatted()) ₫", 50_000_000, "₫", step: 1_000_000, by: 12, 31),
        reaching("Swim 20 times", "swim", "blue", "20 times", 20, "times", by: 8, 31),
        reaching("Watch 30 films", "movie", "violet", "30 films", 30, "films", by: 12, 31),
    ]

    private static func recording(_ name: String, _ icon: String, _ tone: String, _ line: String, _ unit: String, weekly: Bool = false, _ time: String) -> HabitPreset {
        .init(name: name, iconId: icon, tone: tone, line: line) { d in
            number(&d, 1, unit)
            if weekly { d.frequency = .weekdays([1]) }
            d.rule = .at(time)
        }
    }

    private static let track: [HabitPreset] = [
        recording("Weight", "scale", "blue", "kg, every week", "kg", weekly: true, "07:30"),
        recording("Mood", "smile", "gold", "1 to 5, every day", "of 5", "21:30"),
        recording("Sleep", "moon", "violet", "Hours, every day", "hours", "08:00"),
        recording("Spending", "wallet", "green", "₫, every day", "₫", "21:30"),
        recording("Steps", "shoe", "teal", "Every day", "steps", "22:00"),
        recording("Resting heart rate", "heart", "pink", "bpm, every week", "bpm", weekly: true, "07:30"),
    ]
}
