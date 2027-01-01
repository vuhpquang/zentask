import SwiftUI
@preconcurrency import ZenTaskShared

/// Settings → Subscriptions: when renewals remind and where they show. Synced, except "Notify on this device".
struct SubscriptionSettings: View {
    @Environment(SubsModel.self) private var subs
    @Environment(TasksModel.self) private var tasks
    @AppStorage(SubsModel.notifyKey) private var notifies = true
    @State private var picking = false
    @State private var change: (SubCurrency, CurrencyChange)?

    private static let off = SubPrefs.companion.OFF
    private static let ordinal: NumberFormatter = {
        let f = NumberFormatter()
        f.numberStyle = .ordinal
        f.locale = Locale(identifier: "en")
        return f
    }()

    var body: some View {
        let p = subs.prefs
        Form {
            Section { Toggle("Notify on this device", isOn: $notifies).onChange(of: notifies) { tasks.planReminders() } }
            Section {
                Picker("Renewals", selection: bind(p.renewalDays) { $0.with(renewalDays: $1) }) { leads([0, 1, 2, 3, 5, 7], p.renewalDays) }
                Picker("Yearly renewals", selection: bind(p.renewalDaysYearly) { $0.with(renewalDaysYearly: $1) }) { leads([0, 1, 3, 7, 14, 30], p.renewalDaysYearly) }
                time("Time", p.renewalMinutes) { $0.with(renewalMinutes: $1) }
                Picker("By hand", selection: bind(p.dailyUntilPaid) { $0.with(dailyUntilPaid: $1) }) {
                    Text("Every day until paid").tag(true)
                    Text("On the day").tag(false)
                }
                LabeledContent("Free trials") {
                    HStack(spacing: Theme.Space.m) {
                        SubLeadPicker(value: p.trialRemind, off: !p.trials) { new in subs.set(subs.prefs.with(trials: new != nil, trialRemind: new)) }
                    }
                }
                Picker("Still using it?", selection: bind(p.askEvery) { $0.with(askEvery: $1) }) {
                    ForEach(Array(Set(SubsModel.askMonths + [p.askEvery])).sorted { ($0 == 0 ? 99 : $0) < ($1 == 0 ? 99 : $1) }, id: \.self) { Text(SubText.shared.asked(months: $0)).tag($0) }
                }
                Picker("Cards", selection: bind(p.cards) { $0.with(cards: $1) }) {
                    Text("30 days before they expire").tag(true)
                    Text("Never").tag(false)
                }
                LabeledContent("Month summary") {
                    HStack(spacing: Theme.Space.m) {
                        Picker("Day", selection: bind(p.summary ? p.summaryDay : 0) { $1 == 0 ? $0.with(summary: false) : $0.with(summary: true, summaryDay: $1) }) {
                            ForEach(1...28 as ClosedRange<Int32>, id: \.self) { Text("On the \(Self.ordinal.string(from: NSNumber(value: $0)) ?? "\($0)")").tag($0) }
                            Divider()
                            Text("Never").tag(Int32(0))
                        }
                        .labelsHidden()
                        .fixedSize()
                        if p.summary { TimeField(time: Binding(get: { Self.clock(p.summaryMinutes) }, set: { subs.set(subs.prefs.with(summaryMinutes: Self.minutes($0))) })) }
                    }
                }
            }
            Section {
                Toggle("Show on Today", isOn: bind(p.today) { $0.with(today: $1) })
                Toggle("Show in Calendar", isOn: bind(p.calendar) { $0.with(calendar: $1) })
            }
            Section {
                LabeledContent("Currency") {
                    Button { picking = true } label: {
                        HStack(spacing: Theme.Habits.coinGap) {
                            Text(subs.currency?.title ?? "Pick one")
                            Image(systemName: "chevron.up.chevron.down").font(.caption)
                        }
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(Palette.secondaryText)
                    .popover(isPresented: $picking, arrowEdge: .bottom) {
                        SubCurrencyPicker(selected: subs.currency?.code) { currency in
                            picking = false
                            guard currency.code != subs.currency?.code else { return }
                            if let ask = subs.confirmCurrency(currency.code) { change = (currency, ask) } else { subs.setCurrency(currency.code) }
                        }
                    }
                }
            }
        }
        .formStyle(.grouped)
        .alert(change?.1.title ?? "", isPresented: Binding(get: { change != nil }, set: { if !$0 { change = nil } })) {
            Button("Cancel", role: .cancel) {}
            Button("Change") { if let code = change?.0.code { subs.setCurrency(code) } }
        } message: { Text(change?.1.text ?? "") }
        .onAppear { subs.start(); subs.setVisible(true) }
        .onDisappear { subs.setVisible(false) }
    }

    @ViewBuilder
    private func leads(_ days: [Int32], _ now: Int32) -> some View {
        ForEach(Array(Set(days + (now == Self.off ? [] : [now]))).sorted(), id: \.self) { Text(SubText.shared.lead(days: $0)).tag($0) }
        Text("Never").tag(Self.off)
    }

    private func bind<V>(_ value: V, _ change: @escaping (SubPrefs, V) -> SubPrefs) -> Binding<V> {
        Binding(get: { value }, set: { subs.set(change(subs.prefs, $0)) })
    }

    private func time(_ title: String, _ minutes: Int32, _ change: @escaping (SubPrefs, Int32) -> SubPrefs) -> some View {
        LabeledContent(title) { TimeField(time: Binding(get: { Self.clock(minutes) }, set: { subs.set(change(subs.prefs, Self.minutes($0))) })) }
    }

    private static func clock(_ minutes: Int32) -> String { String(format: "%02d:%02d", minutes / 60, minutes % 60) }
    private static func minutes(_ clock: String) -> Int32 {
        let p = clock.split(separator: ":").compactMap { Int32($0) }
        return p.count == 2 ? p[0] * 60 + p[1] : 9 * 60
    }
}

/// The currencies of the first opening, in a popover.
private struct SubCurrencyPicker: View {
    @Environment(SubsModel.self) private var subs
    let selected: String?
    let pick: (SubCurrency) -> Void
    @State private var search = ""

    var body: some View {
        VStack(spacing: Theme.Space.m) {
            SubSearchField(text: $search)
            ScrollView {
                VStack(spacing: 0) { ForEach(subs.currencies(search), id: \.code) { c in SubCurrencyRow(currency: c, selected: c.code == selected) { pick(c) } } }
                    .clipShape(RoundedRectangle(cornerRadius: Theme.Subs.groupRadius, style: .continuous))
            }
            .frame(height: Theme.Subs.rowHeight * CGFloat(Theme.Subs.pickRows))
        }
        .padding(Theme.Space.l)
        .frame(width: Theme.Subs.pickWidth)
    }
}

extension SubPrefs {
    func with(renewalDays: Int32? = nil, renewalDaysYearly: Int32? = nil, renewalMinutes: Int32? = nil, dailyUntilPaid: Bool? = nil, trials: Bool? = nil, trialRemind: String? = nil,
              askEvery: Int32? = nil, cards: Bool? = nil, summary: Bool? = nil, summaryDay: Int32? = nil, summaryMinutes: Int32? = nil, today: Bool? = nil, calendar: Bool? = nil) -> SubPrefs {
        doCopy(renewalDays: renewalDays ?? self.renewalDays, renewalDaysYearly: renewalDaysYearly ?? self.renewalDaysYearly, renewalMinutes: renewalMinutes ?? self.renewalMinutes,
               dailyUntilPaid: dailyUntilPaid ?? self.dailyUntilPaid, trials: trials ?? self.trials, trialRemind: trialRemind ?? self.trialRemind, askEvery: askEvery ?? self.askEvery,
               cards: cards ?? self.cards, summary: summary ?? self.summary, summaryDay: summaryDay ?? self.summaryDay, summaryMinutes: summaryMinutes ?? self.summaryMinutes,
               today: today ?? self.today, calendar: calendar ?? self.calendar)
    }
}
