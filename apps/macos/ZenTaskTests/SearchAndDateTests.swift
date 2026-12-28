import AppKit
import SwiftUI
@testable import ZenTask
import XCTest
@preconcurrency import ZenTaskShared

/// Real (off-screen) windows: what the search list shows follows the typing, and a menu's date editor opens at the click.
@MainActor
final class SearchAndDateTests: XCTestCase {
    private func spin(_ seconds: Double = 0.15) { RunLoop.current.run(until: Date().addingTimeInterval(seconds)) }

    private func window(_ view: some View, _ size: CGSize) -> NSWindow {
        let window = NSWindow(contentRect: CGRect(origin: CGPoint(x: -5000, y: -5000), size: size), styleMask: [.titled], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.contentView = NSHostingView(rootView: view)
        window.orderBack(nil)
        return window
    }

    /// The pixels below the search field (its caret blinks), after typing [parts] one by one.
    private func results(typing parts: [String], _ tasks: TasksModel) throws -> Data {
        let w = window(SearchOverlay(open: { _, _ in }, openArea: { _ in }, close: {}).environment(tasks), CGSize(width: 600, height: 500))
        defer { w.close() }
        spin()
        let content = try XCTUnwrap(w.contentView)
        let input = try XCTUnwrap(field(in: content))
        w.makeFirstResponder(input)
        let editor = try XCTUnwrap(input.currentEditor() as? NSTextView)
        for part in parts { editor.insertText(part, replacementRange: editor.selectedRange()); spin() }
        XCTAssertEqual(input.stringValue, parts.joined())
        let line = input.convert(input.bounds, to: content)
        var list = content.bounds
        if content.isFlipped { list.origin.y = line.maxY + 20; list.size.height -= list.origin.y } else { list.size.height = line.minY - 20 }
        let rep = try XCTUnwrap(content.bitmapImageRepForCachingDisplay(in: list))
        content.cacheDisplay(in: list, to: rep)
        return try XCTUnwrap(rep.tiffRepresentation)
    }

    private func field(in view: NSView) -> NSTextField? {
        if let f = view as? NSTextField, f.isEditable { return f }
        return view.subviews.lazy.compactMap { self.field(in: $0) }.first
    }

    func testRowsFollowTheTyping() async throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        _ = core.listActions.createList(name: "Routine", color: nil, groupId: nil)
        _ = core.actions.create(title: "Cài đặt Inkstead", filter: nil, projectId: nil, priority: nil, tags: [], due: nil, allDay: true)
        let tasks = TasksModel(core: core)
        await tasks.reload()
        // "in" also finds the list Routine: its row must not stay once the words rule it out.
        let typed = try results(typing: ["i", "n", "k", "s"], tasks)
        XCTAssertEqual(typed, try results(typing: ["inks"], tasks))
        XCTAssertNotEqual(typed, try results(typing: ["in"], tasks))
    }

    func testDateEditorOpensAtTheClick() async throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        _ = core.actions.create(title: "Book the dentist", filter: nil, projectId: nil, priority: nil, tags: [], due: nil, allDay: true)
        let tasks = TasksModel(core: core)
        await tasks.reload()
        let task = try XCTUnwrap(tasks.index?.allTasks.first)
        let w = window(Color.clear, CGSize(width: 900, height: 800))
        w.setFrameOrigin(NSPoint(x: 200, y: 100))
        defer { w.close() }
        spin()
        DateMenuPopover.show(task, tasks, in: w, at: NSPoint(x: 300, y: 600))
        spin(0.5)
        let popover = try XCTUnwrap(DateMenuPopover.popover)
        XCTAssertTrue(popover.isShown)
        let frame = try XCTUnwrap(popover.contentViewController?.view.window?.frame)
        let click = w.convertPoint(toScreen: NSPoint(x: 300, y: 600))
        XCTAssertEqual(frame.midX, click.x, accuracy: 4)
        // It opens on the side of the click with more room, so which side depends on the screen's height.
        let visible = try XCTUnwrap((w.screen ?? NSScreen.main)?.visibleFrame)
        let downward = click.y - visible.minY >= visible.maxY - click.y
        XCTAssertEqual(downward ? frame.maxY : frame.minY, click.y, accuracy: 24)
        XCTAssertTrue(visible.contains(frame), "\(frame) runs off \(visible)")
        XCTAssertNil(tasks.selection)
        popover.close()
    }
}
