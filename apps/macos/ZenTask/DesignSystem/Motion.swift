import AppKit
import SwiftUI

/// The app's one animation switch (design rule): every animated change goes through here, so Reduce Motion
/// turns movement off everywhere at once.
@MainActor
enum Motion {
    static var reduced: Bool { NSWorkspace.shared.accessibilityDisplayShouldReduceMotion }

    /// Folds, panels and overlays.
    static var standard: Animation? { reduced ? nil : Theme.List.foldAnimation }

    /// Rows inserted, removed or moved.
    static var rows: Animation? { reduced ? nil : Theme.Anim.rows }

    /// Content swapped in place.
    static var fade: Animation? { reduced ? nil : Theme.Anim.fade }

    /// Checks and rings filling.
    static var pop: Animation? { reduced ? nil : Theme.Anim.pop }

    /// A panel sliding in from an edge, or just fading with Reduce Motion.
    static func slide(_ edge: Edge) -> AnyTransition {
        reduced ? .opacity : .move(edge: edge).combined(with: .opacity)
    }
}

/// `withAnimation` that respects Reduce Motion.
@MainActor
func withMotion<Result>(_ body: () throws -> Result) rethrows -> Result {
    try withAnimation(Motion.standard, body)
}

/// Content swapped in place: the new one fades in while the old one, still as it was, fades out.
///
/// `.animation(Motion.fade, value:)` on a container is not enough: nothing fades that way inside a `NavigationSplitView` column,
/// in the habit details, between the areas or the calendar's views (measured 2026-12-30). Here the swap is a change of this view's
/// own state, so its animation always runs.
/// The two lie on top of each other, so a container that stacks its content doesn't grow for the length of the fade.
struct CrossFade<Value, ID: Hashable, Content: View>: View {
    private let value: Value
    private let id: ID
    private let alignment: Alignment
    private let content: (Value) -> Content
    @State private var shown: ID
    /// What is on screen, so the old content keeps its own data while it leaves. Not observed on purpose.
    @State private var last: Last

    private final class Last {
        var value: Value
        init(_ value: Value) { self.value = value }
    }

    /// A new `id` is another content; the same `id` with a new `value` only updates the one shown.
    init(_ value: Value, id: ID, alignment: Alignment = .center, @ViewBuilder content: @escaping (Value) -> Content) {
        self.value = value
        self.id = id
        self.alignment = alignment
        self.content = content
        _shown = State(initialValue: id)
        _last = State(initialValue: Last(value))
    }

    private var current: Value {
        if id == shown { last.value = value }
        return last.value
    }

    var body: some View {
        ZStack(alignment: alignment) {
            content(current)
                .id(shown)
                .transition(.opacity)
        }
        .onChange(of: id) { _, new in withAnimation(Motion.fade) { shown = new } }
    }
}

extension CrossFade where Value == ID {
    init(_ value: Value, @ViewBuilder content: @escaping (Value) -> Content) { self.init(value, id: value, content: content) }
}

extension View {
    /// For a sheet that opens by itself and holds nothing to lose. macOS refuses to quit an app with a sheet open, so without this
    /// ⌘Q, an update or a restart of the Mac would wait for someone to close it.
    func quitsWhileOpen() -> some View { background(QuitsWhileOpen()) }
}

private struct QuitsWhileOpen: NSViewRepresentable {
    final class Probe: NSView {
        override func viewDidMoveToWindow() {
            super.viewDidMoveToWindow()
            window?.preventsApplicationTerminationWhenModal = false
        }
    }

    func makeNSView(context: Context) -> Probe { Probe() }
    func updateNSView(_ view: Probe, context: Context) {}
}

extension EnvironmentValues {
    /// The search overlay is open: single-key shortcuts (calendar D/W/M, 1–5) must not eat typing.
    @Entry var searchOpen: Bool = false
    /// Opens the search overlay (header search icons; set by the main window).
    @Entry var openSearch: () -> Void = {}
}
