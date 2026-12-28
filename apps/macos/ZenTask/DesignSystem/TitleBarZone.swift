import AppKit

/// Double-click on the strip along the top of the main window zooms it, as on any Mac window. The window
/// has no title bar (`.hiddenTitleBar`), and AppKit's own zoom does nothing here: SwiftUI's standard frame
/// is the window's current size, so `performZoom` changes nothing. Dragging the strip still moves the window
/// through the native title bar. The double-click follows System Settings → Desktop & Dock → "Double-click a
/// window's title bar to": zoom (the default), minimize, or nothing.
///
/// A local event monitor sees the click before any view, so it works whatever SwiftUI puts on top of the strip.
/// The traffic lights (left of `trafficLightsWidth`) keep their own clicks.
@MainActor
enum TitleBarZone {
    /// The strip's height, from the top edge of the window: the traffic lights' row.
    static let height: CGFloat = 28
    /// Traffic lights end ~70 pt in; double-clicking them must not zoom too.
    private static let trafficLightsWidth: CGFloat = 80

    private static var monitor: Any?
    /// The frame before the last zoom, so a second double-click puts the window back.
    private static var frameBeforeZoom: NSRect?

    /// Installs the monitor once, at launch.
    static func install() {
        guard monitor == nil else { return }
        monitor = NSEvent.addLocalMonitorForEvents(matching: .leftMouseDown) { event in
            let consumed: Bool = MainActor.assumeIsolated {
                guard event.clickCount == 2, let window = event.window, isMainWindow(window),
                      let top = window.contentView?.bounds.height,
                      event.locationInWindow.y >= top - height,
                      event.locationInWindow.x > trafficLightsWidth
                else { return false }
                doubleClick(window)
                return true
            }
            return consumed ? nil : event
        }
    }

    private static func isMainWindow(_ window: NSWindow) -> Bool {
        window.identifier?.rawValue.hasPrefix("main") == true && !(window is NSPanel)
    }

    private static func doubleClick(_ window: NSWindow) {
        switch UserDefaults.standard.string(forKey: "AppleActionOnDoubleClick") {
        case "Minimize": window.performMiniaturize(nil)
        case "None": break
        default: zoom(window) // "Maximize" is the system default
        }
    }

    /// Animated zooms land within a point or so of the target, so compare with a tolerance.
    private static func isSameFrame(_ a: NSRect, _ b: NSRect) -> Bool {
        abs(a.minX - b.minX) < 1 && abs(a.minY - b.minY) < 1 && abs(a.width - b.width) < 1 && abs(a.height - b.height) < 1
    }

    /// Fills the screen's visible frame; a second zoom restores the frame from before.
    private static func zoom(_ window: NSWindow) {
        guard let visible = window.screen?.visibleFrame else { return }
        if let saved = frameBeforeZoom, isSameFrame(window.frame, visible) {
            window.setFrame(saved, display: true, animate: true)
            frameBeforeZoom = nil
        } else {
            frameBeforeZoom = window.frame
            window.setFrame(visible, display: true, animate: true)
        }
    }
}
