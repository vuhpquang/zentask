import SwiftUI
@preconcurrency import ZenTaskShared

/// Everything about one subscription, beside the page, Today and the calendar.
struct SubDetailPane: View {
    @Environment(SubsModel.self) private var subs
    let details: SubDetails

    private var id: String { details.row.sub.id }
    private var cancelled: Bool { details.row.sub.cancelledOn != nil }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                tools
                header
                VStack(alignment: .leading, spacing: Theme.Space.l) {
                    if let open = details.open { SubOpenCard(details: details, text: open) }
                    if let trial = details.trial { SubTrialCard(row: details.row, trial: trial) }
                    if cancelled { ended } else { facts }
                }
                if !details.people.isEmpty { SubPeople(details: details) }
                if !cancelled { cancel.padding(.top, Theme.Space.l) }
                if !details.prices.isEmpty { SubPrices(details: details) } else if !cancelled { AddPrice(id: id).padding(.top, Theme.Space.l) }
                if !details.row.sub.note.isEmpty { note }
                if !details.payments.isEmpty { SubPayments(details: details) }
            }
            .padding(.horizontal, Theme.Space.l + Theme.Space.xs)
            .padding(.top, Theme.Space.l)
            .padding(.bottom, Theme.Space.xl)
        }
        .background(.background, ignoresSafeAreaEdges: .top)
    }

    private var tools: some View {
        HStack(spacing: 0) {
            Spacer()
            IconButton(symbol: "pencil", help: "Edit") { subs.sheet = .edit(id) }
            Menu { SubMenu(row: details.row) } label: {
                Image(systemName: "ellipsis").font(.system(size: Theme.IconButton.icon)).foregroundStyle(Palette.secondaryText)
                    .frame(width: Theme.IconButton.size, height: Theme.IconButton.size)
                    .contentShape(Rectangle())
            }
            .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
            .fixedSize()
            .help("More")
        }
        .padding(.bottom, Theme.Space.xs)
    }

    private var header: some View {
        HStack(spacing: Theme.Subs.heroGap) {
            SubTile(row: details.row, size: Theme.Subs.hero)
            VStack(alignment: .leading, spacing: 0) {
                Text(details.row.sub.name).font(.system(size: Theme.Subs.heroName, weight: .bold)).lineLimit(2)
                Text(details.subtitle).foregroundStyle(Palette.secondaryText)
            }
            Spacer(minLength: 0)
        }
        .padding(.bottom, Theme.Space.l)
    }

    // MARK: What it is

    private var facts: some View {
        SubGroup {
            if let next = details.nextText {
                SubFactPopover(symbol: "calendar", text: next, trailing: details.nextAway, strong: true) { close in
                    SubDayPicker(day: details.next?.int32Value ?? subs.today) { day in
                        close()
                        if let plan = details.row.plan { details.trial == nil ? subs.moveNext(id, plan, to: day) : subs.moveTrial(id, to: day) }
                    }
                }
                .help(details.trial == nil ? "Another date" : "When it stops being free")
            }
            if let remind = details.remind {
                if details.trial != nil {
                    SubFactPopover(symbol: "bell", text: remind, chevron: true) { _ in SubTrialReminder(sub: details.row.sub) }
                } else {
                    SubSettingsFact(text: remind)
                }
            }
            SubFactPopover(symbol: "creditcard", text: details.card?.name ?? "Add a card", faint: details.card == nil) { close in
                SubCardPicker(selected: details.card?.id, edits: true) { card in
                    close()
                    subs.payWith(id, card?.id)
                }
            }
            if details.people.isEmpty {
                SubFactPopover(symbol: "person", text: "Only me") { close in SubAddPerson(id: id, done: close) }
            }
            if details.trial == nil { SubAskedFact(details: details) }
        }
    }

    /// Cancelled: until when it can be used, and the way back.
    private var ended: some View {
        VStack(spacing: Theme.Space.s) {
            SubGroup {
                SubFactPopover(symbol: "calendar", text: details.row.line, strong: true) { close in
                    SubDayPicker(day: details.row.due?.int32Value ?? subs.today) { day in
                        close()
                        subs.usable(id, until: day)
                    }
                }
                .help("Until when it can be used")
            }
            Button { subs.sheet = .renew(id) } label: { Text("Renew").frame(maxWidth: .infinity) }
                .buttonStyle(SubWideButtonStyle(role: .soft))
        }
    }

    private var cancel: some View {
        SubGroup {
            Button { subs.sheet = .cancel(id) } label: { SubFact(symbol: "nosign", text: "Cancel…", trailing: details.cancelHost) }.buttonStyle(.plain)
        }
    }

    private var note: some View {
        VStack(alignment: .leading, spacing: 0) {
            SubCaption("Note")
            Text(details.row.sub.note).textSelection(.enabled).fixedSize(horizontal: false, vertical: true)
        }
    }
}

// MARK: Parts

/// A group of rows on the details' card colour.
struct SubGroup<Content: View>: View {
    @Environment(\.themeColors) private var themeColors
    @ViewBuilder let content: Content

    var body: some View {
        VStack(spacing: 0) { content }
            .frame(maxWidth: .infinity)
            .background(themeColors.background ?? Color(nsColor: .windowBackgroundColor), in: RoundedRectangle(cornerRadius: Theme.Subs.groupRadius, style: .continuous))
    }
}

struct SubFact: View {
    let symbol: String
    let text: String
    var trailing: String? = nil
    var strong = false
    var chevron = false
    var faint = false

    var body: some View {
        HStack(spacing: Theme.Subs.factGap) {
            Image(systemName: symbol).font(.system(size: Theme.Subs.factIcon)).foregroundStyle(Palette.secondaryText).frame(width: Theme.Subs.factIcon + Theme.Space.xs)
            Text(text).fontWeight(strong ? .semibold : .medium).foregroundStyle(faint ? AnyShapeStyle(Palette.secondaryText) : AnyShapeStyle(.primary)).lineLimit(1)
            Spacer(minLength: 0)
            if let trailing { Text(trailing).font(.callout.monospacedDigit()).foregroundStyle(Palette.secondaryText).lineLimit(1) }
            if chevron { SubChevron() }
        }
        .padding(.horizontal, Theme.Space.m)
        .frame(height: Theme.Subs.factHeight)
        .contentShape(Rectangle())
    }
}

struct SubChevron: View {
    var body: some View { Image(systemName: "chevron.right").font(.system(size: Theme.Subs.chevron, weight: .semibold)).foregroundStyle(Palette.faint) }
}

/// A fact that opens its editor.
struct SubFactPopover<Editor: View>: View {
    let symbol: String
    let text: String
    var trailing: String? = nil
    var strong = false
    var chevron = false
    var faint = false
    @ViewBuilder let editor: (@escaping () -> Void) -> Editor
    @State private var open = false

    var body: some View {
        Button { open = true } label: { SubFact(symbol: symbol, text: text, trailing: trailing, strong: strong, chevron: chevron, faint: faint) }
            .buttonStyle(.plain)
            .popover(isPresented: $open, arrowEdge: .leading) { editor { open = false } }
    }
}

/// When it reminds: set once for all of them, in Settings.
private struct SubSettingsFact: View {
    @Environment(\.openSettings) private var openSettings
    let text: String

    var body: some View {
        Button {
            UserDefaults.standard.set(SettingsPane.subscriptions.rawValue, forKey: SettingsPane.storageKey)
            openSettings()
        } label: { SubFact(symbol: "bell", text: text) }
            .buttonStyle(.plain)
            .help("Reminders in Settings")
    }
}

/// "Still using it?": how often it asks about this one.
private struct SubAskedFact: View {
    @Environment(SubsModel.self) private var subs
    let details: SubDetails

    var body: some View {
        let sub = details.row.sub
        Menu {
            Toggle("As in Settings", isOn: Binding(get: { sub.askEvery == nil }, set: { _ in set(nil) }))
            Divider()
            ForEach(SubsModel.askMonths, id: \.self) { months in
                Toggle(SubText.shared.asked(months: months), isOn: Binding(get: { sub.askEvery?.int32Value == months }, set: { _ in set(months) }))
            }
        } label: { SubFact(symbol: "questionmark.circle", text: "Still using it?", trailing: details.asked.lowercased()) }
            .menuStyle(.button).buttonStyle(.plain).menuIndicator(.hidden)
    }

    private func set(_ months: Int32?) { subs.edit(details.row.sub.id) { $0.with(askEvery: .some(months)) } }
}

/// When a trial reminds: a number of days before, and a time.
private struct SubTrialReminder: View {
    @Environment(SubsModel.self) private var subs
    let sub: Sub

    var body: some View {
        SubLeadPicker(value: sub.trialRemind ?? subs.prefs.trialRemind) { new in subs.edit(sub.id) { $0.with(trialRemind: .some(new)) } }
            .padding(Theme.Space.l)
    }
}

/// "<days>@HH:mm" as two fields; nil = never, where that can be picked.
struct SubLeadPicker: View {
    let value: String
    /// Nil = there is no "Never".
    var off: Bool? = nil
    let set: (String?) -> Void

    private var parts: (Int, String) {
        let p = value.split(separator: "@")
        return (p.first.flatMap { Int($0) } ?? 1, p.count > 1 ? String(p[1]) : "09:00")
    }

    var body: some View {
        HStack(spacing: Theme.Space.m) {
            Picker("Day", selection: Binding(get: { off == true ? -1 : parts.0 }, set: { set($0 < 0 ? nil : "\($0)@\(parts.1)") })) {
                ForEach(Array(Set([0, 1, 2, 3, 5, 7, 14, parts.0])).sorted(), id: \.self) { Text(SubText.shared.lead(days: Int32($0))).tag($0) }
                if off != nil {
                    Divider()
                    Text("Never").tag(-1)
                }
            }
            .labelsHidden()
            .fixedSize()
            if off != true { TimeField(time: Binding(get: { parts.1 }, set: { set("\(parts.0)@\($0)") })) }
        }
    }
}

/// Late, or its charge failed.
private struct SubOpenCard: View {
    @Environment(SubsModel.self) private var subs
    let details: SubDetails
    let text: String

    var body: some View {
        let row = details.row
        VStack(alignment: .leading, spacing: Theme.Subs.factGap) {
            Text(text).fontWeight(.semibold).foregroundStyle(Palette.overdue)
            HStack(spacing: Theme.Space.s) {
                Button { if let due = row.due?.int32Value { subs.pay(row.sub.id, due) } } label: { Text("Paid").frame(maxWidth: .infinity) }
                    .buttonStyle(SubWideButtonStyle(role: .primary))
                if row.need == .failed {
                    Button { if let due = row.due?.int32Value { subs.skip(row.sub.id, due) } } label: { Text("Skip").frame(maxWidth: .infinity) }
                        .buttonStyle(SubWideButtonStyle())
                }
            }
        }
        .padding(Theme.Space.m)
        .background(Palette.lateWash, in: RoundedRectangle(cornerRadius: Theme.Subs.groupRadius, style: .continuous))
    }
}

/// A trial: how much of it is left, and the answer.
private struct SubTrialCard: View {
    @Environment(SubsModel.self) private var subs
    @Environment(\.themeColors) private var themeColors
    let row: SubRow
    let trial: SubTrial

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Subs.factGap) {
            HStack {
                Text(trial.title).fontWeight(.semibold)
                Spacer(minLength: 0)
                Text(trial.left).font(.callout.monospacedDigit()).foregroundStyle(Palette.secondaryText)
            }
            GeometryReader { g in
                ZStack(alignment: .leading) {
                    Capsule().fill(Palette.track)
                    Capsule().fill(.tint).frame(width: max(Theme.Subs.trialBar, g.size.width * trial.part))
                }
            }
            .frame(height: Theme.Subs.trialBar)
            .accessibilityHidden(true)
            if trial.asks {
                HStack(spacing: Theme.Space.s) {
                    Button { subs.keep(row.sub.id) } label: { Text("Keep").frame(maxWidth: .infinity) }.buttonStyle(SubWideButtonStyle(role: .soft))
                    Button { subs.sheet = .cancel(row.sub.id) } label: { Text("Cancel…").frame(maxWidth: .infinity) }.buttonStyle(SubWideButtonStyle())
                }
            }
        }
        .padding(Theme.Space.m)
        .background(themeColors.background ?? Color(nsColor: .windowBackgroundColor), in: RoundedRectangle(cornerRadius: Theme.Subs.groupRadius, style: .continuous))
    }
}

/// The habit buttons' colours over the whole width they are given.
struct SubWideButtonStyle: ButtonStyle {
    var role: HabitButtonStyle.Role = .quiet
    var height = Theme.Subs.mainButton

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: Theme.Habits.buttonRadius, style: .continuous)
        configuration.label
            .font(.body.weight(.semibold))
            .foregroundStyle(role == .primary ? AnyShapeStyle(Palette.onAccent) : role == .soft ? AnyShapeStyle(Palette.railSelectedInk) : AnyShapeStyle(.primary))
            .frame(height: height)
            .background(role == .primary ? AnyShapeStyle(.tint) : role == .soft ? AnyShapeStyle(Palette.railSelected) : AnyShapeStyle(Palette.track), in: shape)
            .contentShape(shape)
            .opacity(configuration.isPressed ? Theme.Opacity.archived : 1)
    }
}

// MARK: People

private struct SubPeople: View {
    @Environment(SubsModel.self) private var subs
    let details: SubDetails
    @State private var adding = false

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            SubCaption(text: details.shared) {
                IconButton(symbol: "plus", help: "Add a person") { adding = true }
                    .popover(isPresented: $adding, arrowEdge: .leading) { SubAddPerson(id: details.row.sub.id) { adding = false } }
            }
            SubGroup { ForEach(details.people, id: \.person.id) { SubPersonLine(row: $0) } }
        }
    }
}

private struct SubPersonLine: View {
    @Environment(SubsModel.self) private var subs
    let row: SubPersonRow
    @State private var editing = false

    var body: some View {
        HStack(spacing: Theme.Subs.factGap) {
            SubTile(iconId: nil, letter: row.letter, tone: row.tone, size: Theme.Subs.personIcon, round: true)
            SubWords(name: row.person.name, line: row.status, amount: row.owed, late: row.owes)
            if row.owes { Button("Paid") { subs.personPaid(row.person) }.buttonStyle(HabitButtonStyle(role: .soft, height: Theme.Subs.smallButton)) }
        }
        .padding(.horizontal, Theme.Space.m)
        .frame(height: Theme.Subs.personHeight)
        .contentShape(Rectangle())
        .onTapGesture { editing = true }
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { editing = true }
        .popover(isPresented: $editing, arrowEdge: .leading) { SubPersonEditor(row: row) { editing = false } }
        .contextMenu {
            Button("Paid", systemImage: "checkmark.circle") { subs.personPaid(row.person) }
            Menu("Paid ahead", systemImage: "calendar") {
                ForEach([1, 3, 6, 12] as [Int32], id: \.self) { m in Button(m == 1 ? "1 month" : "\(m) months") { subs.personPaid(row.person, ahead: m) } }
            }
            Divider()
            Button("Edit…", systemImage: "pencil") { editing = true }
            Button("Remove", systemImage: "trash", role: .destructive) { subs.remove(row.person) }
        }
    }
}

private struct SubAddPerson: View {
    @Environment(SubsModel.self) private var subs
    let id: String
    let done: () -> Void
    @State private var name = ""
    @State private var error: String?

    var body: some View {
        SubNameField(prompt: "Add a name", text: $name, error: $error) {
            subs.addPerson(id, name)
            name = ""
            done()
        }
        .padding(Theme.Space.s)
        .frame(width: Theme.Subs.peopleWidth)
    }
}

private struct SubPersonEditor: View {
    @Environment(SubsModel.self) private var subs
    let row: SubPersonRow
    let done: () -> Void
    @State private var name = ""
    @State private var part = ""
    @State private var until: Int32?
    @State private var invalid = false
    @State private var picking = false

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Space.m) {
            TextField("Name", text: $name).textFieldStyle(.roundedBorder).onSubmit(save)
            Grid(alignment: .leading, horizontalSpacing: Theme.Space.m, verticalSpacing: Theme.Space.s) {
                GridRow {
                    Text("Part").foregroundStyle(Palette.secondaryText)
                    TextField("Equal", text: $part).textFieldStyle(.roundedBorder).onSubmit(save).onChange(of: part) { invalid = false }
                }
                GridRow {
                    Text("Paid to").foregroundStyle(Palette.secondaryText)
                    TokenPopover(text: until.map { subs.day($0) } ?? "No date") { SubDayPicker(day: until ?? subs.today) { until = $0 } }
                }
            }
            if invalid { SubError(text: "An amount like \(subs.sampleAmount)") }
            HStack {
                Button("Remove", role: .destructive) { subs.remove(row.person); done() }
                Spacer()
                Button("Save", action: save).keyboardShortcut(.defaultAction)
            }
        }
        .padding(Theme.Space.l)
        .frame(width: Theme.Subs.peopleWidth)
        .onAppear {
            name = row.person.name
            part = subs.typed(row.person.part)
            until = row.person.paidUntil?.int32Value
        }
    }

    private func save() {
        let amount = subs.amount(part, was: row.person.part)
        if amount == nil, !part.trimmingCharacters(in: .whitespaces).isEmpty { invalid = true; return }
        if subs.update(row.person, name: name, part: amount, paidUntil: until) { done() }
    }
}

// MARK: Price

private struct AddPrice: View {
    let id: String
    var body: some View { SubGroup { SubFactPopover(symbol: "tag", text: "Add a price") { close in SubPriceEditor(id: id, now: nil, done: close) } } }
}

/// The price from the next date on.
private struct SubPriceEditor: View {
    @Environment(SubsModel.self) private var subs
    let id: String
    let now: KotlinLong?
    let done: () -> Void

    var body: some View {
        SubAmountField(title: "Price", text: subs.typed(now)) { text in
            let amount = subs.amount(text, was: now)
            if amount == nil, !text.trimmingCharacters(in: .whitespaces).isEmpty { return false }
            subs.setPrice(id, amount)
            done()
            return true
        }
    }
}

/// What it has cost: one line that goes up a step for each new price.
private struct SubPrices: View {
    @Environment(SubsModel.self) private var subs
    let details: SubDetails
    @State private var editing = false

    var body: some View {
        let prices = Array(details.prices.suffix(Theme.Subs.stepsShown))
        VStack(alignment: .leading, spacing: 0) {
            SubCaption(text: "Price") {
                if let part = details.row.partText { Text("my part \(part)").font(.callout.monospacedDigit()).foregroundStyle(Palette.secondaryText) }
            }
            Button { editing = true } label: {
                VStack(alignment: .leading, spacing: Theme.Space.xs) {
                    if prices.count > 1 {
                        ZStack {
                            SubSteps(values: prices.map(\.amount), last: false).stroke(Palette.faint, lineWidth: Theme.Subs.stepsLine)
                            SubSteps(values: prices.map(\.amount), last: true).stroke(.tint, lineWidth: Theme.Subs.stepsLine)
                        }
                        .frame(height: Theme.Subs.stepsHeight)
                        .accessibilityHidden(true)
                    }
                    HStack(alignment: .top, spacing: 0) {
                        ForEach(Array(prices.enumerated()), id: \.offset) { i, price in
                            VStack(alignment: .leading, spacing: 0) {
                                Text(price.text).fontWeight(.medium).foregroundStyle(i == prices.count - 1 ? AnyShapeStyle(.primary) : AnyShapeStyle(Palette.secondaryText))
                                Text(price.since).foregroundStyle(Palette.secondaryText)
                            }
                            .font(.callout.monospacedDigit())
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .allowsHitTesting(details.row.sub.cancelledOn == nil)
            .help("Another price")
            .popover(isPresented: $editing, arrowEdge: .leading) { SubPriceEditor(id: details.row.sub.id, now: details.row.plan?.amount) { editing = false } }
        }
    }
}

/// The steps of a price: a flat line for each, as high as it is dear.
struct SubSteps: Shape {
    let values: [Int64]
    /// Only the last step.
    let last: Bool

    func path(in rect: CGRect) -> Path {
        var path = Path()
        guard let low = values.min(), let high = values.max() else { return path }
        let width = rect.width / CGFloat(values.count)
        // Whole points: the line is 2 pt.
        func y(_ v: Int64) -> CGFloat { (rect.maxY - Theme.Space.xs - (high == low ? 0 : CGFloat(Double(v - low) / Double(high - low)) * Theme.Subs.stepsRise)).rounded() }
        if last {
            path.move(to: CGPoint(x: rect.minX + width * CGFloat(values.count - 1), y: y(values[values.count - 1])))
            path.addLine(to: CGPoint(x: rect.maxX, y: y(values[values.count - 1])))
            return path
        }
        path.move(to: CGPoint(x: rect.minX, y: y(values[0])))
        for (i, v) in values.enumerated() {
            path.addLine(to: CGPoint(x: rect.minX + width * CGFloat(i), y: y(v)))
            path.addLine(to: CGPoint(x: rect.minX + width * CGFloat(i + 1), y: y(v)))
        }
        return path
    }
}

// MARK: Payments

private struct SubPayments: View {
    @Environment(SubsModel.self) private var subs
    let details: SubDetails

    var body: some View {
        let all = subs.showsAllPayments || details.payments.count <= Theme.Subs.payments
        VStack(alignment: .leading, spacing: 0) {
            SubCaption(text: "Payments") {
                if details.payments.count > Theme.Subs.payments {
                    Button(all ? "Last \(Theme.Subs.payments)" : "All \(details.payments.count)") { withMotion { subs.showsAllPayments.toggle() } }
                        .buttonStyle(.plain)
                        .font(.callout.weight(.semibold))
                        .foregroundStyle(Palette.railSelectedInk)
                }
            }
            SubGroup {
                LazyVStack(spacing: 0) {
                    ForEach(all ? details.payments : Array(details.payments.prefix(Theme.Subs.payments)), id: \.due) { SubPaymentLine(id: details.row.sub.id, payment: $0) }
                }
            }
        }
    }
}

extension SubPaymentRow {
    var mark: SubMark.Kind {
        switch state {
        case .paid: .paid
        case .failed: .failed
        case .skipped: .skipped
        case .late: .late
        case .due, .coming: .ring
        }
    }
}

struct SubPaymentLine: View {
    @Environment(SubsModel.self) private var subs
    let id: String
    let payment: SubPaymentRow

    var body: some View {
        HStack(spacing: Theme.Subs.factGap) {
            SubSignButton(id: id, due: payment.due, kind: payment.mark, size: Theme.Subs.paymentMark)
            Button { subs.sheet = .payment(id, payment.due, .amount) } label: {
                HStack(spacing: Theme.Subs.factGap) {
                    Text(payment.day).fontWeight(.medium).foregroundStyle(payment.state == .failed || payment.state == .late ? AnyShapeStyle(Palette.overdue) : AnyShapeStyle(.primary))
                    Spacer(minLength: 0)
                    if let amount = payment.amountText { Text(amount).font(.callout.monospacedDigit()).foregroundStyle(Palette.secondaryText) }
                    SubChevron()
                }
                .frame(maxHeight: .infinity)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help(payment.line)
        }
        .padding(.horizontal, Theme.Space.m)
        .frame(height: Theme.Subs.paymentHeight)
        .contextMenu { SubPaymentMenu(id: id, due: payment.due, kind: payment.mark) }
    }
}
