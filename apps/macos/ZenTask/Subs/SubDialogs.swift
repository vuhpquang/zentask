import AppKit
import SwiftUI
@preconcurrency import ZenTaskShared

/// One date put right: paid (on which day, with what, how much), failed, or skipped.
struct SubPaymentDialog: View {
    @Environment(SubsModel.self) private var subs
    @Environment(\.dismiss) private var dismiss
    let id: String
    let due: Int32
    let part: PaymentPart

    private enum State3: Hashable { case paid, failed, skip }
    @State private var what: State3
    @State private var paidOn: Int32
    @State private var cardId: String?
    @State private var amount: String
    @State private var open: Part?
    @State private var error: String?

    private enum Part { case day, card }

    /// Filled before it is drawn: the sheet takes its size from what it starts with.
    init(subs: SubsModel, id: String, due: Int32, part: PaymentPart) {
        self.id = id
        self.due = due
        self.part = part
        let p = subs.details(id)?.payments.first { $0.due == due }
        _what = State(initialValue: p?.state == .failed ? .failed : p?.state == .skipped ? .skip : .paid)
        // A new answer is about today; one that is there keeps its day.
        _paidOn = State(initialValue: p?.paidOn?.int32Value ?? (p?.state == .paid ? due : subs.today))
        _cardId = State(initialValue: p?.cardId ?? subs.row(id)?.sub.cardId)
        _amount = State(initialValue: subs.typed(p?.amount ?? subs.row(id)?.amount))
    }

    private var payment: SubPaymentRow? { subs.details(id)?.payments.first { $0.due == due } }
    private var was: KotlinLong? { payment?.amount ?? subs.row(id)?.amount }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            HStack {
                Text("\(subs.row(id)?.sub.name ?? ""), \(payment?.day ?? subs.day(due))").font(.headline).lineLimit(1)
                Spacer(minLength: Theme.Space.s)
                SegmentBar(items: [.init(value: .paid, title: "Paid"), .init(value: .failed, title: "Failed"), .init(value: .skip, title: "Skip")], selection: $what)
            }
            .padding(.bottom, Theme.Space.xs)
            if what == .paid {
                HStack(spacing: Theme.Space.s) {
                    SubFieldButton(symbol: "calendar", label: "Paid on", value: subs.day(paidOn), filled: true, open: part(.day)) {
                        SubDayPicker(day: paidOn) { paidOn = $0; open = nil }
                    }
                    SubFieldButton(symbol: "creditcard", label: "Paid with", value: subs.card(cardId)?.name ?? "None", filled: cardId != nil, open: part(.card)) {
                        SubCardPicker(selected: cardId) { cardId = $0?.id; open = nil }
                    }
                }
                SubAmountBox(label: "Amount", text: $amount, starts: part == .amount).onChange(of: amount) { error = nil }
            }
            if let error { SubError(text: error) }
            SubSheetButtons(done: "Save", save: save).padding(.top, Theme.Space.s)
        }
        .padding(Theme.Subs.cardPadding)
        .frame(width: Theme.Subs.dialogWidth)
        .background(.background)
        .onAppear { if part == .day { open = .day } }
    }

    private func part(_ p: Part) -> Binding<Bool> { Binding(get: { open == p }, set: { open = $0 ? p : open == p ? nil : open }) }

    private func save() {
        switch what {
        case .failed: subs.fail(id, due)
        case .skip: subs.skip(id, due)
        case .paid:
            let value = subs.amount(amount, was: was)
            if value == nil, !amount.trimmingCharacters(in: .whitespaces).isEmpty { error = "An amount like \(subs.sampleAmount)"; return }
            if let reason = subs.correct(id, due, paidOn: paidOn, amount: value, cardId: cardId == subs.row(id)?.sub.cardId ? nil : cardId) { error = reason; return }
        }
        dismiss()
    }
}

/// Cancelling in two steps: on their page, then here, with the day it can be used until.
struct SubCancelDialog: View {
    @Environment(SubsModel.self) private var subs
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    let id: String
    @State private var opened = false
    @State private var until: Int32?
    @State private var picking = false

    var body: some View {
        if let details = subs.details(id) {
            let end = until ?? details.next?.int32Value ?? subs.today
            let host = details.cancelHost
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: Theme.Space.m) {
                    SubTile(row: details.row, size: Theme.Subs.cardTile)
                    Text("Cancel \(details.row.sub.name)").font(.headline).lineLimit(2)
                }
                .padding(.bottom, Theme.Subs.cardPadding)
                if let host, let url = details.cancelUrl.flatMap(URL.init(string:)) {
                    step(1, done: opened, "Cancel on \(host)") {
                        Button { opened = true; openURL(url) } label: {
                            HStack(spacing: Theme.Habits.coinGap) { Text("Open"); Image(systemName: "arrow.up.right").font(.caption.weight(.semibold)) }
                        }
                        .buttonStyle(HabitButtonStyle(role: .soft))
                    }
                    Spacer().frame(height: Theme.Space.m)
                }
                step(host == nil ? 1 : 2, done: false, "Usable until") {
                    Button(subs.day(end)) { picking = true }
                        .buttonStyle(HabitButtonStyle(role: .soft))
                        .popover(isPresented: $picking, arrowEdge: .bottom) { SubDayPicker(day: end) { until = $0; picking = false } }
                }
                SubSheetButtons(cancel: "Not yet", done: "I cancelled it") {
                    subs.cancel(id, until: end)
                    dismiss()
                }
                .padding(.top, Theme.Space.xl)
            }
            .padding(Theme.Subs.dialogPadding)
            .frame(width: Theme.Subs.dialogWidth)
            .background(.background)
            .onAppear { Usage.opened(SubUsage.shared.CANCEL) }
        }
    }

    private func step(_ n: Int, done: Bool, _ text: String, @ViewBuilder trailing: () -> some View) -> some View {
        HStack(spacing: Theme.Space.m) {
            ZStack {
                if done { SubMark(kind: .paid, size: Theme.Subs.stepMark) }
                else {
                    Circle().fill(Palette.railSelected)
                    Text("\(n)").font(.body.weight(.bold)).foregroundStyle(Palette.railSelectedInk)
                }
            }
            .frame(width: Theme.Subs.stepMark, height: Theme.Subs.stepMark)
            Text(text).fontWeight(.medium).lineLimit(1)
            Spacer(minLength: 0)
            trailing()
        }
    }
}

/// The pen: everything that was said when it was added, and its cancel page and note.
struct SubEditor: View {
    @Environment(SubsModel.self) private var subs
    @Environment(\.dismiss) private var dismiss
    let id: String
    /// Runs again from a day, instead of changing what runs.
    let renewing: Bool
    @State private var original: SubFields?
    @State private var name = ""
    @State private var iconId: String?
    @State private var tone: String?
    @State private var plan: SubPlan?
    @State private var next: Int32?
    @State private var amount = ""
    @State private var cardId: String?
    @State private var url = ""
    @State private var note = ""
    @State private var open: Part?
    @State private var picking = false
    @State private var error: String?
    @FocusState private var focused: Bool

    private enum Part { case day, every, card }

    /// Filled before it is drawn: the sheet takes its size from what it starts with.
    init(subs: SubsModel, id: String, renewing: Bool) {
        self.id = id
        self.renewing = renewing
        guard let fields = subs.fields(id) else { return }
        _original = State(initialValue: fields)
        _name = State(initialValue: fields.sub.name)
        _iconId = State(initialValue: fields.sub.iconId)
        _tone = State(initialValue: fields.sub.tone)
        _plan = State(initialValue: fields.plan)
        // A cancelled one that can still be used goes on where it stops.
        _next = State(initialValue: renewing ? max(subs.today, fields.sub.usableUntil?.int32Value ?? 0) : fields.next?.int32Value)
        _amount = State(initialValue: subs.typed(fields.plan.amount))
        _cardId = State(initialValue: fields.sub.cardId)
        _url = State(initialValue: fields.sub.cancelUrl ?? "")
        _note = State(initialValue: fields.sub.note)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.s) {
            HStack(spacing: Theme.Space.m) {
                if renewing {
                    SubTile(name: name, iconId: iconId, tone: tone, size: Theme.Subs.cardTile)
                    Text("Renew \(name)").font(.headline)
                } else {
                    icon
                    TextField("Name", text: $name).textFieldStyle(.plain).font(.system(size: Theme.Subs.lineSize, weight: .medium)).focused($focused)
                }
            }
            .padding(.bottom, Theme.Space.xs)
            if let plan { tiles(plan) }
            if !renewing {
                SubFieldFrame(symbol: "nosign", label: "Cancel page", filled: !url.isEmpty, typed: true) {
                    TextField(SubServices.shared.of(name: name)?.cancelUrl.map { SubServices.shared.host(url: $0) } ?? "None", text: $url).textFieldStyle(.plain).font(.body.weight(.semibold))
                }
                SubFieldFrame(symbol: "text.alignleft", label: "Note", filled: !note.isEmpty, typed: true) {
                    TextField("None", text: $note).textFieldStyle(.plain).font(.body.weight(.semibold))
                }
            }
            if let error { SubError(text: error) }
            SubSheetButtons(done: renewing ? "Renew" : "Save", enabled: plan != nil && !name.trimmingCharacters(in: .whitespaces).isEmpty, save: save).padding(.top, Theme.Space.s)
        }
        .padding(Theme.Subs.cardPadding)
        .frame(width: Theme.Subs.cardWidth)
        .background(.background)
        .onAppear { focused = !renewing }
    }

    private var icon: some View {
        Button { picking = true } label: {
            SubTile(name: name, iconId: iconId, tone: tone, size: Theme.Subs.cardTile)
                .overlay(alignment: .bottomTrailing) {
                    Image(systemName: "pencil")
                        .font(.caption2.weight(.semibold))
                        .frame(width: Theme.Habits.badge, height: Theme.Habits.badge)
                        .background(.background, in: Circle())
                        .overlay(Circle().strokeBorder(Palette.border, lineWidth: Theme.Card.border))
                        .offset(x: Theme.Space.xs, y: Theme.Space.xs)
                }
        }
        .buttonStyle(.plain)
        .help("Icon and colour")
        .accessibilityLabel("Icon and colour")
        .popover(isPresented: $picking, arrowEdge: .bottom) {
            HabitIconPicker(iconId: Binding(get: { iconId ?? SubLook.shared.icon(id: nil, name: name) ?? SubLook.shared.LETTER }, set: { iconId = $0 }),
                            tone: Binding(get: { SubLook.shared.tone(tone: tone, name: name) }, set: { tone = $0 }), letter: SubLook.shared.letter(name: name))
        }
    }

    private func tiles(_ plan: SubPlan) -> some View {
        Grid(horizontalSpacing: Theme.Space.s, verticalSpacing: Theme.Space.s) {
            GridRow {
                if let next {
                    let free = original?.trial == true
                    SubFieldButton(symbol: free ? "flag" : "calendar", label: renewing ? "From" : free ? "Free until" : "Next", value: subs.day(next), filled: true, open: part(.day)) {
                        SubDayPicker(day: next) { self.next = $0; open = nil }
                    }
                }
                SubFieldButton(symbol: "clock", label: "Every", value: plan.every == 1 ? plan.unit.capitalized : "\(plan.every) \(plan.unit)s", filled: true, open: part(.every)) {
                    SubEveryPicker(every: Binding(get: { plan.every }, set: { self.plan = plan.with(every: $0) }), unit: Binding(get: { plan.unit }, set: { self.plan = plan.with(unit: $0) }))
                }
                SubPaysMenu(byHand: plan.byHand, filled: true) { self.plan = plan.with(pays: $0 ? SubTerm.companion.HAND : SubTerm.companion.AUTO) }
            }
            GridRow {
                SubAmountBox(label: "Price", text: $amount).onChange(of: amount) { error = nil }
                if !renewing {
                    SubFieldButton(symbol: "creditcard", label: "Paid with", value: subs.card(cardId)?.name ?? "None", filled: cardId != nil, open: part(.card)) {
                        SubCardPicker(selected: cardId) { cardId = $0?.id; open = nil }
                    }
                }
                // By hand, the next date can be counted from the day it was paid instead.
                if plan.byHand {
                    Menu {
                        Toggle("The due day", isOn: Binding(get: { plan.counts == SubTerm.companion.DUE }, set: { _ in self.plan = plan.with(counts: SubTerm.companion.DUE) }))
                        Toggle("The day it is paid", isOn: Binding(get: { plan.counts == SubTerm.companion.PAID }, set: { _ in self.plan = plan.with(counts: SubTerm.companion.PAID) }))
                    } label: {
                        SubField(symbol: "arrow.turn.down.right", label: "Counts from", value: plan.counts == SubTerm.companion.PAID ? "The day it is paid" : "The due day", filled: plan.counts == SubTerm.companion.PAID)
                    }
                    .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
                }
            }
        }
    }

    private func part(_ p: Part) -> Binding<Bool> { Binding(get: { open == p }, set: { open = $0 ? p : open == p ? nil : open }) }

    private func save() {
        guard let original, let plan else { return }
        let value = subs.amount(amount, was: original.plan.amount)
        if value == nil, !amount.trimmingCharacters(in: .whitespaces).isEmpty { error = "An amount like \(subs.sampleAmount)"; return }
        let new = plan.with(amount: .some(value.map { KotlinLong(value: $0) }))
        let link = url.trimmingCharacters(in: .whitespaces)
        let sub = original.sub.with(name: name, iconId: .some(iconId), tone: .some(tone), note: note, cancelUrl: .some(link.isEmpty ? nil : link), cardId: .some(cardId))
        if let reason = renewing ? subs.renew(id, from: next ?? subs.today, plan: new) : subs.save(original, sub: sub, plan: new, next: next) { error = reason } else { dismiss() }
    }
}

/// The cards: a name and when it expires, never a number.
struct SubCardsSheet: View {
    @Environment(SubsModel.self) private var subs
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var error: String?

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            Text("Cards").font(.headline)
            if !subs.cards.isEmpty {
                ScrollView {
                    SubGroup { ForEach(subs.cards, id: \.id) { SubCardLine(card: $0) } }
                }
                .frame(maxHeight: Theme.Subs.cardsHeight)
                .fixedSize(horizontal: false, vertical: true)
            }
            SubNameField(prompt: "Add a card", text: $name, error: $error) {
                do { _ = try subs.addCard(name, expires: nil); name = "" } catch { self.error = SubsModel.reason(error) }
            }
            HStack {
                Spacer()
                Button("Done") { dismiss() }.buttonStyle(HabitButtonStyle(role: .primary, height: Theme.Subs.mainButton)).keyboardShortcut(.cancelAction)
            }
        }
        .padding(Theme.Subs.dialogPadding)
        .frame(width: Theme.Subs.cardsWidth)
        .background(.background)
    }
}

private struct SubCardLine: View {
    @Environment(SubsModel.self) private var subs
    let card: PayCard
    @State private var name = ""
    @State private var error: String?
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: Theme.Subs.factGap) {
                SubTile(iconId: "card", letter: "", tone: SubLook.shared.tone(tone: card.tone, name: card.name), size: Theme.Subs.personIcon)
                TextField("Name", text: $name).textFieldStyle(.plain).fontWeight(.medium).focused($focused)
                    .onSubmit { save(expires: card.expires?.int32Value) }
                    .onChange(of: focused) { _, on in if !on, name != card.name { save(expires: card.expires?.int32Value) } }
                TokenPopover(text: card.expires.map { "Expires \(SubText.shared.month(stamp: $0.int32Value))" } ?? "No expiry") {
                    SubMonthPicker(month: card.expires?.int32Value, today: subs.today) { save(expires: $0) }
                }
                IconButton(symbol: "trash", help: "Delete \(card.name)") { subs.delete(card) }
            }
            .frame(height: Theme.Subs.rowHeight)
            if let error { SubError(text: error).padding(.bottom, Theme.Space.s) }
        }
        .padding(.leading, Theme.Space.m)
        .padding(.trailing, Theme.Space.xs)
        .onAppear { name = card.name }
    }

    private func save(expires: Int32?) {
        do { try subs.update(card, name: name, expires: expires); error = nil } catch { self.error = SubsModel.reason(error) }
    }
}

/// The month on a card (yyyyMM).
private struct SubMonthPicker: View {
    let month: Int32?
    let today: Int32
    let pick: (Int32?) -> Void

    var body: some View {
        let now = month ?? today / 100
        HStack(spacing: Theme.Space.s) {
            Picker("Month", selection: Binding(get: { now % 100 }, set: { pick(now / 100 * 100 + $0) })) {
                ForEach(1...12 as ClosedRange<Int32>, id: \.self) { Text(Calendar.current.standaloneMonthSymbols[Int($0) - 1]).tag($0) }
            }
            Picker("Year", selection: Binding(get: { now / 100 }, set: { pick($0 * 100 + now % 100) })) {
                ForEach(min(now / 100, today / 10_000)...(today / 10_000 + 15), id: \.self) { Text(String($0)).tag($0) }
            }
            Button("None") { pick(nil) }.disabled(month == nil)
        }
        .labelsHidden()
        .fixedSize()
        .padding(Theme.Space.l)
    }
}
