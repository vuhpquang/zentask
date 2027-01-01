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

    func testSubsIsATabOfItsOwn() {
        XCTAssertEqual(RailTab(rawValue: "subscriptions"), .subs)
        XCTAssertEqual(RailTab.subs.title, "Subs")
        XCTAssertEqual(RailTab.subs.feature, "subscriptions")
    }

    /// The whole page with nothing but keys: the real view in a window off the screen.
    func testThePageByKeyboard() async throws {
        let app = AppModel(core: samples.core, keychain: Keychain(service: "com.vuhpquang.zentask.tests", directory: FileManager.default.temporaryDirectory.appendingPathComponent("zt-subs-tests")))
        let host = NSHostingView(rootView: SubsView().environment(subs).environment(app).environment(TasksModel(core: samples.core)))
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
