import SwiftUI
@preconcurrency import ZenTaskShared

/// What was typed and picked for a new subscription. Kept until it is added or cancelled, also across a restart.
struct SubDraftState: Codable, Equatable {
    var text = ""
    var day: Int32?
    /// [day] is when it stops being free.
    var trial = false
    var every: Int32?
    var unit: String?
    var pays: String?
    var cardId: String?
    var people: [String] = []
    /// An amount typed in its field.
    var amount: Int64?

    static func load() -> SubDraftState {
        UserDefaults.standard.data(forKey: SubsModel.draftKey).flatMap { try? JSONDecoder().decode(SubDraftState.self, from: $0) } ?? SubDraftState()
    }

    func save() {
        if self == SubDraftState() { UserDefaults.standard.removeObject(forKey: SubsModel.draftKey) }
        else { UserDefaults.standard.set(try? JSONEncoder().encode(self), forKey: SubsModel.draftKey) }
    }

    /// Takes the words of one kind out of the line: a field was picked instead.
    mutating func strip(_ kind: SubscriptionDraftText.Kind, _ read: SubscriptionDraftText?) {
        let line = NSMutableString(string: text)
        for token in (read?.tokens ?? []).filter({ $0.kind == kind }).sorted(by: { $0.start > $1.start }) where Int(token.end) <= line.length {
            line.deleteCharacters(in: NSRange(location: Int(token.start), length: Int(token.end - token.start)))
        }
        text = (line as String).replacingOccurrences(of: " {2,}", with: " ", options: .regularExpression)
    }

    // What counts: the line's own words first, then what was picked.

    func has(_ kind: SubscriptionDraftText.Kind, in read: SubscriptionDraftText?) -> Bool { read?.tokens.contains { $0.kind == kind } == true }

    func draft(_ read: SubscriptionDraftText?, today: Int32) -> SubDraft? {
        guard let base = read?.draft() else { return nil }
        let typedDay = has(.date, in: read) || has(.trial, in: read)
        let from = typedDay ? base.from : day ?? today
        let ends = typedDay ? base.trialEnds?.int32Value : trial ? day : nil
        let plan = base.plan.with(
            amount: .some(base.plan.amount ?? amount.map { KotlinLong(value: $0) }),
            every: has(.repeat, in: read) ? nil : every, unit: has(.repeat, in: read) ? nil : unit,
            day: typedDay ? nil : 0, pays: has(.pays, in: read) ? nil : pays)
        return SubDraft(name: base.name, plan: plan, from: from, trialEnds: ends.map { KotlinInt(int: $0) }, cardId: cardId, iconId: base.iconId, tone: base.tone,
                        note: base.note, cancelUrl: base.cancelUrl, people: people)
    }
}

/// A new subscription: one line of text whose known words are washed, and the same as six fields.
struct SubComposer: View {
    @Environment(SubsModel.self) private var subs
    @Environment(\.dismiss) private var dismiss
    @State private var state: SubDraftState
    @State private var open: Part?
    @State private var error: String?
    /// The question about another currency was answered with nothing: it goes in without an amount.
    @State private var asked = false
    @State private var cursor: TextSelection?
    @FocusState private var focused: Bool

    private enum Part { case day, every, card, people, price }

    init(text: String?) {
        var state = SubDraftState.load()
        if let text { state = SubDraftState(text: text) }
        _state = State(initialValue: state)
    }

    var body: some View {
        let read = subs.read(state.text)
        let draft = state.draft(read, today: subs.today)
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .top, spacing: Theme.Space.m) {
                SubTile(name: read?.name ?? "", size: Theme.Subs.cardTile)
                line(read).padding(.top, (Theme.Subs.cardTile - Theme.Space.xl) / 2)
            }
            .padding(.bottom, Theme.Card.rowPadding)
            fields(read, draft)
            if let error = error ?? (read?.cardNumber == true ? "That looks like a card number. Cards go by a name" : nil) { SubError(text: error).padding(.top, Theme.Space.s) }
            SubSheetButtons(done: "Add", enabled: draft != nil, onCancel: { SubDraftState().save() }) { add(read) }
                .padding(.top, Theme.Space.l)
        }
        .padding(Theme.Subs.cardPadding)
        .frame(width: Theme.Subs.cardWidth)
        .background(.background)
        .onAppear {
            focused = true
            Usage.opened(SubUsage.shared.ADD)
        }
        // Goes on after what is there, instead of selecting it.
        .onChange(of: focused) { _, on in if on { DispatchQueue.main.async { cursor = TextSelection(insertionPoint: state.text.endIndex) } } }
        .onChange(of: state) { _, new in new.save(); error = nil }
    }

    // MARK: The line

    private func line(_ read: SubscriptionDraftText?) -> some View {
        TextField("Netflix 260k on the 14th every month", text: $state.text, selection: $cursor, axis: .vertical)
            .textFieldStyle(.plain)
            .font(.system(size: Theme.Subs.lineSize, weight: .medium))
            .lineLimit(1...3)
            .background(alignment: .topLeading) {
                // The same text without ink, washed behind the words that were understood.
                Text(washed(read)).font(.system(size: Theme.Subs.lineSize, weight: .medium)).accessibilityHidden(true)
            }
            .focused($focused)
            .onSubmit { add(read) }
            .onChange(of: state.text) { asked = false }
            .accessibilityLabel("Subscription")
    }

    private func washed(_ read: SubscriptionDraftText?) -> AttributedString {
        let text = NSMutableAttributedString(string: state.text)
        for t in read?.tokens ?? [] where Int(t.end) <= text.length {
            let color = NSColor(t.kind == .foreign ? Palette.overdue : .themeAccent).withAlphaComponent(Theme.Composer.tokenWash)
            text.addAttribute(.backgroundColor, value: color, range: NSRange(location: Int(t.start), length: Int(t.end - t.start)))
        }
        text.addAttribute(.foregroundColor, value: NSColor.clear, range: NSRange(location: 0, length: text.length))
        return (try? AttributedString(text, including: \.appKit)) ?? AttributedString(state.text)
    }

    // MARK: The fields

    private func fields(_ read: SubscriptionDraftText?, _ draft: SubDraft?) -> some View {
        // Without a name there is no draft yet; the fields still show what was understood.
        var named = state
        named.text = "x " + state.text
        let shown = draft ?? named.draft(subs.read(named.text), today: subs.today)
        let plan = shown?.plan ?? SubPlan(amount: nil, every: 1, unit: SubTerm.companion.MONTH, day: 0, pays: SubTerm.companion.AUTO, counts: SubTerm.companion.DUE)
        let day = shown?.from ?? subs.today
        let free = shown?.trialEnds != nil
        let dated = state.day != nil || state.has(.date, in: read) || state.has(.trial, in: read)
        return Grid(horizontalSpacing: Theme.Space.s, verticalSpacing: Theme.Space.s) {
            GridRow {
                SubFieldButton(symbol: free ? "flag" : "calendar", label: free ? "Free until" : "Next", value: subs.day(day), filled: dated, open: part(.day)) {
                    SubStartPicker(day: day, free: free) { day, free in
                        state.strip(.date, read)
                        state.strip(.trial, subs.read(state.text))
                        state.day = day
                        state.trial = free
                    }
                }
                SubFieldButton(symbol: "clock", label: "Every", value: every(plan), filled: state.every != nil || state.has(.repeat, in: read), open: part(.every)) {
                    SubEveryPicker(every: Binding(get: { plan.every }, set: { pick(every: $0, unit: plan.unit, read) }),
                                   unit: Binding(get: { plan.unit }, set: { pick(every: plan.every, unit: $0, read) }))
                }
                SubPaysMenu(byHand: plan.byHand, filled: state.pays != nil || state.has(.pays, in: read)) { byHand in
                    state.strip(.pays, read)
                    state.pays = byHand ? SubTerm.companion.HAND : SubTerm.companion.AUTO
                }
            }
            GridRow {
                SubFieldButton(symbol: "creditcard", label: "Paid with", value: subs.card(state.cardId)?.name ?? "None", filled: state.cardId != nil, open: part(.card)) {
                    SubCardPicker(selected: state.cardId) { state.cardId = $0?.id; open = nil }
                }
                SubFieldButton(symbol: "person.2", label: "Shared", value: state.people.isEmpty ? "Only me" : "By \(state.people.count + 1)", filled: !state.people.isEmpty, open: part(.people)) {
                    SubNamesPicker(names: $state.people)
                }
                SubFieldButton(symbol: "tag", label: "Price", value: subs.text(plan.amount) ?? read?.foreignText ?? "None", filled: plan.amount != nil, open: part(.price)) {
                    SubAmountField(title: read?.foreignQuestion ?? "Price", text: subs.typed(plan.amount)) { text in price(text, read) }
                }
            }
        }
    }

    private func part(_ p: Part) -> Binding<Bool> { Binding(get: { open == p }, set: { open = $0 ? p : open == p ? nil : open }) }

    private func every(_ plan: SubPlan) -> String { plan.every == 1 ? plan.unit.capitalized : "\(plan.every) \(plan.unit)s" }

    private func pick(every: Int32, unit: String, _ read: SubscriptionDraftText?) {
        state.strip(.repeat, read)
        state.every = every
        state.unit = unit
    }

    private func price(_ text: String, _ read: SubscriptionDraftText?) -> Bool {
        let empty = text.trimmingCharacters(in: .whitespaces).isEmpty
        let amount = subs.amount(text)
        if amount == nil, !empty { return false }
        let asking = read?.foreign != nil
        state.strip(.amount, read)
        state.strip(.foreign, subs.read(state.text))
        state.amount = amount
        open = nil
        if asking { asked = true }
        return true
    }

    private func add(_ read: SubscriptionDraftText?) {
        guard let draft = state.draft(read, today: subs.today) else { return }
        // "$20" where everything is in ₫: what is it here? Nothing typed adds it without an amount.
        if read?.foreign != nil, draft.plan.amount == nil, !asked { open = .price; return }
        do {
            try subs.add(draft)
            SubDraftState().save()
            dismiss()
        } catch { self.error = SubsModel.reason(error) }
    }
}

/// The next date, or the day a trial ends.
struct SubStartPicker: View {
    let day: Int32
    let free: Bool
    let pick: (Int32, Bool) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            SegmentBar(items: [.init(value: false, title: "Next", symbol: "calendar"), .init(value: true, title: "Free until", symbol: "flag")],
                       selection: Binding(get: { free }, set: { pick(day, $0) }))
                .padding([.horizontal, .top], Theme.Space.l)
            SubDayPicker(day: day) { pick($0, free) }
        }
    }
}

struct SubPaysMenu: View {
    let byHand: Bool
    let filled: Bool
    let pick: (Bool) -> Void

    var body: some View {
        Menu {
            Toggle(isOn: Binding(get: { !byHand }, set: { _ in pick(false) })) { Label("Itself", systemImage: "repeat") }
            Toggle(isOn: Binding(get: { byHand }, set: { _ in pick(true) })) { Label("By hand", systemImage: "circle") }
        } label: { SubField(symbol: "repeat", label: "Pays", value: byHand ? "By hand" : "Itself", filled: filled) }
            .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
    }
}
