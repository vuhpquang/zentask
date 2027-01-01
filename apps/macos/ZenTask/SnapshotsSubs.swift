import SwiftUI
@preconcurrency import ZenTaskShared

/// Made-up subscriptions for the Subscriptions snapshots and the tests: those of the approved canvas, where today is a Thursday the 14th.
@MainActor
final class SubSamples {
    /// The day it is for the core; moved back while the past is written.
    final class Clock: @unchecked Sendable { var now: Date; init(_ now: Date) { self.now = now } }

    let core: ZenTaskCore
    let center: SubCenter
    let clock: Clock
    let today: Date
    private(set) var ids: [String: String] = [:]

    /// [today] nil = the real day, for the screens that only know that one (Today, the calendar, the widget).
    init(core: ZenTaskCore, today: Date? = nil, currency: String? = "VND") {
        self.core = core
        let clock = Clock(today ?? .now)
        self.clock = clock
        self.today = clock.now
        center = SubCenter(store: core.store, clock: { @Sendable in KotlinInstant.companion.fromEpochMilliseconds(epochMilliseconds: Int64(clock.now.timeIntervalSince1970 * 1000)) },
                           zone: { @Sendable in Kotlinx_datetimeTimeZone.companion.currentSystemDefault() })
        if let currency { try? center.setCurrency(code: currency) }
    }

    static let canvasDay = Calendar.current.date(from: DateComponents(year: 2027, month: 1, day: 14, hour: 9, minute: 41))!

    private func day(_ days: Int, months: Int = 0) -> Date {
        let cal = Calendar.current
        return cal.date(byAdding: .month, value: months, to: cal.date(byAdding: .day, value: days, to: today)!)!
    }
    private func stamp(_ date: Date) -> Int32 { Int32(DayStamp.of(date)) }

    /// [days] from today to its next date, first paid [months] ago.
    @discardableResult
    func add(_ name: String, _ amount: Int64?, in days: Int, since months: Int, every: Int32 = 1, unit: String = "month", hand: Bool = false, card: PayCard? = nil, people: [String] = []) -> String {
        let first = day(days, months: -months)
        clock.now = first.addingTimeInterval(-86_400)
        defer { clock.now = today }
        let plan = SubPlan(amount: amount.map { KotlinLong(value: $0 * 1000) }, every: every, unit: unit, day: Int32(Calendar.current.component(.day, from: day(days))), pays: hand ? "hand" : "auto", counts: "due")
        let id = try! center.actions.create(draft: SubDraft(name: name, plan: plan, from: stamp(first), trialEnds: nil, cardId: card?.id, iconId: nil, tone: nil, note: "", cancelUrl: nil, people: people)).id
        ids[name] = id
        clock.now = today
        if hand { for m in stride(from: months, to: 0, by: -1) where day(days, months: -m) < today { _ = try? center.actions.correct(id: id, due: stamp(day(days, months: -m)), paidOn: stamp(day(days, months: -m)), amount: nil, cardId: nil) } }
        return id
    }

    private func price(_ name: String, _ amount: Int64, months: Int) {
        clock.now = day(-1, months: -months)
        defer { clock.now = today }
        try! center.actions.setPrice(id: ids[name]!, amount: KotlinLong(value: amount * 1000), from: nil)
    }

    func fill() -> SubSamples {
        let a = center.actions
        let visa = try! a.addCard(name: "Visa gold", tone: "gold", expires: KotlinInt(int: stamp(today) / 100))
        let bank = try! a.addCard(name: "Bank account", tone: "blue", expires: nil)
        let hand = 7
        add("Internet", 275_000, in: -2, since: hand, hand: true, card: bank)
        add("Figma", 390_000, in: -1, since: 8, card: bank)
        try! _ = a.failed(id: ids["Figma"]!, due: stamp(day(-1)))
        add("Duolingo", 89_000, in: 3, since: 4)
        add("Netflix", 180_000, in: 0, since: 34, card: visa, people: ["Minh", "Lan", "Hùng"])
        price("Netflix", 220_000, months: 15)
        price("Netflix", 260_000, months: 0)
        add("iCloud+ 2 TB", 249_000, in: 4, since: 14, card: visa)
        add("Mobile plan", nil, in: 5, since: hand, hand: true, card: bank)
        add("Gym", 450_000, in: 6, since: 3, hand: true)
        add("Claude", 520_000, in: 8, since: 6, card: visa)
        add("Spotify", 59_000, in: 11, since: 20, card: visa)
        add("YouTube Premium", 149_000, in: 14, since: 9, card: visa)
        add("Library card", nil, in: 37, since: 0, unit: "year", hand: true)
        add("JetBrains", 4_400_000, in: 54, since: 12, unit: "year")
        add("Office 365", 1_499_000, in: 157, since: 12, unit: "year")
        add("Canva Pro", 150_000, in: 19, since: 5)
        add("Medium", 110_000, in: -37, since: 6)
        try! a.cancel(id: ids["Canva Pro"]!, until: KotlinInt(int: stamp(day(19))))
        clock.now = day(-45)
        try! a.cancel(id: ids["Medium"]!, until: KotlinInt(int: stamp(day(-37))))
        clock.now = day(-9)
        ids["Notion"] = try! a.create(draft: SubDraft(name: "Notion", plan: SubPlan(amount: 260_000_000, every: 1, unit: "month", day: 0, pays: "auto", counts: "due"), from: stamp(day(2)),
                                                      trialEnds: KotlinInt(int: stamp(day(2))), cardId: nil, iconId: nil, tone: nil, note: "", cancelUrl: nil, people: [])).id
        clock.now = today
        let board = center.details(id: ids["Netflix"]!)!
        for (name, until) in [("Minh", day(0)), ("Lan", day(0, months: -2)), ("Hùng", day(0, months: 3))] {
            let p = board.people.first { $0.person.name == name }!.person
            try! a.updatePerson(original: p, name: name, part: nil, paidUntil: KotlinInt(int: stamp(until)))
        }
        return self
    }

    /// Two hundred, for how it scrolls.
    func fillMany() -> SubSamples {
        for i in 0..<200 { add("Service \(i + 1)", Int64(20_000 + i * 1_000), in: i % 60, since: 1 + i % 20, hand: i % 4 == 0) }
        return self
    }

    func model() -> SubsModel { SubsModel(core: core, center: center) }
}

/// The Subscriptions screens, at the sizes of the canvas' boards.
@MainActor
enum SubShots {
    static let window = CGSize(width: 1240, height: 860)

    static func render(wanted: (String) -> Bool, wait: (@escaping @MainActor () async -> Void) -> Void, shot: (AnyView, CGSize?, String) -> Void) {
        let defaults = UserDefaults.standard
        let kept = ["subs.selected", "subs.cancelledOpen", "subs.allPayments", SubsModel.draftKey].map { ($0, defaults.object(forKey: $0)) }
        defer { for (key, value) in kept { defaults.set(value, forKey: key) } }
        for (key, _) in kept { defaults.removeObject(forKey: key) }

        func stage(_ samples: SubSamples) -> (SubsModel, (AnyView) -> AnyView, AppModel, TasksModel) {
            let app = AppModel(core: samples.core, keychain: Keychain(service: "com.vuhpquang.zentask.snapshot", directory: FileManager.default.temporaryDirectory.appendingPathComponent("zt-snapshot-secrets")))
            app.previewSignedIn()
            let tasks = TasksModel(core: samples.core)
            let subs = samples.model()
            wait { await subs.reload() }
            return (subs, { AnyView($0.environment(app).environment(tasks).environment(subs).environment(CalendarModel(core: samples.core))) }, app, tasks)
        }
        func page(_ subs: SubsModel) -> AnyView { AnyView(HStack(spacing: 0) { AppRail(tab: .constant(.subs)); Divider(); SubsView() }) }
        func fresh() -> ZenTaskCore { ZenTaskCore.companion.open(dbPath: nil) }

        let samples = SubSamples(core: fresh(), today: SubSamples.canvasDay).fill()
        let (subs, env, _, _) = stage(samples)
        let id = samples.ids
        for (name, key) in [("subs", "Netflix"), ("subs-plan", "Mobile plan"), ("subs-late", "Internet"), ("subs-failed", "Figma"), ("subs-trial", "Notion")] {
            subs.selection = id[key]
            shot(env(page(subs)), window, name)
        }
        subs.showsCancelled = true
        subs.selection = id["Canva Pro"]
        shot(env(page(subs)), CGSize(width: 1240, height: 1100), "subs-cancelled")
        subs.showsCancelled = false
        subs.selection = id["Netflix"]
        shot(env(page(subs)), CGSize(width: 1100, height: 720), "subs-small")

        for (name, line) in [("line", "Netflix ngày 14 hằng tháng 260k"), ("hand", "Mobile plan on the 19th by hand"), ("trial", "Spotify free until 20/1 then 59k"), ("foreign", "Claude $20 monthly on the 3rd"), ("empty", "")] {
            shot(env(AnyView(SubComposer(text: line))), nil, "subs-add-\(name)")
        }
        defaults.removeObject(forKey: SubsModel.draftKey)
        shot(env(AnyView(SubAmountField(title: subs.read("Claude $20")?.foreignQuestion ?? "", text: "") { _ in true }.background(.background))), nil, "subs-add-question")
        shot(env(AnyView(SubPaymentDialog(subs: subs, id: id["Figma"]!, due: 20270113, part: .amount))), nil, "subs-payment")
        shot(env(AnyView(SubPaymentDialog(subs: subs, id: id["Netflix"]!, due: 20261214, part: .amount))), nil, "subs-payment-paid")
        shot(env(AnyView(SubCancelDialog(id: id["Duolingo"]!))), nil, "subs-cancel")
        shot(env(AnyView(SubEditor(subs: subs, id: id["Gym"]!, renewing: false))), nil, "subs-edit")
        shot(env(AnyView(SubEditor(subs: subs, id: id["Canva Pro"]!, renewing: true))), nil, "subs-renew")
        shot(env(AnyView(SubCardsSheet())), nil, "subs-cards")
        shot(env(AnyView(SubCardPicker(selected: subs.cards.first?.id, edits: true) { _ in }.background(.background))), nil, "subs-pick-card")
        defaults.set(SettingsPane.subscriptions.rawValue, forKey: SettingsPane.storageKey)
        shot(env(AnyView(SettingsView())), CGSize(width: Theme.Size.settingsSidebar + Theme.Size.settingsWidth, height: Theme.Size.settingsHeight), "subs-settings")
        defaults.removeObject(forKey: SettingsPane.storageKey)

        if wanted("subs-renewed") {
            let samples = SubSamples(core: fresh(), today: SubSamples.canvasDay).fill()
            let (subs, env, _, tasks) = stage(samples)
            subs.note = { [weak tasks] text, undo in tasks?.show(text, undo: undo) }
            let id = samples.ids["Canva Pro"]!
            subs.selection = id
            if let fields = subs.fields(id) { _ = subs.renew(id, from: 20270202, plan: fields.plan) }
            wait { await subs.reload() }
            shot(env(page(subs)), window, "subs-renewed")
            if let note = tasks.note { tasks.undoNote(note.id) }
            subs.showsCancelled = true
            wait { await subs.reload() }
            shot(env(page(subs)), CGSize(width: 1240, height: 1100), "subs-renewed-undone")
            subs.showsCancelled = false
        }

        days(stage: stage, wait: wait, shot: shot)

        let (first, firstEnv, _, _) = stage(SubSamples(core: fresh(), today: SubSamples.canvasDay, currency: nil))
        shot(firstEnv(page(first)), window, "subs-first")
        let (empty, emptyEnv, _, _) = stage(SubSamples(core: fresh(), today: SubSamples.canvasDay))
        shot(emptyEnv(page(empty)), window, "subs-empty")
        if wanted("subs-many") {
            let (many, manyEnv, _, _) = stage(SubSamples(core: fresh(), today: SubSamples.canvasDay).fillMany())
            shot(manyEnv(page(many)), window, "subs-many")
        }
    }

    /// Today and the calendar know only the real day, so these are about that one.
    private static func days(stage: (SubSamples) -> (SubsModel, (AnyView) -> AnyView, AppModel, TasksModel), wait: (@escaping @MainActor () async -> Void) -> Void, shot: (AnyView, CGSize?, String) -> Void) {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let samples = SubSamples(core: core).fill()
        let midnight = Calendar.current.startOfDay(for: .now)
        func ms(_ hours: Double) -> KotlinLong { KotlinLong(value: Int64(midnight.addingTimeInterval(hours * 3_600).timeIntervalSince1970 * 1000)) }
        for (title, at, priority) in [("Pick up the framed photos", 11.5, 3), ("Book the train to Đà Lạt", nil, 5), ("Repot the monstera", nil, 0), ("Order film for the camera", nil, 1)] as [(String, Double?, Int32)] {
            _ = core.actions.create(title: title, filter: nil, projectId: nil, priority: KotlinInt(int: priority), tags: [], due: ms(at ?? 0), allDay: at == nil)
        }
        let (subs, env, _, tasks) = stage(samples)
        wait { await tasks.reload() }
        let today = AnyView(HStack(spacing: 0) { AppRail(tab: .constant(.today)); Divider(); TodayView() })
        shot(env(today), window, "subs-today")
        subs.todaySelection = samples.ids["Internet"]
        shot(env(today), window, "subs-today-details")
        subs.todaySelection = nil
        shot(env(AnyView(SearchOverlay(open: { _, _ in }, openArea: { _ in }, close: {}, starts: "fi"))), CGSize(width: 600, height: 340), "subs-search")
        let cal = CalendarModel(core: core)
        for mode in [CalendarModel.Mode.week, .month] {
            cal.mode = mode
            wait { await cal.reload() }
            shot(env(AnyView(HStack(spacing: 0) { AppRail(tab: .constant(.calendar)); Divider(); CalendarView() }.environment(cal))), window, "subs-calendar-\(mode.rawValue.lowercased())")
        }
        let entries = cal.days.flatMap(\.allDay).compactMap(\.sub)
        for (name, day) in [("late", entries.first { $0.state == .late }), ("failed", entries.first { $0.state == .failed }), ("coming", entries.first { $0.state == .coming && !$0.byHand })] {
            if let day { shot(env(AnyView(SubDayCard(day: day).background(.background))), nil, "subs-day-\(name)") }
        }
        shot(env(AnyView(CalendarViewOptionsSheet().environment(cal))), CGSize(width: 520, height: 760), "subs-calendar-options")
    }
}
