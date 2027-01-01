import SwiftUI
@preconcurrency import ZenTaskShared

/// A subscription's drawn icon, or its first letter, on its tile.
struct SubTile: View {
    let iconId: String?
    let letter: String
    let tone: String
    let size: CGFloat
    var round = false

    init(row: SubRow, size: CGFloat) { self.init(iconId: row.iconId, letter: row.letter, tone: row.tone, size: size) }

    /// For a name nobody saved yet.
    init(name: String, iconId: String? = nil, tone: String? = nil, size: CGFloat) {
        self.init(iconId: SubLook.shared.icon(id: iconId, name: name), letter: SubLook.shared.letter(name: name), tone: SubLook.shared.tone(tone: tone, name: name), size: size)
    }

    init(iconId: String?, letter: String, tone: String, size: CGFloat, round: Bool = false) {
        self.iconId = iconId
        self.letter = letter
        self.tone = tone
        self.size = size
        self.round = round
    }

    var body: some View {
        IconTile(iconId: iconId, tone: tone, size: size, round: round)
            .overlay {
                if iconId == nil {
                    Text(letter)
                        .font(.system(size: size * (letter.count > 1 ? Theme.Subs.letters : Theme.Subs.letter), weight: .bold))
                        .foregroundStyle(DrawnArt.tone(tone).ink)
                        .accessibilityHidden(true)
                }
            }
    }
}

/// What a date is, as a round sign.
struct SubMark: View {
    enum Kind { case ring, late, auto, paid, failed, skipped }
    let kind: Kind
    var size = Theme.Subs.mark

    var body: some View {
        ZStack {
            switch kind {
            case .ring: Circle().strokeBorder(.tint, lineWidth: Theme.Habits.ringStrong)
            case .late: Circle().strokeBorder(Palette.overdue, lineWidth: Theme.Habits.ringStrong)
            case .auto: Image(systemName: "repeat").font(.system(size: size * Theme.Subs.repeatGlyph)).foregroundStyle(Palette.secondaryText)
            case .paid:
                Circle().fill(Palette.doneFill)
                glyph("checkmark").foregroundStyle(Palette.onAccent)
            case .failed:
                Circle().strokeBorder(Palette.overdue, lineWidth: Theme.Habits.ringStrong)
                glyph("xmark").foregroundStyle(Palette.overdue)
            case .skipped:
                Circle().strokeBorder(Palette.border, lineWidth: Theme.Habits.ringStrong)
                glyph("forward.end").foregroundStyle(Palette.secondaryText)
            }
        }
        .frame(width: size, height: size)
        .contentShape(Circle())
    }

    private func glyph(_ name: String) -> some View {
        Image(systemName: name).font(.system(size: size * Theme.Subs.markGlyph, weight: .bold))
    }
}

/// The sign at the left of a row. A ring pays; a repeat and a check open what else can have happened.
struct SubSignButton: View {
    @Environment(SubsModel.self) private var subs
    let id: String
    let due: Int32?
    let kind: SubMark.Kind
    var size = Theme.Subs.mark

    var body: some View {
        if let due {
            switch kind {
            case .ring, .late:
                Button { subs.pay(id, due) } label: { SubMark(kind: kind, size: size) }
                    .buttonStyle(.plain)
                    .help("Paid")
                    .accessibilityLabel("Paid")
            default:
                Menu { SubPaymentMenu(id: id, due: due, kind: kind) } label: { SubMark(kind: kind, size: size) }
                    .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
                    .fixedSize()
                    .help(kind == .paid ? "Paid" : "Pays itself")
                    .accessibilityLabel(kind == .paid ? "Paid" : "Pays itself")
            }
        } else {
            SubMark(kind: kind, size: size).opacity(Theme.Opacity.archived)
        }
    }
}

/// What can be said about one date: on its sign, and in a row's context menu.
struct SubPaymentMenu: View {
    @Environment(SubsModel.self) private var subs
    let id: String
    let due: Int32
    let kind: SubMark.Kind

    var body: some View {
        switch kind {
        case .paid, .skipped:
            Button("Not paid", systemImage: "circle") { subs.notPaid(id, due) }
            Button("Another amount…", systemImage: "tag") { subs.sheet = .payment(id, due, .amount) }
            Button("Another day…", systemImage: "calendar") { subs.sheet = .payment(id, due, .day) }
            Button("It failed", systemImage: "xmark.circle") { subs.fail(id, due) }
        case .auto:
            Button("Paid now", systemImage: "checkmark.circle") { subs.pay(id, due) }
            Button("Another amount…", systemImage: "tag") { subs.sheet = .payment(id, due, .amount) }
            Button("It failed", systemImage: "xmark.circle") { subs.fail(id, due) }
        case .ring, .late, .failed:
            Button("Paid", systemImage: "checkmark.circle") { subs.pay(id, due) }
            Button("Another amount…", systemImage: "tag") { subs.sheet = .payment(id, due, .amount) }
            Button("Another day…", systemImage: "calendar") { subs.sheet = .payment(id, due, .day) }
            Button("Skip", systemImage: "forward.end") { subs.skip(id, due) }
        }
    }
}

/// Everything a subscription can do, for its context menu and the details' "…".
struct SubMenu: View {
    @Environment(SubsModel.self) private var subs
    let row: SubRow

    var body: some View {
        let id = row.sub.id
        if row.sub.cancelledOn == nil {
            if let due = row.due?.int32Value { SubPaymentMenu(id: id, due: due, kind: row.mark) }
            if row.need == .late, subs.lateCount(id) > 1 { Button("Paid, all of them", systemImage: "checkmark.circle.fill") { subs.payAll(id) } }
            Divider()
        }
        Button("Edit…", systemImage: "pencil") { subs.sheet = .edit(id) }
        if row.sub.cancelledOn == nil {
            Button("Cancel…", systemImage: "nosign") { subs.sheet = .cancel(id) }
        } else {
            Button("Renew…", systemImage: "repeat") { subs.sheet = .renew(id) }
        }
        Divider()
        Button("Delete…", systemImage: "trash", role: .destructive) { subs.confirmDelete = row.sub }
    }
}

extension SubRow {
    var mark: SubMark.Kind {
        switch need {
        case .late: return .late
        case .failed: return .failed
        default: break
        }
        switch sign {
        case .ring: return .ring
        case .check: return .paid
        case .repeat: return .auto
        }
    }

    var isLate: Bool { need == .late || need == .failed }
}

/// The name, then the day, then (small, last, or not at all) the amount.
struct SubWords: View {
    let name: String
    let line: String
    var amount: String? = nil
    var late = false

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Subs.lineGap) {
            Text(name).font(.body.weight(.semibold))
            (Text(line).foregroundStyle(late ? AnyShapeStyle(Palette.overdue) : AnyShapeStyle(.primary))
                + Text(amount.map { " · " + $0 } ?? "").foregroundStyle(Palette.secondaryText))
                .font(.callout.monospacedDigit())
        }
        .lineLimit(1)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// One subscription in a list: its sign (unless it needs something: then its buttons), its tile and its words.
struct SubListRow: View {
    @Environment(SubsModel.self) private var subs
    let row: SubRow
    var selected = false
    /// On Today: the sign in front answers, without buttons at the end.
    var plain = false
    let select: () -> Void

    var body: some View {
        HStack(spacing: Theme.Space.m) {
            if plain || row.need == nil, row.sub.cancelledOn == nil {
                SubSignButton(id: row.sub.id, due: row.due?.int32Value, kind: row.mark)
            }
            SubTile(row: row, size: Theme.Subs.tile)
            SubWords(name: row.sub.name, line: row.line, amount: row.sub.cancelledOn == nil ? row.amountText : nil, late: row.isLate)
            if !plain { SubRowButtons(row: row) }
        }
        .subRow(selected: selected, select: select)
        .contextMenu { SubMenu(row: row) }
    }
}

/// What a row asks for.
struct SubRowButtons: View {
    @Environment(SubsModel.self) private var subs
    let row: SubRow
    var height = Theme.Subs.buttonHeight

    var body: some View {
        let id = row.sub.id
        HStack(spacing: Theme.Space.s) {
            if row.sub.cancelledOn != nil {
                Button("Renew") { subs.sheet = .renew(id) }.buttonStyle(HabitButtonStyle(height: height))
            } else {
                switch row.need {
                case .late: paid
                case .failed:
                    paid
                    Button("Skip") { if let due = row.due?.int32Value { subs.skip(id, due) } }.buttonStyle(HabitButtonStyle(height: height))
                case .trial, .ask:
                    Button("Keep") { subs.keep(id) }.buttonStyle(HabitButtonStyle(role: .soft, height: height))
                    Button("Cancel…") { subs.sheet = .cancel(id) }.buttonStyle(HabitButtonStyle(height: height))
                case nil: EmptyView()
                }
            }
        }
        .fixedSize()
    }

    private var paid: some View {
        Button("Paid") { if let due = row.due?.int32Value { subs.pay(row.sub.id, due) } }.buttonStyle(HabitButtonStyle(role: .soft, height: height))
    }
}

/// A card about to expire, and where what runs on it goes.
struct SubCardListRow: View {
    @Environment(SubsModel.self) private var subs
    let row: SubCardRow
    @State private var picking = false

    var body: some View {
        HStack(spacing: Theme.Space.m) {
            SubTile(iconId: "card", letter: "", tone: row.tone, size: Theme.Subs.tile)
            SubWords(name: row.card.name, line: row.line, late: row.expired)
            Button("Move \(row.toMove.count)") { picking = true }
                .buttonStyle(HabitButtonStyle(role: .soft, height: Theme.Subs.buttonHeight))
                .popover(isPresented: $picking, arrowEdge: .bottom) {
                    SubCardPicker(selected: nil, without: row.card.id, none: false) { to in
                        picking = false
                        if let to { subs.moveCard(row.card, to: to) }
                    }
                }
        }
        .subRow(selected: false) { subs.sheet = .cards }
        .contextMenu { Button("Edit cards…", systemImage: "creditcard") { subs.sheet = .cards } }
    }
}

private struct SubRowFrame: ViewModifier {
    let selected: Bool
    let select: () -> Void

    func body(content: Content) -> some View {
        content
            .padding(.horizontal, Theme.Card.rowPadding)
            .frame(height: Theme.Subs.rowHeight)
            .background(selected ? Palette.selectedRow : .clear)
            .contentShape(Rectangle())
            .onTapGesture(perform: select)
            .accessibilityAddTraits(selected ? [.isButton, .isSelected] : .isButton)
    }
}

extension View {
    func subRow(selected: Bool, select: @escaping () -> Void) -> some View { modifier(SubRowFrame(selected: selected, select: select)) }

    /// One row's share of a card, so that a long card can be built row by row while it scrolls. (Clipping a whole `CardBox`
    /// instead rounds the wash of the selected row at its own corners too.)
    func cardSlice(first: Bool, last: Bool) -> some View {
        let hidden = -2 * Theme.Card.radius
        let shape = RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous)
        return background { shape.fill(.background).padding(.top, first ? 0 : hidden).padding(.bottom, last ? 0 : hidden) }
            .clipShape(UnevenRoundedRectangle(topLeadingRadius: first ? Theme.Card.radius : 0, bottomLeadingRadius: last ? Theme.Card.radius : 0,
                                              bottomTrailingRadius: last ? Theme.Card.radius : 0, topTrailingRadius: first ? Theme.Card.radius : 0, style: .continuous))
            .overlay { shape.strokeBorder(Palette.border, lineWidth: Theme.Card.border).padding(.top, first ? 0 : hidden).padding(.bottom, last ? 0 : hidden) }
            .clipped()
    }
}

/// "Needs you · 5": what a group of rows is, in plain case.
struct SubCaption<Trailing: View>: View {
    let text: String
    var top = Theme.Subs.sectionTop
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: Theme.Space.s) {
            Text(text).font(.body.weight(.semibold)).accessibilityAddTraits(.isHeader)
            Spacer(minLength: 0)
            trailing
        }
        .frame(height: Theme.Card.captionHeight)
        .padding(.top, top)
        .padding(.bottom, Theme.Subs.captionBottom)
    }
}

extension SubCaption where Trailing == EmptyView {
    init(_ text: String, top: CGFloat = Theme.Subs.sectionTop) { self.init(text: text, top: top) { EmptyView() } }
}
