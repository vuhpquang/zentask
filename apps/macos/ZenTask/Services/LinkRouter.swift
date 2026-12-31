import AppKit
@preconcurrency import ZenTaskShared

/// `zentask://` links: "Copy link" of a task, a notification, and everything on the widgets (`WidgetLink`).
/// Read here instead of SwiftUI's `onOpenURL`, which shows the main window for any link: a new task needs only its card.
@MainActor
enum LinkRouter {
    /// Shows a link in the main window; set while there is one.
    static var show: ((WidgetLink) -> Void)?
    /// For the window that is about to open.
    private static var waiting: WidgetLink?
    private static var tasks: TasksModel?

    private final class Receiver: NSObject {
        @MainActor @objc func open(_ event: NSAppleEventDescriptor, reply: NSAppleEventDescriptor) {
            guard let text = event.paramDescriptor(forKeyword: keyDirectObject)?.stringValue, let url = URL(string: text) else { return }
            LinkRouter.open(url)
        }
    }

    private static let receiver = Receiver()

    static func start(tasks: TasksModel) {
        self.tasks = tasks
        // Before the launch is finished, so the link that launched the app arrives here too.
        NotificationCenter.default.addObserver(forName: NSApplication.willFinishLaunchingNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated {
                NSAppleEventManager.shared().setEventHandler(receiver, andSelector: #selector(Receiver.open(_:reply:)),
                                                             forEventClass: AEEventClass(kInternetEventClass), andEventID: AEEventID(kAEGetURL))
            }
        }
    }

    static func open(_ url: URL) {
        guard let link = WidgetLink(url: url) else { return }
        if WidgetLink.isFromWidget(url) { Usage.opened("widget") }
        open(link)
    }

    static func open(_ link: WidgetLink) {
        if case .add(let day, let minute) = link {
            guard let tasks else { return }
            tasks.start()
            QuickAddWindow.shared.show(tasks: tasks, start: composerStart(day: day, minute: minute))
        } else if showMainWindow() {
            show?(link)
        } else {
            waiting = link
        }
    }

    /// The main window has appeared.
    static func windowReady() {
        guard let link = waiting else { return }
        waiting = nil
        show?(link)
    }

    /// One hour from [minute] of the day; all day without one; nil = nothing filled in.
    static func composerStart(day: Int?, minute: Int?, calendar: Calendar = .current) -> ComposerStart? {
        guard day != nil || minute != nil else { return nil }
        let date = day.map { DayStamp.date($0, calendar) } ?? calendar.startOfDay(for: .now)
        guard let minute, let start = calendar.date(bySettingHour: minute / 60, minute: minute % 60, second: 0, of: date) else { return .allDay(date) }
        return .span(start, start.addingTimeInterval(3600))
    }
}
