import SwiftUI
import XCTest
@testable import ZenTask
@preconcurrency import ZenTaskShared

/// Subscriptions on the Mac over an in-memory core with a day of its own. The rules themselves are tested in `shared`.
@MainActor
final class SubsModelTests: XCTestCase {
    private var samples: SubSamples!
    private var subs: SubsModel!
    private var notes: [(text: String, undo: (() -> Void)?)] = []
    private let keys = ["subs.selected", "subs.cancelledOpen", "subs.allPayments", SubsModel.draftKey]

    override func setUp() async throws {
        keys.forEach { UserDefaults.standard.removeObject(forKey: $0) }
        samples = SubSamples(core: ZenTaskCore.companion.open(dbPath: nil), today: SubSamples.canvasDay).fill()
        subs = samples.model()
        notes = []
        subs.note = { [weak self] text, undo in self?.notes.append((text, undo)) }
        await subs.reload()
    }

    override func tearDown() async throws { keys.forEach { UserDefaults.standard.removeObject(forKey: $0) } }

    private func id(_ name: String) -> String { samples.ids[name]! }
    private func row(_ name: String) throws -> SubRow { try XCTUnwrap(subs.row(id(name))) }
    private func undo() async throws { try XCTUnwrap(notes.last?.undo)(); await subs.reload() }

    func testThePageHasItsGroups() throws {
        let board = try XCTUnwrap(subs.board)
        XCTAssertEqual(board.needs.map(\.sub.name), ["Internet", "Figma", "Notion", "Duolingo"])
        XCTAssertEqual(board.cards.count, 1)
        XCTAssertEqual(board.soon.map(\.sub.name), ["Netflix", "iCloud+ 2 TB", "Mobile plan", "Gym"])
        XCTAssertEqual(board.cancelled.count, 2)
        XCTAssertFalse(subs.shown.contains { $0.sub.name == "Canva Pro" }, "the cancelled ones are folded")
        subs.showsCancelled = true
        XCTAssertTrue(subs.shown.contains { $0.sub.name == "Canva Pro" })
    }

    func testPaidCanBeUndone() async throws {
        XCTAssertEqual(try row("Internet").need, .late)
        let due = try XCTUnwrap(row("Internet").due).int32Value
        subs.pay(id("Internet"), due)
        await subs.reload()
        XCTAssertNil(try row("Internet").need)
        XCTAssertEqual(notes.last?.text, "Internet paid")
        try await undo()
        XCTAssertEqual(try row("Internet").need, .late)
    }

    func testSpaceAnswersWhatTheRowAsks() async throws {
        XCTAssertTrue(subs.yes(try row("Duolingo")), "still using it: keep")
        XCTAssertTrue(subs.yes(try row("Notion")), "a trial: keep")
        XCTAssertTrue(subs.yes(try row("Gym")), "by hand: paid ahead")
        XCTAssertFalse(subs.yes(try row("Spotify")), "it pays itself")
        await subs.reload()
        XCTAssertNil(try row("Duolingo").need)
        XCTAssertNil(try row("Notion").need)
        XCTAssertEqual(notes.map(\.text), ["Duolingo kept", "Notion kept", "Gym paid"])
    }

    func testCancellingCanBeUndone() async throws {
        subs.cancel(id("Spotify"), until: 20270125)
        await subs.reload()
        XCTAssertEqual(subs.board?.cancelled.count, 3)
        try await undo()
        XCTAssertEqual(subs.board?.cancelled.count, 2)
        XCTAssertFalse(subs.yes(try row("Canva Pro")), "a cancelled one has nothing to say yes to")
    }

    func testRenewingCanBeUndone() async throws {
        let before = try row("Medium")
        let plan = try XCTUnwrap(subs.fields(id("Medium"))).plan
        XCTAssertNotNil(subs.renew(id("Medium"), from: 20270101, plan: plan), "not in the past")
        XCTAssertTrue(notes.isEmpty, "nothing was renewed")
        XCTAssertNil(subs.renew(id("Medium"), from: 20270120, plan: plan.with(amount: .some(120_000_000))))
        await subs.reload()
        XCTAssertEqual(try row("Medium").due?.int32Value, 20270120)
        XCTAssertEqual(notes.last?.text, "Medium renewed")
        try await undo()
        let after = try row("Medium")
        XCTAssertEqual(after.line, before.line)
        XCTAssertEqual(after.amount, before.amount)
        XCTAssertEqual(after.sub.cancelledOn, before.sub.cancelledOn)
        XCTAssertEqual(after.sub.usableUntil, before.sub.usableUntil)
        XCTAssertEqual(subs.board?.cancelled.count, 2)
    }

    func testTheFirstCurrencyLeavesOneThatIsThere() async throws {
        subs.pickCurrency("USD")
        XCTAssertEqual(samples.center.currency(), "USD", "not synced yet: still the first pick")
        samples.core.store.markSynced(items: samples.core.store.firsts())
        subs.pickCurrency("EUR")
        XCTAssertEqual(samples.center.currency(), "USD", "it is known by now")
        subs.setCurrency("EUR")
        XCTAssertEqual(samples.center.currency(), "EUR")
    }

    func testCorrectingAPayment() async throws {
        let card = try XCTUnwrap(subs.cards.first { $0.name == "Bank account" })
        XCTAssertNil(subs.correct(id("Netflix"), 20261214, paidOn: 20261215, amount: 230_000_000, cardId: card.id))
        await subs.reload()
        let payment = try XCTUnwrap(subs.details(id("Netflix"))?.payments.first { $0.due == 20261214 })
        XCTAssertEqual(payment.amount?.int64Value, 230_000_000)
        XCTAssertEqual(payment.cardId, card.id)
        XCTAssertNotNil(subs.correct(id("Netflix"), 20261214, paidOn: 20270120, amount: nil, cardId: nil), "not paid on a day that hasn't come")
    }

    func testMovingWhatACardPays() async throws {
        let visa = try XCTUnwrap(subs.cards.first { $0.name == "Visa gold" }), bank = try XCTUnwrap(subs.cards.first { $0.name == "Bank account" })
        subs.moveCard(visa, to: bank)
        await subs.reload()
        XCTAssertEqual(notes.last?.text, "5 moved to Bank account")
        XCTAssertEqual(try row("Netflix").sub.cardId, bank.id)
        XCTAssertEqual(subs.board?.cards.count, 0, "nothing left to move")
        try await undo()
        XCTAssertEqual(try row("Netflix").sub.cardId, visa.id)
        XCTAssertEqual(try row("Internet").sub.cardId, bank.id, "what was on the other card stays")
    }

    func testTheEditorSavesAllAtOnce() async throws {
        let fields = try XCTUnwrap(subs.fields(id("Gym")))
        XCTAssertNil(subs.save(fields, sub: fields.sub.with(name: "Gym at work"), plan: fields.plan.with(amount: .some(500_000_000)), next: 20270122))
        await subs.reload()
        let row = try row("Gym")
        XCTAssertEqual(row.sub.name, "Gym at work")
        XCTAssertEqual(row.due?.int32Value, 20270122)
        XCTAssertEqual(row.amount?.int64Value, 500_000_000)
    }

    func testTheOpenOneIsRemembered() async throws {
        XCTAssertEqual(subs.selected?.sub.name, "Internet", "nothing picked: the first")
        subs.move(1)
        XCTAssertEqual(subs.selected?.sub.name, "Figma")
        subs.move(-5)
        XCTAssertEqual(subs.selected?.sub.name, "Internet")
        subs.selection = id("Gym")
        let again = samples.model()
        await again.reload()
        XCTAssertEqual(again.selected?.sub.name, "Gym")
    }

    func testTheDraftReadsALine() throws {
        var state = SubDraftState(text: "Netflix 260k on the 14th every month")
        let draft = try XCTUnwrap(state.draft(subs.read(state.text), today: subs.today))
        XCTAssertEqual(draft.name, "Netflix")
        XCTAssertEqual(draft.plan.amount?.int64Value, 260_000_000)
        XCTAssertEqual(draft.from, 20270114)
        XCTAssertNil(draft.trialEnds)

        // A field that is picked replaces its words in the line.
        state.strip(.amount, subs.read(state.text))
        XCTAssertFalse(state.text.contains("260k"))
        state.amount = 300_000_000
        XCTAssertEqual(state.draft(subs.read(state.text), today: subs.today)?.plan.amount?.int64Value, 300_000_000)

        XCTAssertNil(SubDraftState(text: "").draft(nil, today: subs.today), "no name, nothing to add")
        let trial = SubDraftState(text: "Spotify free until 20/1 then 59k")
        XCTAssertEqual(trial.draft(subs.read(trial.text), today: subs.today)?.trialEnds?.int32Value, 20270120)
    }

    func testTheDraftSurvivesARestart() {
        var state = SubDraftState(text: "Spotify 59k")
        state.people = ["Lan"]
        state.day = 20270120
        state.save()
        XCTAssertEqual(SubDraftState.load(), state)
        SubDraftState().save()
        XCTAssertEqual(SubDraftState.load().text, "")
    }

    func testAnotherCurrencyIsAskedAbout() throws {
        let read = try XCTUnwrap(subs.read("Claude $20 monthly"))
        XCTAssertEqual(read.foreignQuestion, "How much is $20 in ₫?")
        XCTAssertNil(SubDraftState(text: "Claude $20 monthly").draft(read, today: subs.today)?.plan.amount)
        XCTAssertNil(subs.amount("abc"))
        XCTAssertEqual(subs.amount("520k"), 520_000_000)
    }

    func testChangingTheCurrencyAsksFirst() throws {
        let ask = try XCTUnwrap(subs.confirmCurrency("USD"))
        XCTAssertEqual(ask.title, "Change to US dollar?")
        XCTAssertTrue(ask.text.hasPrefix("Amounts keep their numbers."))
        XCTAssertNil(subs.confirmCurrency("VND"), "the one that is there")
    }

    func testSettingsAreKept() async {
        subs.set(subs.prefs.with(renewalDays: 3, trials: false, today: false))
        await subs.reload()
        XCTAssertEqual(subs.prefs.renewalDays, 3)
        XCTAssertFalse(subs.prefs.trials)
        XCTAssertFalse(subs.prefs.today)
        XCTAssertEqual(subs.prefs.renewalDaysYearly, 7, "the others stay")
    }

    // MARK: Notifications

    func testEveryNotificationHasItsButtons() {
        let center = samples.center
        let planned = center.reminders()
        XCTAssertFalse(planned.isEmpty)
        for r in planned where !r.buttons.isEmpty { XCTAssertNotNil(SubNotice.category(r.buttons), "\(r.buttons)") }
        XCTAssertNil(SubNotice.category([]))
        XCTAssertEqual(SubNotice.categories.flatMap(\.actions).map(\.title), ["Paid", "Paid", "Tomorrow", "Keep", "Cancel…"])
    }

    func testAnswersFromANotification() throws {
        let center = samples.center
        XCTAssertEqual(SubNotice.answer("sub.paid", id: id("Internet"), due: 20270112, center: center), .done)
        XCTAssertEqual(center.schedule(id: id("Internet"))?.open().count, 0)
        XCTAssertEqual(SubNotice.answer("sub.paid", id: "deleted", due: 20270112, center: center), .done, "gone since: nothing happens")
        XCTAssertEqual(SubNotice.answer("sub.keep", id: id("Notion"), due: 20270116, center: center), .done)
        XCTAssertNotNil(center.sub(id: id("Notion"))?.keptOn)
        XCTAssertEqual(SubNotice.answer("sub.cancel", id: id("Duolingo"), due: 20270117, center: center), .cancel)
        XCTAssertNil(center.sub(id: id("Duolingo"))?.cancelledOn, "that needs the dialog")
        XCTAssertNil(SubNotice.answer("complete", id: "", due: 0, center: center), "not one of these")

        XCTAssertEqual(SubNotice.answer("sub.tomorrow", id: id("Gym"), due: 20270120, center: center), .done, "every day until paid: tomorrow's is there")
        center.setPrefs(prefs: center.prefs().with(dailyUntilPaid: false))
        XCTAssertEqual(SubNotice.answer("sub.tomorrow", id: id("Gym"), due: 20270120, center: center), .tomorrow)
    }

    func testNotifyingIsUpToThisDevice() async throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        _ = SubSamples(core: core).fill()
        let index = try await core.loadIndex()
        func about(_ on: Bool) -> Int { core.plannedReminders(index: index, limit: 60, subscriptions: on).filter { $0.id.hasPrefix(SubReminders.shared.PREFIX) }.count }
        XCTAssertGreaterThan(about(true), 0)
        XCTAssertEqual(about(false), 0)
        let kept = UserDefaults.standard.object(forKey: SubsModel.notifyKey)
        defer { UserDefaults.standard.set(kept, forKey: SubsModel.notifyKey) }
        UserDefaults.standard.removeObject(forKey: SubsModel.notifyKey)
        XCTAssertTrue(SubsModel.notifies, "on until it is turned off here")
        UserDefaults.standard.set(false, forKey: SubsModel.notifyKey)
        XCTAssertFalse(SubsModel.notifies)
    }

    // MARK: Today and the calendar

    func testTodayAndTheCalendarShowThem() async throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let samples = SubSamples(core: core).fill()
        let tasks = TasksModel(core: core)
        await tasks.reload()
        XCTAssertEqual(tasks.today?.renewals.map(\.sub.name), ["Internet", "Figma", "Netflix"])
        let cal = CalendarModel(core: core)
        cal.mode = .month
        await cal.reload()
        let shown = cal.days.flatMap(\.allDay).filter { $0.sub != nil }
        XCTAssertTrue(shown.contains { $0.title == "Netflix" && $0.done })
        core.subscriptions.setPrefs(prefs: samples.center.prefs().with(today: false, calendar: false))
        await tasks.reload()
        await cal.reload()
        XCTAssertEqual(tasks.today?.renewals.count, 0)
        XCTAssertTrue(cal.days.flatMap(\.allDay).allSatisfy { $0.sub == nil })
    }

    @MainActor
    func testTheWidgetGetsThemAndAPressPays() async throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let index = try await core.loadIndex()
        XCTAssertEqual(WidgetFeed.make(core: core, index: index).subs?.first?.ready, false)
        let samples = SubSamples(core: core).fill()
        let subs = try XCTUnwrap(WidgetFeed.make(core: core, index: index).subs)
        XCTAssertEqual(subs.count, 8)
        let late = try XCTUnwrap(subs[0].rows.first)
        XCTAssertEqual(late.name, "Internet")
        XCTAssertTrue(late.late && late.byHand)
        XCTAssertEqual(subs[0].needs, Int(core.subscriptions.board().needsCount))
        let text = String(decoding: try JSONEncoder().encode(subs), as: UTF8.self)
        XCTAssertFalse(text.contains("275") || text.contains("₫"), "no amounts on a desktop")
        let press = WidgetPress(kind: .subscription, items: [.init(id: late.id)], day: late.due, at: Int64(Date.now.timeIntervalSince1970 * 1000) + 1000)
        XCTAssertTrue(WidgetRequestRunner.apply([(URL(fileURLWithPath: "/dev/null"), press)], core: core))
        XCTAssertEqual(core.subscriptions.schedule(id: samples.ids["Internet"]!)?.open().count, 0)
    }

    func testTwoHundredAreQuick() async throws {
        let core = ZenTaskCore.companion.open(dbPath: nil)
        let center = SubSamples(core: core).fillMany().center
        let index = try await core.loadIndex()
        func time(_ name: String, _ most: Double, _ work: () -> Void) {
            work()
            let start = ContinuousClock.now
            for _ in 0..<5 { work() }
            let ms = (ContinuousClock.now - start) / .milliseconds(5)
            print("200 subscriptions, \(name): \(ms.formatted(.number.precision(.fractionLength(1)))) ms")
            XCTAssertLessThan(ms, most, name)
        }
        time("board", 150) { _ = center.board() }
        time("details", 60) { _ = center.details(id: center.board().soon[0].sub.id) }
        time("find", 150) { _ = center.find(text: "a") }
        time("reminders", 400) { _ = center.reminders() }
        time("widget", 1_200) { _ = center.widget(days: 7, rows: 6) }
        time("widget file", 1_500) { _ = WidgetFeed.make(core: core, index: index) }
    }

    func testSubsIsATabOfItsOwn() {
        XCTAssertEqual(RailTab(rawValue: "subscriptions"), .subs)
        XCTAssertEqual(RailTab.subs.title, "Subs")
        XCTAssertEqual(RailTab.subs.feature, "subscriptions")
    }

    /// The whole page with nothing but keys: the real view in a window off the screen.
    func testThePageByKeyboard() async throws {
        let app = AppModel(core: samples.core, keychain: Keychain(service: "com.vuhpquang.zentask.tests", directory: FileManager.default.temporaryDirectory.appendingPathComponent("zt-subs-tests")))
        let host = NSHostingView(rootView: SubsView().modifier(SubSheets()).environment(subs).environment(app).environment(TasksModel(core: samples.core)))
        let size = CGRect(x: -5000, y: -5000, width: 1100, height: 700)
        let window = KeyWindow(contentRect: size, styleMask: [.borderless], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.contentView = host
        window.orderBack(nil)
        defer { window.close() }
        func spin() async throws { try await _Concurrency.Task.sleep(for: .milliseconds(150)) }
        func press(_ characters: String, _ code: UInt16) async throws {
            for type in [NSEvent.EventType.keyDown, .keyUp] {
                let e = try XCTUnwrap(NSEvent.keyEvent(with: type, location: .zero, modifierFlags: [], timestamp: ProcessInfo.processInfo.systemUptime, windowNumber: window.windowNumber,
                                                       context: nil, characters: characters, charactersIgnoringModifiers: characters, isARepeat: false, keyCode: code))
                window.sendEvent(e)
            }
            try await spin()
        }
        let down = String(UnicodeScalar(NSDownArrowFunctionKey)!), up = String(UnicodeScalar(NSUpArrowFunctionKey)!)
        try await spin()
        try await press(down, 125)
        XCTAssertEqual(subs.selected?.sub.name, "Figma", "the list has the keys without a click")
        try await press(up, 126)
        try await press(" ", 49)
        await subs.reload()
        XCTAssertNil(try row("Internet").need, "Space pays the late one")
        try await press("\r", 36)
        XCTAssertEqual(subs.sheet, .edit(try XCTUnwrap(subs.selected?.sub.id)), "Return edits")
        subs.sheet = nil
        try await _Concurrency.Task.sleep(for: .seconds(1))
        let before = subs.selected?.sub.id
        try await press(down, 125)
        XCTAssertNotEqual(subs.selected?.sub.id, before, "the keys are back after a sheet")
        try await press("\u{7F}", 51)
        XCTAssertNotNil(subs.confirmDelete, "Delete asks first")
        XCTAssertNotNil(subs.row(id("Internet")))
        subs.confirmDelete = nil
    }
}

/// Takes the keys without being in front.
private final class KeyWindow: NSWindow {
    override var canBecomeKey: Bool { true }
    override var isKeyWindow: Bool { true }
}
