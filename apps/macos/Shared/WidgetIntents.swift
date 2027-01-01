import AppIntents
import Foundation

/// A circle pressed on a widget: this task, habit or payment becomes done, or open again. The system fills in `value` with the state
/// the person asked for.
struct WidgetTickIntent: SetValueIntent {
    static let title: LocalizedStringResource = "Tick on a ZenTask widget"
    static let isDiscoverable = false

    @Parameter(title: "Kind") var kind: String
    @Parameter(title: "Item") var item: String
    /// The date the task was shown with, epoch milliseconds; empty = none.
    @Parameter(title: "Date") var was: String
    /// The day a habit is checked in for, or a subscription was due (yyyyMMdd).
    @Parameter(title: "Day") var day: Int
    @Parameter(title: "Done") var value: Bool

    init() {}

    init(task line: WidgetSnapshot.Line) {
        kind = WidgetPress.Kind.task.rawValue
        item = line.id
        was = line.was.map(String.init) ?? ""
        day = 0
        value = !line.ticked
    }

    init(habit cell: WidgetHabitCell, day: Int) {
        kind = WidgetPress.Kind.habit.rawValue
        item = cell.id
        was = ""
        self.day = day
        value = !cell.done
    }

    init(sub: WidgetSnapshot.Sub) {
        kind = WidgetPress.Kind.subscription.rawValue
        item = sub.id
        was = ""
        day = sub.due
        value = !sub.paid
    }

    func perform() async throws -> some IntentResult {
        guard let kind = WidgetPress.Kind(rawValue: kind) else { return .result() }
        try WidgetInbox.live.write(WidgetPress(kind: kind, items: [.init(id: item, was: Int64(was))], done: value, day: day,
                                               at: Int64(Date.now.timeIntervalSince1970 * 1000)))
        return .result()
    }
}

/// "Move all to today", for the overdue tasks the widget knew.
struct WidgetMoveIntent: AppIntent {
    static let title: LocalizedStringResource = "Move overdue tasks to today"
    static let isDiscoverable = false

    /// "id" or "id@date" each.
    @Parameter(title: "Tasks") var items: [String]
    @Parameter(title: "Day") var day: Int

    init() {}

    init(_ lines: [WidgetSnapshot.Line], day: Int) {
        items = lines.map { l in l.was.map { "\(l.id)@\($0)" } ?? l.id }
        self.day = day
    }

    func perform() async throws -> some IntentResult {
        let parsed = items.map { text -> WidgetPress.Item in
            guard let at = text.lastIndex(of: "@"), let was = Int64(text[text.index(after: at)...]) else { return .init(id: text) }
            return .init(id: String(text[..<at]), was: was)
        }
        guard !parsed.isEmpty else { return .result() }
        try WidgetInbox.live.write(WidgetPress(kind: .today, items: parsed, day: day, at: Int64(Date.now.timeIntervalSince1970 * 1000)))
        return .result()
    }
}
