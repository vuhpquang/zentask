import SwiftUI

/// Caption above a card: "SCHEDULE", "OVERDUE · 2", with optional trailing icon buttons.
struct CardCaption<Trailing: View>: View {
    let text: String
    var color: Color = Palette.caption
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: Theme.Space.s) {
            Text(text.uppercased())
                .font(.caption.weight(.semibold))
                .tracking(Theme.Card.captionTracking)
                .foregroundStyle(color)
            Spacer(minLength: 0)
            trailing
        }
        .frame(height: Theme.Card.captionHeight)
    }
}

extension CardCaption where Trailing == EmptyView {
    init(_ text: String, color: Color = Palette.caption) {
        self.init(text: text, color: color) { EmptyView() }
    }
}

/// A white card with a 1 pt edge, radius 12. Rows inside are separated by spacing, not hairlines.
struct CardBox<Content: View>: View {
    var padding: CGFloat = Theme.Space.xs
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(.vertical, padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }
}

/// The accent "+" square in area headers (new task, new habit, new countdown).
struct AddButton: View {
    let help: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "plus")
                .font(.system(size: Theme.AddButton.icon, weight: .semibold))
                .foregroundStyle(Palette.onAccent)
                .frame(width: Theme.AddButton.size, height: Theme.AddButton.size)
                .background(.tint, in: RoundedRectangle(cornerRadius: Theme.AddButton.radius, style: .continuous))
                .contentShape(RoundedRectangle(cornerRadius: Theme.AddButton.radius, style: .continuous))
        }
        .buttonStyle(.plain)
        .help(help)
        .accessibilityLabel(help)
    }
}

/// A plain icon button (search, move overdue, toolbar icons): hover wash, tooltip = its name.
struct IconButton: View {
    let symbol: String
    let help: String
    var tint: Color? = nil
    let action: () -> Void
    @State private var hover = false

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: Theme.IconButton.icon))
                .foregroundStyle(tint.map { AnyShapeStyle($0) } ?? AnyShapeStyle(Palette.secondaryText))
                .frame(width: Theme.IconButton.size, height: Theme.IconButton.size)
                .background(hover ? AnyShapeStyle(Palette.border.opacity(Theme.IconButton.hover)) : AnyShapeStyle(.clear),
                            in: RoundedRectangle(cornerRadius: Theme.IconButton.radius, style: .continuous))
                .contentShape(RoundedRectangle(cornerRadius: Theme.IconButton.radius, style: .continuous))
        }
        .buttonStyle(.plain)
        .onHover { hover = $0 }
        .help(help)
        .accessibilityLabel(help)
    }
}

/// Area header: big title, a line under it, actions on the right.
struct AreaHeader<Actions: View>: View {
    let title: String
    let subtitle: String
    @ViewBuilder var actions: Actions

    var body: some View {
        HStack(alignment: subtitle.isEmpty ? .center : .top, spacing: Theme.Space.s) {
            VStack(alignment: .leading, spacing: Theme.Space.xxs) {
                Text(title).font(.largeTitle.weight(.bold))
                if !subtitle.isEmpty {
                    Text(subtitle).font(.callout).foregroundStyle(Palette.secondaryText)
                }
            }
            Spacer(minLength: Theme.Space.m)
            HStack(spacing: Theme.Space.s) { actions }.padding(.top, subtitle.isEmpty ? 0 : Theme.Space.xs)
        }
    }
}
