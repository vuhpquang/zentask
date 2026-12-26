import AppKit
import SwiftUI
@preconcurrency import ZenTaskShared

/// Right-click → "Pick a date…": the date editor opens where the click was, in whatever area the task is shown,
/// without selecting the task or opening its detail.
@MainActor
enum DateMenuPopover {
    private static var monitor: Any?
    /// The last right-click (or ⌃-click): the menu it opened belongs to this spot.
    private static var click: (window: NSWindow, point: NSPoint)?
    private(set) static var popover: NSPopover?

    static func start() {
        guard monitor == nil else { return }
        monitor = NSEvent.addLocalMonitorForEvents(matching: [.rightMouseDown, .leftMouseDown]) { event in
            if event.type == .rightMouseDown || event.modifierFlags.contains(.control), let window = event.window {
                click = (window, event.locationInWindow)
            }
            return event
        }
    }

    static func show(_ task: ZTask, _ tasks: TasksModel) {
        // Next turn of the run loop: the menu is still closing, and a transient popover would close with it.
        _Concurrency.Task { @MainActor in
            if let click, click.window.isVisible {
                show(task, tasks, in: click.window, at: click.point)
            } else if let window = NSApp.keyWindow ?? NSApp.mainWindow {
                show(task, tasks, in: window, at: window.mouseLocationOutsideOfEventStream)
            }
        }
    }

    static func show(_ task: ZTask, _ tasks: TasksModel, in window: NSWindow, at point: NSPoint) {
        guard let view = window.contentView else { return }
        popover?.close()
        let next = NSPopover()
        next.behavior = .transient
        next.animates = !Motion.reduced
        let editor = DueEditor(task: task, close: { [weak next] in next?.close() }).environment(tasks).modifier(Themed(fills: false))
        next.contentViewController = NSHostingController(rootView: editor)
        popover = next
        let spot = view.convert(point, from: nil)
        next.show(relativeTo: NSRect(x: spot.x, y: spot.y, width: 1, height: 1), of: view, preferredEdge: view.isFlipped ? .maxY : .minY)
    }
}
