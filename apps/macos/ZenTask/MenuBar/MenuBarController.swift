import AppKit
import SwiftUI

/// The menu bar item: an `NSStatusItem` whose popover shows `MenuBarPanel`. AppKit instead of a `MenuBarExtra`
/// scene because that scene keeps the XCTest runner from connecting to the test host. Follows the
/// Settings → General switches (UserDefaults `menubar.*`).
@MainActor
final class MenuBarController: NSObject, NSPopoverDelegate {
    static let shared = MenuBarController()

    private var item: NSStatusItem?
    private let popover = NSPopover()
    private let clock = MenuBarClock()
    private var tasks: TasksModel?
    private var habits: HabitsModel?
    private var observer: NSObjectProtocol?
    /// What the item shows now, so a change of any other setting doesn't redraw it.
    private var shown: (icon: MenuBarIcon, count: Int)?

    func start(tasks: TasksModel, habits: HabitsModel) {
        guard self.tasks == nil else { return }
        // Load the data at launch even with no window open: the menu bar and the desktop widgets show it.
        tasks.start()
        var (tasks, habits) = (tasks, habits)
        #if DEBUG
        if Self.debugOpen == "sample" { (tasks, habits) = Snapshots.menuBarDay() }
        #endif
        self.tasks = tasks
        self.habits = habits
        popover.behavior = .transient
        popover.delegate = self
        // The panel stands on its own below the bar, without an arrow. Not public API, so only where it exists.
        if popover.responds(to: Selector(("setShouldHideAnchor:"))) { popover.setValue(true, forKey: "shouldHideAnchor") }
        let host = NSHostingController(rootView: MenuBarPanel().environment(tasks).environment(habits).environment(clock).modifier(Themed()))
        host.sizingOptions = .preferredContentSize // as high as what is in it
        popover.contentViewController = host
        update()
        watch()
        observer = NotificationCenter.default.addObserver(forName: UserDefaults.didChangeNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { MenuBarController.shared.update() }
        }
        #if DEBUG
        if Self.debugOpen != nil { DispatchQueue.main.asyncAfter(deadline: .now() + 3) { MenuBarController.shared.open() } }
        #endif
    }

    #if DEBUG
    /// `ZENTASK_OPEN_MENUBAR=1` opens the panel by itself, to look at the real one without a click; `=sample` with a made-up day in it.
    private static let debugOpen = ProcessInfo.processInfo.environment["ZENTASK_OPEN_MENUBAR"]
    #endif

    func close() { popover.performClose(nil) }

    private var wanted: Bool { UserDefaults.standard.object(forKey: Theme.MenuBar.showKey) as? Bool ?? true }
    private var wantsCount: Bool { UserDefaults.standard.object(forKey: Theme.MenuBar.countKey) as? Bool ?? true }

    /// Follows today's tasks for the number beside the icon.
    private func watch() {
        withObservationTracking { _ = tasks?.today } onChange: {
            DispatchQueue.main.async {
                MainActor.assumeIsolated {
                    MenuBarController.shared.watch()
                    MenuBarController.shared.update()
                }
            }
        }
    }

    private func update() {
        if wanted, item == nil {
            let item = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
            // macOS remembers an item taken away as hidden ("NSStatusItem VisibleCC Item-0" = 0), and would keep the new one hidden too.
            item.isVisible = true
            item.button?.target = self
            item.button?.action = #selector(toggle(_:))
            item.button?.imagePosition = .imageLeading
            item.button?.imageHugsTitle = true
            item.button?.font = .monospacedDigitSystemFont(ofSize: Theme.MenuBar.countFont, weight: .semibold)
            self.item = item
            shown = nil
        } else if !wanted, let item {
            close()
            NSStatusBar.system.removeStatusItem(item)
            self.item = nil
        }
        guard let button = item?.button else { return }
        let left = tasks?.today.map { MenuBarDay($0, length: 0).left } ?? 0
        let icon = MenuBarIcon.stored(), count = wantsCount ? left : 0
        button.setAccessibilityLabel(left == 0 ? "ZenTask, nothing left for today" : "ZenTask, \(Plural.count(left, "task")) left today")
        guard shown?.icon != icon || shown?.count != count else { return }
        shown = (icon, count)
        button.image = icon.image
        button.title = count > 0 ? "\(count)" : ""
    }

    @objc private func toggle(_ sender: NSStatusBarButton) {
        if popover.isShown { popover.performClose(sender) } else { open() }
    }

    private func open() {
        guard let button = item?.button, !popover.isShown else { return }
        #if DEBUG
        if Self.debugOpen != "sample" { tasks?.start() }
        #else
        tasks?.start()
        #endif
        habits?.start()
        clock.start()
        Usage.opened("menu_bar")
        popover.show(relativeTo: button.bounds, of: button, preferredEdge: .minY)
        popover.contentViewController?.view.window?.makeKey()
        // After the click has let go of the button.
        DispatchQueue.main.async { button.highlight(true) }
    }

    func popoverDidClose(_ notification: Notification) {
        clock.stop()
        item?.button?.highlight(false)
    }
}
