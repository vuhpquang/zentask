import AppIntents
import SwiftUI
import WidgetKit

/// The desktop / Notification Center widgets. They read the snapshot the app writes (`widget.json`), draw it with the views of
/// `Shared/`, and leave what is pressed in `widget-inbox/` for the app. Kinds are stored in the owner's widgets: never rename one.
@main
struct ZenTaskWidgets: WidgetBundle {
    var body: some Widget {
        TodayWidget()
        NowWidget()
        WeekWidget()
        HabitsWidget()
        HabitRingWidget()
        QuitWidget()
        CountdownWidget()
    }
}

/// One moment of a widget; nil snapshot = ZenTask hasn't written one yet.
struct DayEntry: TimelineEntry {
    let date: Date
    let snapshot: WidgetSnapshot?
    var pending: [WidgetPress] = []
    /// What the Edit panel chose: a list, a habit or a countdown.
    var chosen: String?

    static func now(chosen: String? = nil) -> DayEntry {
        DayEntry(date: .now, snapshot: .load(dev: WidgetSnapshot.isDev), pending: WidgetInbox.live.pending(), chosen: chosen)
    }

    /// Every moment until the widget has to be asked again.
    static func timeline(hours: Bool, chosen: String? = nil) -> Timeline<DayEntry> {
        let first = now(chosen: chosen)
        guard let s = first.snapshot else { return Timeline(entries: [first], policy: .after(.now.addingTimeInterval(30 * 60))) }
        let entries = WidgetClock.entries(s, pending: first.pending, from: first.date, hours: hours)
            .map { DayEntry(date: $0, snapshot: s, pending: first.pending, chosen: chosen) }
        return Timeline(entries: entries, policy: .after(first.date.addingTimeInterval(WidgetClock.hoursAhead * 3600)))
    }

    /// The gallery and the moment before the first data.
    static var sample: DayEntry { let s = WidgetSample(); return DayEntry(date: s.date, snapshot: s.snapshot) }
}

/// Lays a widget's view over the snapshot, or says to open ZenTask.
struct DayView<Content: View>: View {
    let entry: DayEntry
    @ViewBuilder let content: (WidgetSnapshot, WidgetDay) -> Content

    var body: some View {
        let day = entry.snapshot.map { WidgetDay($0, at: entry.date, pending: entry.pending) }
        if let s = entry.snapshot, let day, day.isKnown {
            content(s.applying(entry.pending, at: entry.date), day)
        } else {
            WidgetShell(snapshot: entry.snapshot ?? WidgetSnapshot(day: 0)) { _ in WidgetOpenApp() }.widgetURL(WidgetLink.area("today").url)
        }
    }
}

struct DayProvider: TimelineProvider {
    /// It has a line or a card that moves with the clock.
    var hours = false

    func placeholder(in context: Context) -> DayEntry { .sample }
    func getSnapshot(in context: Context, completion: @escaping (DayEntry) -> Void) { completion(context.isPreview ? .sample : .now()) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<DayEntry>) -> Void) { completion(DayEntry.timeline(hours: hours)) }
}

// MARK: - Edit panel

struct ListChoice: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "List"
    static let defaultQuery = ListQuery()
    let id: String
    let name: String
    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)") }

    static let today = ListChoice(id: "today", name: "Today")
    static let week = ListChoice(id: "week", name: "Next 7 days")
}

struct ListQuery: EntityQuery {
    private var all: [ListChoice] { [.today, .week] + (WidgetSnapshot.load(dev: WidgetSnapshot.isDev)?.lists ?? []).map { ListChoice(id: $0.id, name: $0.name) } }
    func entities(for ids: [String]) async throws -> [ListChoice] { all.filter { ids.contains($0.id) } }
    func suggestedEntities() async throws -> [ListChoice] { all }
    func defaultResult() async -> ListChoice? { .today }
}

struct TodayOptions: WidgetConfigurationIntent {
    static let title: LocalizedStringResource = "Today"
    static let isDiscoverable = false
    @Parameter(title: "List") var list: ListChoice?
}

struct QuitChoice: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Habit"
    static let defaultQuery = QuitQuery()
    let id: String
    let name: String
    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)") }
}

struct QuitQuery: EntityQuery {
    private var all: [QuitChoice] { (WidgetSnapshot.load(dev: WidgetSnapshot.isDev)?.quits ?? []).map { QuitChoice(id: $0.id, name: $0.name) } }
    func entities(for ids: [String]) async throws -> [QuitChoice] { all.filter { ids.contains($0.id) } }
    func suggestedEntities() async throws -> [QuitChoice] { all }
    func defaultResult() async -> QuitChoice? { all.first }
}

struct QuitOptions: WidgetConfigurationIntent {
    static let title: LocalizedStringResource = "Clean days"
    static let isDiscoverable = false
    @Parameter(title: "Habit") var habit: QuitChoice?
}

struct CountdownChoice: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Countdown"
    static let defaultQuery = CountdownQuery()
    let id: String
    let name: String
    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)") }
    static let next = CountdownChoice(id: "", name: "Next one")
}

struct CountdownQuery: EntityQuery {
    private var all: [CountdownChoice] { [.next] + (WidgetSnapshot.load(dev: WidgetSnapshot.isDev)?.countdowns ?? []).map { CountdownChoice(id: $0.id, name: $0.name) } }
    func entities(for ids: [String]) async throws -> [CountdownChoice] { all.filter { ids.contains($0.id) } }
    func suggestedEntities() async throws -> [CountdownChoice] { all }
    func defaultResult() async -> CountdownChoice? { .next }
}

struct CountdownOptions: WidgetConfigurationIntent {
    static let title: LocalizedStringResource = "Countdown"
    static let isDiscoverable = false
    @Parameter(title: "Countdown") var countdown: CountdownChoice?
}

/// A provider for a widget with an Edit panel.
protocol ChoosingProvider: AppIntentTimelineProvider where Entry == DayEntry {
    var hours: Bool { get }
    func chosen(_ options: Intent) -> String?
}

extension ChoosingProvider {
    var hours: Bool { false }
    func placeholder(in context: Context) -> DayEntry { .sample }
    func snapshot(for options: Intent, in context: Context) async -> DayEntry { context.isPreview ? .sample : .now(chosen: chosen(options)) }
    func timeline(for options: Intent, in context: Context) async -> Timeline<DayEntry> { DayEntry.timeline(hours: hours, chosen: chosen(options)) }
}

struct TodayProvider: ChoosingProvider {
    typealias Entry = DayEntry
    typealias Intent = TodayOptions
    /// The extra large one has the hours.
    var hours: Bool { true }
    func chosen(_ options: TodayOptions) -> String? { options.list?.id }
}

struct QuitProvider: ChoosingProvider {
    typealias Entry = DayEntry
    typealias Intent = QuitOptions
    func chosen(_ options: QuitOptions) -> String? { options.habit?.id }
}

struct CountdownProvider: ChoosingProvider {
    typealias Entry = DayEntry
    typealias Intent = CountdownOptions
    func chosen(_ options: CountdownOptions) -> String? { options.countdown?.id }
}

// MARK: - Widgets

/// The widget's size, handed to a view that can also be drawn without a widget host.
private struct Sized<Content: View>: View {
    @Environment(\.widgetFamily) private var family
    @ViewBuilder let content: (WidgetFamily) -> Content
    var body: some View { content(family) }
}

struct TodayWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "zentask.today", intent: TodayOptions.self, provider: TodayProvider()) { entry in
            Sized { family in DayView(entry: entry) { TodayWidgetView(snapshot: $0, day: $1, family: family, list: WidgetList(id: entry.chosen)) } }
        }
        .configurationDisplayName("Today")
        .description("Tick off tasks; the widest size has your hours too.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .systemExtraLarge])
        .contentMarginsDisabled()
    }
}

struct NowWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "zentask.now", provider: DayProvider(hours: true)) { entry in
            Sized { family in DayView(entry: entry) { NowWidgetView(snapshot: $0, day: $1, family: family) } }
        }
        .configurationDisplayName("Now and next")
        .description("What is on, and what comes after it.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .systemExtraLarge])
        .contentMarginsDisabled()
    }
}

struct WeekWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "zentask.week", provider: DayProvider()) { entry in
            DayView(entry: entry) { TodayWidgetView(snapshot: $0, day: $1, family: .systemLarge, list: .week) }
        }
        .configurationDisplayName("Next 7 days")
        .description("The week's tasks by day.")
        .supportedFamilies([.systemLarge])
        .contentMarginsDisabled()
    }
}

struct HabitsWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "zentask.habits", provider: DayProvider()) { entry in
            Sized { family in DayView(entry: entry) { HabitsWidgetView(snapshot: $0, day: $1, family: family) } }
        }
        .configurationDisplayName("Habits")
        .description("Check in today's habits.")
        .supportedFamilies([.systemMedium, .systemLarge])
        .contentMarginsDisabled()
    }
}

struct HabitRingWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "zentask.habitring", provider: DayProvider()) { entry in
            DayView(entry: entry) { HabitRingWidgetView(snapshot: $0, day: $1) }
        }
        .configurationDisplayName("Habit progress")
        .description("How many of today's habits are done.")
        .supportedFamilies([.systemSmall])
        .contentMarginsDisabled()
    }
}

struct QuitWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "zentask.quit", intent: QuitOptions.self, provider: QuitProvider()) { entry in
            DayView(entry: entry) { QuitWidgetView(snapshot: $0, day: $1, chosen: entry.chosen) }
        }
        .configurationDisplayName("Clean days")
        .description("Days without a habit you are quitting.")
        .supportedFamilies([.systemSmall])
        .contentMarginsDisabled()
    }
}

struct CountdownWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "zentask.countdown", intent: CountdownOptions.self, provider: CountdownProvider()) { entry in
            Sized { family in DayView(entry: entry) { CountdownWidgetView(snapshot: $0, day: $1, family: family, chosen: entry.chosen) } }
        }
        .configurationDisplayName("Countdown")
        .description("Days left to your next countdowns.")
        .supportedFamilies([.systemSmall, .systemMedium])
        .contentMarginsDisabled()
    }
}
