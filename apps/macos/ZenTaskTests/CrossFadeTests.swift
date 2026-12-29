import AppKit
import SwiftUI
@testable import ZenTask
import XCTest
@preconcurrency import ZenTaskShared

/// Content swapped in place really fades (`.animation(_:value:)` on the container silently didn't in most places), and sheets
/// that open by themselves don't keep the app from quitting. Real views in an off-screen window.
@MainActor
final class CrossFadeTests: XCTestCase {
    @Observable @MainActor final class Shown {
        var id = "a"
        var text = "one"
    }

    /// Inside a split view's column, where only `CrossFade` works.
    private struct Column: View {
        @Environment(Shown.self) private var shown
        let drawn: (String) -> Void

        var body: some View {
            NavigationSplitView { Text("Sidebar") } detail: {
                CrossFade(shown.text, id: shown.id) { text in
                    let _ = drawn(text)
                    Text(text).frame(width: 200, height: 200)
                }
            }
        }
    }

    private func open(_ view: some View) -> (NSWindow, NSHostingView<AnyView>) {
        let window = NSWindow(contentRect: CGRect(x: -5000, y: -5000, width: 700, height: 400), styleMask: [.titled], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        let host = NSHostingView(rootView: AnyView(view))
        host.wantsLayer = true
        window.contentView = host
        window.orderBack(nil)
        return (window, host)
    }

    private func isFading(_ layer: CALayer) -> Bool {
        let opacity = layer.presentation()?.opacity ?? layer.opacity
        return (opacity > 0.02 && opacity < 0.98) || (layer.sublayers ?? []).contains(where: isFading)
    }

    /// Whether anything is half transparent within a second.
    private func fades(_ host: NSView) async throws -> Bool {
        for _ in 0..<100 {
            try await _Concurrency.Task.sleep(for: .milliseconds(10))
            if let layer = host.layer, isFading(layer) { return true }
        }
        return false
    }

    func testAnotherIdFadesAndTheSameIdOnlyUpdates() async throws {
        try XCTSkipIf(Motion.reduced, "Reduce Motion is on: nothing fades")
        let shown = Shown()
        var drawn: [String] = []
        let (window, host) = open(Column { drawn.append($0) }.environment(shown))
        defer { window.close() }
        try await _Concurrency.Task.sleep(for: .milliseconds(500))
        XCTAssertEqual(drawn.last, "one")

        shown.text = "one, edited"
        let updated = try await fades(host)
        XCTAssertFalse(updated)
        XCTAssertEqual(drawn.last, "one, edited")

        drawn = []
        shown.id = "b"
        shown.text = "two"
        let swapped = try await fades(host)
        XCTAssertTrue(swapped)
        XCTAssertEqual(drawn.last, "two")
        XCTAssertFalse(drawn.contains("one"), "the content that leaves keeps its latest data")
    }

    func testPlanMyDayLetsTheAppQuit() async throws {
        let tasks = TasksModel(core: ZenTaskCore.companion.open(dbPath: nil))
        let (window, _) = open(Color.clear.sheet(isPresented: .constant(true)) { PlanDayView().environment(tasks) })
        defer { window.attachedSheet.map(window.endSheet); window.close() }
        for _ in 0..<100 where window.attachedSheet == nil { try await _Concurrency.Task.sleep(for: .milliseconds(10)) }
        let sheet = try XCTUnwrap(window.attachedSheet)
        XCTAssertFalse(sheet.preventsApplicationTerminationWhenModal)
    }
}
