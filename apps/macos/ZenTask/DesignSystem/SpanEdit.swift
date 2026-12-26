import SwiftUI
@preconcurrency import ZenTaskShared

/// Changing a block's time in place: a small pill on its top and bottom edge (shown on hover) changes the start or the
/// end, and with `moves` the middle drags the whole block. Steps, limits and the shortest length come from the shared
/// `SpanDrag`. `change` runs while dragging, `commit` once on release.
struct SpanEdit: ViewModifier {
    enum Edge { case start, end, middle }

    let span: MinuteSpan
    let hourHeight: CGFloat
    let height: CGFloat
    var enabled = true
    var moves = true
    let change: (MinuteSpan) -> Void
    let commit: (MinuteSpan) -> Void

    @State private var hover = false
    /// The span and edge when the drag began (the shown span changes while dragging).
    @State private var base: MinuteSpan?
    @State private var edge: Edge?

    func body(content: Content) -> some View {
        if enabled {
            content
                .gesture(drag(.middle), including: moves ? .all : .subviews)
                .overlay(alignment: .top) { handle(.start) }
                .overlay(alignment: .bottom) { handle(.end) }
                .overlay(alignment: edge == .end ? .bottom : .top) { label }
                .onHover { hover = $0 }
                .zIndex(edge == nil ? 0 : 1)
        } else {
            content
        }
    }

    private func handle(_ e: Edge) -> some View {
        Capsule()
            .fill(.tint)
            .overlay(Capsule().strokeBorder(Palette.card, lineWidth: Theme.SpanEdit.pillEdge))
            .frame(width: Theme.SpanEdit.pillWidth, height: Theme.SpanEdit.pillHeight)
            .opacity(hover || edge == e ? 1 : 0)
            .offset(y: (e == .start ? -1 : 1) * Theme.SpanEdit.pillHeight / 2)
            .frame(maxWidth: .infinity)
            .frame(height: min(Theme.SpanEdit.hit, height / 3), alignment: e == .start ? .top : .bottom)
            .contentShape(Rectangle())
            .highPriorityGesture(drag(e))
            .pointerStyle(.frameResize(position: e == .start ? .top : .bottom))
            .help(e == .start ? "Drag to change when it starts" : "Drag to change when it ends")
            .accessibilityHidden(true)
    }

    @ViewBuilder private var label: some View {
        if let edge {
            Text(span.label())
                .font(.caption.weight(.semibold).monospacedDigit())
                .foregroundStyle(Palette.onAccent)
                .padding(.horizontal, Theme.Space.s)
                .frame(height: Theme.SpanEdit.labelHeight)
                .background(.tint, in: Capsule())
                .fixedSize()
                .offset(y: (edge == .end ? 1 : -1) * (Theme.SpanEdit.labelHeight + Theme.Space.xs))
                .allowsHitTesting(false)
        }
    }

    private func drag(_ e: Edge) -> some Gesture {
        // Global: the block's own coordinates move while it changes.
        DragGesture(minimumDistance: e == .middle ? Theme.SpanEdit.slop : 1, coordinateSpace: .global)
            .onChanged { v in
                let from = base ?? span
                if base == nil { base = span; edge = e }
                let next = moved(from, e, v.translation.height)
                if next != span { change(next) }
            }
            .onEnded { v in
                let from = base ?? span
                base = nil
                edge = nil
                commit(moved(from, e, v.translation.height))
            }
    }

    private func moved(_ from: MinuteSpan, _ e: Edge, _ dy: CGFloat) -> MinuteSpan {
        let minutes = Double(dy / hourHeight * 60)
        return switch e {
        case .start: SpanDrag.shared.start(span: from, delta: minutes)
        case .end: SpanDrag.shared.end(span: from, delta: minutes)
        case .middle: SpanDrag.shared.move(span: from, delta: minutes)
        }
    }
}

/// Where a block was before it is dragged: a faint dashed outline.
struct SpanOutline: View {
    var body: some View {
        RoundedRectangle(cornerRadius: Theme.Calendar.eventRadius, style: .continuous)
            .strokeBorder(Palette.secondaryText.opacity(Theme.Opacity.field), style: StrokeStyle(lineWidth: 1, dash: Theme.SpanEdit.dash))
            .allowsHitTesting(false)
    }
}

/// "Added at 09:30 · Undo" at the bottom of Today and the Calendar. ⌘Z does the same while it shows.
struct UndoToast: ViewModifier {
    @Environment(TasksModel.self) private var tasks
    @Environment(\.undoManager) private var undoManager

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let note = tasks.note {
                    HStack(spacing: Theme.Space.m) {
                        Text(note.text).lineLimit(1)
                        if note.undo != nil {
                            Button("Undo") { withMotion { tasks.undoNote(note.id) } }
                                .buttonStyle(.plain)
                                .fontWeight(.semibold)
                                .foregroundStyle(.tint)
                        }
                    }
                    .font(.callout)
                    .padding(.horizontal, Theme.Space.l)
                    .frame(height: Theme.Toast.height)
                    .glassEffect(.regular, in: .capsule)
                    .padding(.bottom, Theme.Space.xl)
                    .transition(Motion.slide(.bottom))
                    .id(note.id)
                }
            }
            .onChange(of: tasks.note?.id) { _, id in
                guard let id, tasks.note?.undo != nil else { return }
                undoManager?.registerUndo(withTarget: tasks) { model in
                    MainActor.assumeIsolated { withMotion { model.undoNote(id) } }
                }
            }
    }
}
