import AppKit
import SwiftUI
@testable import ZenTask
import XCTest
@preconcurrency import ZenTaskShared

/// Drags on a real (off-screen) window: the edges of a block change its time even though its middle is draggable.
@MainActor
final class SpanEditTests: XCTestCase {
    private struct Block: View {
        let moves: Bool
        let commit: (MinuteSpan) -> Void
        @State private var span = MinuteSpan(start: 60, end: 120)

        var body: some View {
            ZStack(alignment: .topLeading) {
                Color.clear
                Button {} label: { Rectangle().fill(.blue) }
                    .buttonStyle(.plain)
                    .modifier(Drags(on: !moves))
                    .modifier(SpanEdit(span: span, hourHeight: 60, height: CGFloat(span.minutes), moves: moves, change: { span = $0 }, commit: commit))
                    .frame(width: 200, height: CGFloat(span.minutes))
                    .offset(y: CGFloat(span.start))
            }
            .frame(width: 200, height: 300)
        }
    }

    private struct Drags: ViewModifier {
        let on: Bool
        func body(content: Content) -> some View {
            if on { content.onDrag { NSItemProvider(object: "id" as NSString) } } else { content }
        }
    }

    /// Presses at [y] from the top, moves by [dy] and releases; returns the committed span.
    private func drag(moves: Bool, y: CGFloat, dy: CGFloat) -> MinuteSpan? {
        var result: MinuteSpan?
        let host = NSHostingView(rootView: Block(moves: moves) { result = $0 })
        host.frame = CGRect(x: 0, y: 0, width: 200, height: 300)
        let window = NSWindow(contentRect: CGRect(x: -5000, y: -5000, width: 200, height: 300), styleMask: [.borderless], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.contentView = host
        window.orderBack(nil)
        defer { window.close() }
        func spin() { RunLoop.current.run(until: Date().addingTimeInterval(0.03)) }
        func send(_ type: NSEvent.EventType, _ at: CGFloat) {
            guard let e = NSEvent.mouseEvent(with: type, location: CGPoint(x: 100, y: 300 - at), modifierFlags: [], timestamp: ProcessInfo.processInfo.systemUptime,
                                             windowNumber: window.windowNumber, context: nil, eventNumber: 0, clickCount: 1, pressure: 1) else { return }
            window.sendEvent(e)
            spin()
        }
        spin()
        send(.leftMouseDown, y)
        for step in 1...6 { send(.leftMouseDragged, y + dy * CGFloat(step) / 6) }
        send(.leftMouseUp, y + dy)
        spin()
        return result
    }

    func testBottomEdgeChangesTheEnd() {
        XCTAssertEqual(drag(moves: false, y: 118, dy: 31), MinuteSpan(start: 60, end: 150))
    }

    func testTopEdgeChangesTheStart() {
        XCTAssertEqual(drag(moves: false, y: 62, dy: -29), MinuteSpan(start: 30, end: 120))
    }

    func testMiddleMovesTheBlock() {
        XCTAssertEqual(drag(moves: true, y: 90, dy: 44), MinuteSpan(start: 105, end: 165))
    }
}
