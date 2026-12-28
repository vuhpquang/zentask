import Foundation
@preconcurrency import ZenTaskShared

/// The editable fields of a habit, with the repeat rule in TickTick's format.
struct HabitDraft: Equatable {
    enum Frequency: Equatable {
        case daily
        /// Calendar weekdays (1 = Sunday … 7 = Saturday).
        case weekdays(Set<Int>)
        case timesAWeek(Int)
        case timesAMonth(Int)
        case everyDays(Int)
    }

    var kind: HabitKind = .build
    var name = ""
    var iconId = "book"
    var tone = "amber"
    var isNumber = false
    var goal: Double = 1
    var step: Double = 1
    var unit = ""
    /// Limit: the amount is for a week.
    var weekly = false
    /// Goal: reach it by this day (yyyyMMdd).
    var endDate: Int32?
    var frequency: Frequency = .daily
    /// Chores: count the days from the last time it was done.
    var fromLast = false
    /// A habit id or "moment:<id>".
    var after: String?
    var dayPart: String?
    var treat = false
    var tiny = ""
    var insteadId: String?
    var waitMinutes: Int32 = HabitKinds.shared.DEFAULT_WAIT
    /// Quit and limit habits keep their "Ask me at" time here too.
    var rule = ReminderRule(cards: [], then: ReminderRule.companion.ONCE) { didSet { ruleChanged = true } }
    private(set) var ruleChanged = false
    var script: HabitScript?

    /// What the habit had when the editor opened: kept unless the user changes that part (icon names and rules the
    /// editor can't show survive a rename).
    private var original: Habit?
    private var originalFrequency: Frequency?
    private var originalIcon: String?
    private var originalTone: String?

    private static let codes = [1: "SU", 2: "MO", 3: "TU", 4: "WE", 5: "TH", 6: "FR", 7: "SA"]

    /// UserDefaults: the reminder a new habit starts with ("HH:mm"; empty = none). Settings → Habits.
    static let defaultReminderKey = "habits.defaultReminder"

    init() {}

    /// A new habit with the default reminder time, if one is set.
    static func fresh(part: String? = nil) -> HabitDraft {
        var d = HabitDraft()
        d.dayPart = part
        if let time = UserDefaults.standard.string(forKey: defaultReminderKey), !time.isEmpty { d.rule = .at(time) }
        return d
    }

    init(habit: Habit) {
        original = habit
        kind = HabitKind(rawValue: habit.kind) ?? .build
        name = habit.name
        iconId = HabitIcons.shared.idFor(h: habit) ?? ""
        originalIcon = iconId
        tone = HabitIcons.shared.toneFor(h: habit)
        originalTone = tone
        isNumber = habit.type == Habit.companion.TYPE_REAL
        goal = habit.goal
        step = habit.step
        unit = habit.unit
        weekly = habit.limitPeriod == HabitKinds.shared.WEEK
        endDate = habit.endDate?.int32Value
        fromLast = habit.repeatFrom == Self.last
        after = habit.after
        dayPart = habit.dayPart
        treat = habit.treat
        tiny = habit.tiny
        insteadId = habit.insteadId
        waitMinutes = habit.waitMinutes?.int32Value ?? HabitKinds.shared.DEFAULT_WAIT
        rule = ReminderRule.editable(habit)
        ruleChanged = false
        script = HabitScript.companion.parse(json: habit.script)
        frequency = Self.frequency(habit.repeatRule)
        originalFrequency = frequency
    }

    static let last = "last"

    static func frequency(_ rule: String?) -> Frequency {
        let parts = Dictionary((rule ?? "").replacingOccurrences(of: "RRULE:", with: "").split(separator: ";").compactMap { p -> (String, String)? in
            let kv = p.split(separator: "=", maxSplits: 1)
            return kv.count == 2 ? (kv[0].uppercased(), String(kv[1])) : nil
        }, uniquingKeysWith: { a, _ in a })
        if let n = parts["TT_TIMES"].flatMap(Int.init), n > 0 { return parts["FREQ"] == "MONTHLY" ? .timesAMonth(n) : .timesAWeek(n) }
        if parts["FREQ"] == "WEEKLY", let days = parts["BYDAY"] {
            let set = Set(days.split(separator: ",").compactMap { code in codes.first { $0.value == code.uppercased() }?.key })
            return set.isEmpty || set.count == 7 ? .daily : .weekdays(set)
        }
        let interval = parts["INTERVAL"].flatMap(Int.init) ?? 1
        return interval > 1 ? .everyDays(interval) : .daily
    }

    var type: String { isNumber ? Habit.companion.TYPE_REAL : Habit.companion.TYPE_BOOLEAN }

    var repeatRule: String {
        if let original, frequency == originalFrequency, let rule = original.repeatRule { return rule }
        return switch frequency {
        case .daily: "RRULE:FREQ=DAILY;INTERVAL=1"
        case .weekdays(let set): "RRULE:FREQ=WEEKLY;BYDAY=" + Self.mondayFirst.filter(set.contains).compactMap { Self.codes[$0] }.joined(separator: ",")
        case .timesAWeek(let n): "RRULE:FREQ=WEEKLY;TT_TIMES=\(n)"
        case .timesAMonth(let n): "RRULE:FREQ=MONTHLY;TT_TIMES=\(n)"
        case .everyDays(let n): "RRULE:FREQ=DAILY;INTERVAL=\(n)"
        }
    }

    /// Calendar weekdays, Monday first.
    static let mondayFirst = [2, 3, 4, 5, 6, 7, 1]

    var isValid: Bool {
        guard !name.trimmingCharacters(in: .whitespaces).isEmpty else { return false }
        if case .weekdays(let set) = frequency, set.isEmpty, kind != .quit, kind != .limit, kind != .goal { return false }
        return !isNumber || kind == .track || (goal > 0 && step > 0)
    }

    /// [habit] with this draft's values. Reminders and the stack go through their own actions.
    func apply(to habit: Habit) -> Habit {
        let newIcon = iconId != originalIcon && !iconId.isEmpty
        let newTone = tone != originalTone
        let avoid = kind.isAvoid
        return habit.with(
            name: name.trimmingCharacters(in: .whitespaces),
            // Older clients draw the emoji and the hex.
            icon: newIcon ? HabitIcons.shared.emojiFor(iconId: iconId) : habit.icon,
            color: newTone ? HabitIcons.shared.TONE_HEX[tone] : habit.color,
            type: type, goal: goal, step: step, unit: unit.trimmingCharacters(in: .whitespaces), repeatRule: repeatRule,
            kind: kind.rawValue, iconId: newIcon ? iconId : habit.iconId, tone: newTone ? tone : habit.tone,
            limitPeriod: kind == .limit && weekly ? HabitKinds.shared.WEEK : nil,
            repeatFrom: kind == .chore && fromLast ? Self.last : nil,
            endDate: kind == .goal ? endDate.map { KotlinInt(value: $0) } : nil,
            dayPart: dayPart, tiny: kind == .build ? tiny.trimmingCharacters(in: .whitespaces) : "",
            insteadId: avoid ? insteadId : nil,
            waitMinutes: avoid ? (waitMinutes == HabitKinds.shared.DEFAULT_WAIT ? nil : KotlinInt(value: waitMinutes)) : nil,
            treat: treat, script: script?.cmd.isEmpty == false ? script?.encode() : nil)
    }

    /// Another kind picked by hand: keeps the name and icon, and makes the rest fit the new kind.
    mutating func change(to new: HabitKind) {
        kind = new
        switch new {
        case .limit, .goal, .track: isNumber = true
        case .quit, .chore: isNumber = false
        case .build: break
        }
        // A quit or limit habit is asked about once, in the evening; the others are reminded.
        if new.isAvoid, askAt == nil || rule.cards.count != 1 || rule.cards[0].count != 1 { askAt = "22:00" }
        if new.isAvoid { after = nil; treat = false }
    }

    // MARK: In words

    /// "Every day", "Mon, Wed, Fri", "3 times a week", "Every 2 weeks".
    var frequencyText: String {
        switch frequency {
        case .daily: return "Every day"
        case .weekdays(let set): return Self.mondayFirst.filter(set.contains).map { Self.shortDays[$0 - 1] }.joined(separator: ", ")
        case .timesAWeek(let n): return n == 1 ? "Once a week" : "\(n) times a week"
        case .timesAMonth(let n): return n == 1 ? "Once a month" : "\(n) times a month"
        case .everyDays(let n): return n == 7 ? "Every week" : n % 7 == 0 ? "Every \(n / 7) weeks" : "Every \(n) days"
        }
    }

    /// Sunday first, as calendar weekdays count.
    static let shortDays = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"]

    var goalText: String {
        guard isNumber else { return "Done or not" }
        return "\(HabitLook.amount(goal)) \(unit)".trimmingCharacters(in: .whitespaces)
    }

    var limitText: String { goalText + (weekly ? " a week" : " a day") }

    /// "Ask me at": the time of the first card, nil = don't ask.
    var askAt: String? {
        get { rule.cards.first?.first { $0.k == RuleKind.shared.TIME }?.v.first }
        set { rule = newValue.map(ReminderRule.asking) ?? ReminderRule(cards: [], then: ReminderRule.companion.ONCE) }
    }
}

extension ReminderRule {
    /// A habit's rule as the editor shows it: the older "remind from Thursday on" of a weekly habit becomes days of the week.
    static func editable(_ habit: Habit) -> ReminderRule {
        let rule = companion.of(h: habit)
        guard let from = habit.remindFrom?.int32Value, (1...7).contains(from), HabitSchedule.shared.weekTarget(h: habit) != nil, rule.weekdays().isEmpty else { return rule }
        let days = RuleLine(k: RuleKind.shared.DAYS, v: (from...7).map(String.init))
        return ReminderRule(cards: rule.cards.map { [days] + $0 }, then: rule.then)
    }

    /// At a time of day, while it isn't done.
    static func at(_ time: String, days: [Int] = []) -> ReminderRule {
        var card: [RuleLine] = []
        if !days.isEmpty { card.append(RuleLine(k: RuleKind.shared.DAYS, v: days.map(String.init))) }
        card.append(RuleLine(k: RuleKind.shared.TIME, v: [time]))
        card.append(RuleLine(k: RuleKind.shared.UNDONE, v: []))
        return ReminderRule(cards: [card], then: companion.ONCE)
    }

    /// The evening question of a quit or limit habit.
    static func asking(_ time: String) -> ReminderRule {
        ReminderRule(cards: [[RuleLine(k: RuleKind.shared.TIME, v: [time])]], then: companion.ONCE)
    }

    static func every(_ hours: Int, from: String, to: String) -> ReminderRule {
        ReminderRule(cards: [[RuleLine(k: RuleKind.shared.EVERY, v: ["\(hours)"]), RuleLine(k: RuleKind.shared.SPAN, v: [from, to])]], then: companion.ONCE)
    }

    static func openMac() -> ReminderRule {
        ReminderRule(cards: [[RuleLine(k: RuleKind.shared.MAC, v: [RuleKind.shared.MAC_FIRST]), RuleLine(k: RuleKind.shared.UNDONE, v: [])]], then: companion.ONCE)
    }

    /// One more way to be reminded.
    func or(_ other: ReminderRule) -> ReminderRule { ReminderRule(cards: cards + other.cards, then: then) }

    var isEmpty: Bool { cards.isEmpty }
}

extension Habit {
    /// A copy with the editor's fields (Kotlin's `copy` needs every one of them from Swift).
    func with(name: String, icon: String?, color: String?, type: String, goal: Double, step: Double, unit: String, repeatRule: String?, kind: String,
              iconId: String?, tone: String?, limitPeriod: String?, repeatFrom: String?, endDate: KotlinInt?, dayPart: String?, tiny: String,
              insteadId: String?, waitMinutes: KotlinInt?, treat: Bool, script: String?) -> Habit {
        doCopy(id: id, createdAt: createdAt, updatedAt: updatedAt, deleted: deleted, ticktickId: ticktickId, name: name, icon: icon, color: color, type: type,
               goal: goal, step: step, unit: unit, repeatRule: repeatRule, reminders: reminders, sectionId: sectionId, sortOrder: sortOrder,
               archivedAt: archivedAt, targetDays: targetDays, targetStartDate: targetStartDate, encouragement: encouragement, remindFrom: remindFrom,
               placeId: placeId, placeTrigger: placeTrigger, placeMode: placeMode, placeFrom: placeFrom, placeTo: placeTo, placeRemindedOn: placeRemindedOn,
               kind: kind, iconId: iconId, tone: tone, limitPeriod: limitPeriod, repeatFrom: repeatFrom, endDate: endDate, after: after, linkedOn: linkedOn,
               dayPart: dayPart, tiny: tiny, insteadId: insteadId, waitMinutes: waitMinutes, treat: treat, remindWhen: remindWhen, script: script)
    }
}
