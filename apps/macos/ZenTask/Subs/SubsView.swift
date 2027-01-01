import SwiftUI
@preconcurrency import ZenTaskShared

/// The Subscriptions area (rail ⌘9): what needs doing, what comes next, and the details of the selected one. The first
/// time it asks for the currency and nothing else.
struct SubsView: View {
    @Environment(SubsModel.self) private var subs
    @Environment(TasksModel.self) private var tasks

    var body: some View {
        Group {
            if let board = subs.board {
                CrossFade(board.currency == nil ? 0 : board.isEmpty ? 1 : 2) { page in
                    switch page {
                    case 0: SubCurrencyStart()
                    case 1: SubEmptyPage()
                    default: full
                    }
                }
            } else { Color.clear }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onAppear { subs.start(); subs.setVisible(true) }
        .onDisappear { subs.setVisible(false) }
        .modifier(UndoToast())
    }

    private var full: some View {
        HStack(spacing: 0) {
            SubListView().frame(minWidth: Theme.Subs.listMin, maxWidth: .infinity)
            Divider().ignoresSafeArea(.container, edges: .top)
            CrossFade(subs.selected, id: subs.selected?.sub.id) { row in
                if let row, let details = subs.details(row.sub.id) { SubDetailPane(details: details) } else { Color.clear }
            }
            .frame(width: Theme.Subs.detailWidth)
            .background(.background, ignoresSafeAreaEdges: .top)
        }
    }
}

/// The sheets and the delete question. Once, on the window: while one area fades into another both are there, and each
/// would show the sheet.
struct SubSheets: ViewModifier {
    @Environment(SubsModel.self) private var subs

    func body(content: Content) -> some View {
        content
            .sheet(item: Binding(get: { subs.sheet }, set: { subs.sheet = $0 })) { sheet in
                Group {
                    switch sheet {
                    case .add(let text): SubComposer(text: text)
                    case .edit(let id): SubEditor(subs: subs, id: id, renewing: false)
                    case .renew(let id): SubEditor(subs: subs, id: id, renewing: true)
                    case .payment(let id, let due, let part): SubPaymentDialog(subs: subs, id: id, due: due, part: part)
                    case .cancel(let id): SubCancelDialog(id: id)
                    case .cards: SubCardsSheet()
                    }
                }
                .environment(subs)
            }
            .confirmationDialog("Delete \"\(subs.confirmDelete?.name ?? "")\"?", isPresented: Binding(get: { subs.confirmDelete != nil }, set: { if !$0 { subs.confirmDelete = nil } })) {
                Button("Delete", role: .destructive) {
                    if let sub = subs.confirmDelete { subs.delete(sub.id) }
                    subs.confirmDelete = nil
                }
                Button("Cancel", role: .cancel) { subs.confirmDelete = nil }
            } message: {
                Text("The subscription, its payments and its price history are deleted on every device.")
            }
    }
}

/// Needs you, Next 7 days, Later, Cancelled, and one small line of totals.
private struct SubListView: View {
    @Environment(SubsModel.self) private var subs
    /// The list has the keys as it opens, and again after a row was clicked or a sheet closed.
    @FocusState private var focused: Bool

    /// The page as a flat list, so that only what is on screen is built.
    private enum Item: Identifiable {
        case caption(String), cancelled(Int), row(SubRow, first: Bool, last: Bool), card(SubCardRow, first: Bool, last: Bool), totals(String)

        var id: String {
            switch self {
            case .caption(let text): "caption:" + text.prefix(4)
            case .cancelled: "cancelled"
            case .row(let row, _, _): row.sub.id
            case .card(let row, _, _): "card:" + row.card.id
            case .totals: "totals"
            }
        }
    }

    private func items(_ board: SubBoard) -> [Item] {
        var out: [Item] = []
        func rows(_ rows: [SubRow], more: Int = 0) { for (i, row) in rows.enumerated() { out.append(.row(row, first: i == 0, last: i + 1 == rows.count + more)) } }
        if board.needsCount > 0 {
            out.append(.caption("Needs you · \(board.needsCount)"))
            rows(board.needs, more: board.cards.count)
            for (i, card) in board.cards.enumerated() { out.append(.card(card, first: i == 0 && board.needs.isEmpty, last: i + 1 == board.cards.count)) }
        }
        if !board.soon.isEmpty { out.append(.caption("Next 7 days")); rows(board.soon) }
        if !board.later.isEmpty { out.append(.caption("Later")); rows(board.later) }
        if !board.cancelled.isEmpty {
            out.append(.cancelled(board.cancelled.count))
            if subs.showsCancelled { rows(board.cancelled) }
        }
        if let line = board.totals?.line { out.append(.totals(line)) }
        return out
    }

    var body: some View {
        if let board = subs.board {
            let selected = subs.selected?.sub.id
            ScrollViewReader { scroll in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 0) {
                        AreaHeader(title: "Subscriptions", subtitle: "") {
                            AddButton(help: "Add a subscription (⌘N)") { subs.sheet = .add(nil) }.keyboardShortcut("n", modifiers: .command)
                        }
                        .padding(.bottom, Theme.Space.l)
                        let items = items(board)
                        ForEach(items) { item in
                            switch item {
                            case .caption(let text): SubCaption(text, top: item.id == items.first?.id ? 0 : Theme.Subs.sectionTop)
                            case .cancelled(let count): cancelled(count)
                            case .row(let row, let first, let last):
                                SubListRow(row: row, selected: row.sub.id == selected) { subs.selection = row.sub.id; focused = true }.cardSlice(first: first, last: last)
                            case .card(let row, let first, let last): SubCardListRow(row: row).cardSlice(first: first, last: last)
                            case .totals(let text):
                                Text(text).font(.callout.monospacedDigit()).foregroundStyle(Palette.secondaryText).padding(.top, Theme.Space.l)
                            }
                        }
                    }
                    .padding(.horizontal, Theme.Subs.edge)
                    .padding(.vertical, Theme.Subs.top)
                }
                .subKeys(subs, focused: $focused) { scroll.scrollTo($0) }
                .onAppear { focused = true }
                .onChange(of: subs.sheet == nil) { _, closed in if closed { focused = true } }
            }
        }
    }

    private func cancelled(_ count: Int) -> some View {
        Button { withMotion { subs.showsCancelled.toggle() } } label: {
            HStack(spacing: Theme.Habits.coinGap) {
                Image(systemName: "chevron.right")
                    .font(.system(size: Theme.Subs.captionIcon, weight: .bold))
                    .rotationEffect(.degrees(subs.showsCancelled ? 90 : 0))
                    .foregroundStyle(Palette.secondaryText)
                Text("Cancelled · \(count)").font(.body.weight(.semibold))
                Spacer(minLength: 0)
            }
            .frame(height: Theme.Card.captionHeight)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .help(subs.showsCancelled ? "Hide" : "Show")
        .padding(.top, Theme.Subs.sectionTop)
        .padding(.bottom, Theme.Subs.captionBottom)
    }
}

extension View {
    /// ↑/↓ pick a row, Space says yes (Paid, Keep), Return edits, Delete asks.
    func subKeys(_ subs: SubsModel, focused: FocusState<Bool>.Binding, show: @escaping (String) -> Void) -> some View {
        func move(_ by: Int) -> KeyPress.Result {
            subs.move(by)
            if let id = subs.selected?.sub.id { show(id) }
            return .handled
        }
        return focusable()
            .focusEffectDisabled()
            .focused(focused)
            .onKeyPress(.downArrow) { move(1) }
            .onKeyPress(.upArrow) { move(-1) }
            .onKeyPress(.space) { subs.selected.map(subs.yes) == true ? .handled : .ignored }
            .onKeyPress(.return) {
                guard let id = subs.selected?.sub.id else { return .ignored }
                subs.sheet = .edit(id)
                return .handled
            }
            // The key itself sends U+007F, which `.delete` (U+0008) doesn't match.
            .onKeyPress(keys: [.delete, .deleteForward, KeyEquivalent("\u{7F}")]) { _ in
                subs.confirmDelete = subs.selected?.sub
                return .handled
            }
    }
}

// MARK: First opening

/// One currency for everything, and nothing else until it is there.
private struct SubCurrencyStart: View {
    @Environment(SubsModel.self) private var subs
    @Environment(AppModel.self) private var app
    @State private var search = ""
    @State private var picked: String?
    @State private var waited = false

    var body: some View {
        // Another device may have picked one: ask only once the server has answered, or can't be reached.
        if app.signedIn, !app.heard, !waited {
            ProgressView().task {
                try? await _Concurrency.Task.sleep(for: .seconds(Theme.Subs.firstSync))
                waited = true
            }
        } else {
            choice
        }
    }

    private var choice: some View {
        let list = subs.currencies(search)
        let code = picked ?? list.first?.code
        return VStack(alignment: .leading, spacing: Theme.Space.l) {
            Text("Pick your currency").font(.system(size: Theme.Subs.pickTitle, weight: .bold))
            let shown = list.prefix(Theme.Subs.pickRows)
            VStack(spacing: 0) {
                ForEach(shown, id: \.code) { c in
                    SubCurrencyRow(currency: c, selected: c.code == code) { picked = c.code }.cardSlice(first: c.code == shown.first?.code, last: c.code == shown.last?.code)
                }
                if list.isEmpty {
                    Text("No currency found").foregroundStyle(Palette.secondaryText).frame(maxWidth: .infinity, minHeight: Theme.Subs.rowHeight).cardSlice(first: true, last: true)
                }
            }
            SubSearchField(text: $search)
            Button { if let code { subs.pickCurrency(code) } } label: { Text("Start").frame(maxWidth: .infinity) }
                .buttonStyle(SubWideButtonStyle(role: .primary, height: Theme.Subs.wideButton))
                .keyboardShortcut(.defaultAction)
                .disabled(code == nil)
        }
        .frame(width: Theme.Subs.pickWidth)
        .padding(.top, Theme.Subs.pickTop)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .onChange(of: search) { picked = nil }
        .onKeyPress(.downArrow) { move(1, list, code) }
        .onKeyPress(.upArrow) { move(-1, list, code) }
    }

    private func move(_ by: Int, _ list: [SubCurrency], _ code: String?) -> KeyPress.Result {
        let shown = list.prefix(Theme.Subs.pickRows).map(\.code)
        guard !shown.isEmpty else { return .ignored }
        picked = shown[min(max((code.flatMap(shown.firstIndex) ?? 0) + by, 0), shown.count - 1)]
        return .handled
    }
}

struct SubCurrencyRow: View {
    let currency: SubCurrency
    let selected: Bool
    let pick: () -> Void

    var body: some View {
        Button(action: pick) {
            HStack(spacing: Theme.Space.m) {
                SubTile(iconId: nil, letter: currency.sign, tone: currency.tone, size: Theme.Subs.tile)
                Text(currency.name).font(.body.weight(.semibold)).lineLimit(1)
                Spacer(minLength: 0)
                Text(currency.code).font(.callout).foregroundStyle(Palette.secondaryText)
                ZStack {
                    if selected {
                        Circle().fill(.tint)
                        Image(systemName: "checkmark").font(.system(size: Theme.Subs.pickCheck * Theme.Subs.markGlyph, weight: .bold)).foregroundStyle(Palette.onAccent)
                    }
                }
                .frame(width: Theme.Subs.pickCheck, height: Theme.Subs.pickCheck)
            }
            .padding(.horizontal, Theme.Card.rowPadding)
            .frame(height: Theme.Subs.rowHeight)
            .background(selected ? Palette.selectedRow : .clear)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

struct SubSearchField: View {
    @Binding var text: String

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Subs.groupRadius, style: .continuous)
        HStack(spacing: Theme.Subs.factGap) {
            Image(systemName: "magnifyingglass").font(.system(size: Theme.Subs.factIcon)).foregroundStyle(Palette.secondaryText)
            TextField("Search", text: $text).textFieldStyle(.plain)
        }
        .padding(.horizontal, Theme.Space.m)
        .frame(height: Theme.Subs.fieldHeight)
        .background(.background, in: shape)
        .overlay(shape.strokeBorder(Palette.border, lineWidth: Theme.Card.border))
    }
}

/// Nothing yet: one line to type, and the usual ones to start with.
private struct SubEmptyPage: View {
    @Environment(SubsModel.self) private var subs

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Subs.groupRadius, style: .continuous)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                AreaHeader(title: "Subscriptions", subtitle: "") {}
                    .padding(.bottom, Theme.Space.l)
                Button { subs.sheet = .add(nil) } label: {
                    HStack(spacing: Theme.Subs.factGap) {
                        Image(systemName: "plus").font(.system(size: Theme.Subs.factIcon, weight: .semibold)).foregroundStyle(.tint)
                        Text("Netflix on the 14th every month").foregroundStyle(Palette.secondaryText)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, Theme.Card.rowPadding)
                    .frame(height: Theme.Subs.firstLine)
                    .background(.background, in: shape)
                    .overlay(shape.strokeBorder(.tint, lineWidth: Theme.Card.selected))
                    .contentShape(shape)
                }
                .buttonStyle(.plain)
                .keyboardShortcut("n", modifiers: .command)
                .accessibilityLabel("Add a subscription")
                SubCaption("Start with", top: Theme.Space.xxl)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Theme.Subs.startGap), count: Theme.Subs.startColumns), spacing: Theme.Subs.startGap) {
                    ForEach(SubServices.shared.START, id: \.name) { service in
                        Button { subs.sheet = .add(service.name + " ") } label: {
                            HStack(spacing: Theme.Subs.factGap) {
                                SubTile(name: service.name, size: Theme.Subs.tile)
                                Text(service.name).font(.body.weight(.semibold)).lineLimit(1)
                                Spacer(minLength: 0)
                            }
                            .padding(.horizontal, Theme.Space.m)
                            .frame(height: Theme.Subs.startHeight)
                            .background(.background, in: RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous).strokeBorder(Palette.border, lineWidth: Theme.Card.border))
                            .contentShape(RoundedRectangle(cornerRadius: Theme.Card.radius, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .frame(maxWidth: Theme.Subs.emptyWidth, alignment: .leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, Theme.Subs.edge)
            .padding(.vertical, Theme.Subs.top)
        }
    }
}
