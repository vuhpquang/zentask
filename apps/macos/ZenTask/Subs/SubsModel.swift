import Foundation
import Observation
import SwiftUI
@preconcurrency import ZenTaskShared

/// Where the payment dialog starts.
enum PaymentPart { case amount, day }

/// What the Subscriptions sheet shows.
enum SubSheet: Identifiable, Hashable {
    /// The one-line card. nil = the line that was being typed before, if any.
    case add(String?)
    case edit(String)
    case renew(String)
    /// One date of one subscription, put right, from its amount or its day.
    case payment(String, Int32, PaymentPart)
    case cancel(String)
    case cards

    var id: String {
        switch self {
        case .add: "add"
        case .edit(let id): "edit:\(id)"
        case .renew(let id): "renew:\(id)"
        case .payment(let id, let due, _): "payment:\(id):\(due)"
        case .cancel(let id): "cancel:\(id)"
        case .cards: "cards"
        }
    }
}

/// State of the Subscriptions page, and everything that can be done to one from there, Today, the calendar or a
/// notification. What to show comes from the shared core (`SubCenter`), built off the main thread after every change.
@MainActor
@Observable
final class SubsModel {
    let core: ZenTaskCore
    private let center: SubCenter
    private(set) var board: SubBoard?
    private(set) var cards: [PayCard] = []
    private(set) var prefs: SubPrefs
    private(set) var today: Int32
    /// Up after every reload: the details that were read before it are old.
    private var revision = 0
    @ObservationIgnored private var read: [String: SubDetails] = [:]

    var selection: String? {
        didSet {
            UserDefaults.standard.set(selection, forKey: Self.selectionKey)
            if selection != nil, selection != oldValue { Usage.opened(SubUsage.shared.DETAIL) }
        }
    }
    /// The one whose details stand beside Today.
    var todaySelection: String? { didSet { if todaySelection != nil, todaySelection != oldValue { Usage.opened(SubUsage.shared.DETAIL) } } }
    var showsCancelled = UserDefaults.standard.bool(forKey: SubsModel.cancelledKey) { didSet { UserDefaults.standard.set(showsCancelled, forKey: Self.cancelledKey) } }
    var showsAllPayments = UserDefaults.standard.bool(forKey: SubsModel.paymentsKey) { didSet { UserDefaults.standard.set(showsAllPayments, forKey: Self.paymentsKey) } }
    var sheet: SubSheet? {
        didSet {
            switch sheet {
            case .edit where sheet != oldValue, .renew where sheet != oldValue: Usage.opened(SubUsage.shared.EDITOR)
            default: break
            }
        }
    }
    var confirmDelete: Sub?
    /// The pill at the foot of the window, with Undo (`TasksModel.show`).
    @ObservationIgnored var note: (String, (@MainActor () -> Void)?) -> Void = { _, _ in }

    /// What "Still using it?" can be set to, in months; 0 = never.
    static let askMonths: [Int32] = [1, 2, 3, 6, 12, 0]

    private static let selectionKey = "subs.selected"
    private static let cancelledKey = "subs.cancelledOpen"
    private static let paymentsKey = "subs.allPayments"
    nonisolated static let draftKey = "subs.draft"
    /// "Notify on this device": kept here, never synced. On until it is turned off.
    nonisolated static let notifyKey = "subs.notify"
    static var notifies: Bool { UserDefaults.standard.object(forKey: notifyKey) as? Bool ?? true }

    private var started = false
    private var pending: _Concurrency.Task<Void, Never>?
    @ObservationIgnored private var visible = 0
    @ObservationIgnored private var stale = false

    /// [center]: the core's own, or one with another day (snapshots, tests).
    init(core: ZenTaskCore, center: SubCenter? = nil) {
        self.core = core
        let center = center ?? core.subscriptions
        self.center = center
        prefs = center.prefs()
        today = center.today()
        selection = UserDefaults.standard.string(forKey: Self.selectionKey)
    }

    private var actions: SubscriptionActions { center.actions }

    // MARK: Loading

    func setVisible(_ on: Bool) {
        visible = max(0, visible + (on ? 1 : -1))
        if visible > 0 && stale {
            stale = false
            _Concurrency.Task { await reload() }
        }
    }

    func start() {
        guard !started else { return }
        started = true
        _Concurrency.Task { await reload() }
        _Concurrency.Task {
            for await _ in NotificationCenter.default.notifications(named: .NSCalendarDayChanged) { await reload() }
        }
        _Concurrency.Task {
            for await _ in core.recordChanges {
                guard visible > 0 else { stale = true; continue }
                pending?.cancel()
                pending = _Concurrency.Task {
                    try? await _Concurrency.Task.sleep(for: .milliseconds(80))
                    guard !_Concurrency.Task.isCancelled else { return }
                    await reload()
                }
            }
        }
    }

    func reload() async {
        let center = self.center
        let loaded = await _Concurrency.Task.detached(priority: .userInitiated) {
            (board: center.board(), cards: center.cards(), prefs: center.prefs(), today: center.today())
        }.value
        let moves = board != nil && loaded.board.all.count <= Theme.Subs.animatedRows
        withAnimation(moves ? Motion.rows : nil) {
            read = [:]
            revision += 1
            board = loaded.board
            cards = loaded.cards
            prefs = loaded.prefs
            today = loaded.today
        }
    }

    func details(_ id: String) -> SubDetails? {
        _ = revision
        if let known = read[id] { return known }
        let found = center.details(id: id)
        read[id] = found
        return found
    }

    // MARK: Looking up

    /// The rows in the order of the page, folded ones left out.
    var shown: [SubRow] {
        guard let board else { return [] }
        return board.needs + board.soon + board.later + (showsCancelled ? board.cancelled : [])
    }

    /// The one in the details: what was picked, else the first on the page.
    var selected: SubRow? { board?.all.first { $0.sub.id == selection } ?? shown.first ?? board?.cancelled.first }

    func row(_ id: String) -> SubRow? { board?.all.first { $0.sub.id == id } }
    func card(_ id: String?) -> PayCard? { id.flatMap { id in cards.first { $0.id == id } } }

    func lateCount(_ id: String) -> Int { center.schedule(id: id)?.open().filter { $0.state == .late }.count ?? 0 }

    func read(_ text: String) -> SubscriptionDraftText? { text.isEmpty ? nil : center.read(text: text, ignored: []) }
    /// What is typed in an amount field; [was], left as it was, stays exactly that.
    func amount(_ text: String, was: KotlinLong? = nil) -> Int64? { center.amount(text: text, was: was)?.int64Value }
    /// "260,000 ₫".
    func text(_ amount: KotlinLong?) -> String? { amount.flatMap { a in board?.currency.map { AmountText.shared.show(amount: a.int64Value, currency: $0) } } }
    /// The same to be typed over: "260,000".
    func typed(_ amount: KotlinLong?) -> String { amount.flatMap { a in board?.currency.map { AmountText.shared.number(amount: a.int64Value, currency: $0) } } ?? "" }
    /// What an amount looks like here: "260,000 ₫".
    var sampleAmount: String { text(KotlinLong(value: 260_000_000)) ?? "260" }

    func move(_ by: Int) {
        let rows = shown
        guard !rows.isEmpty else { return }
        let at = rows.firstIndex { $0.sub.id == selected?.sub.id } ?? 0
        selection = rows[min(max(at + by, 0), rows.count - 1)].sub.id
    }

    func day(_ stamp: Int32) -> String { center.dayText(day: stamp) }
    func date(_ stamp: Int32) -> Date { DayStamp.date(Int(stamp)) }
    static func stamp(_ date: Date) -> Int32 { Int32(DayStamp.of(date)) }

    // MARK: Doing

    /// Adds it and shows its details.
    func add(_ draft: SubDraft) throws { selection = try actions.create(draft: draft).id }

    /// What the core refuses says why in words made for the screen.
    static func reason(_ error: Error) -> String {
        let kotlin = (error as NSError).userInfo["KotlinException"] as? KotlinThrowable
        return kotlin?.message ?? error.localizedDescription
    }

    @discardableResult
    func run(_ work: () throws -> Void) -> Bool {
        do { try work(); return true } catch { note(Self.reason(error), nil); return false }
    }

    /// Records what became of one date. [says]: "paid", "skipped".
    private func record(_ id: String, _ due: Int32, _ says: String, _ work: () throws -> SubPayment?) {
        var before: SubPayment?
        guard run({ before = try work() }) else { return }
        let old = before, name = center.sub(id: id)?.name ?? ""
        note("\(name) \(says)") { [weak self] in self?.restore(id, due, old) }
    }

    /// From the dialog: paid on another day, with another card, another amount. Returns why not.
    func correct(_ id: String, _ due: Int32, paidOn: Int32, amount: Int64?, cardId: String?) -> String? {
        do {
            let before = try actions.correct(id: id, due: due, paidOn: paidOn, amount: amount.map { KotlinLong(value: $0) }, cardId: cardId)
            note("\(center.sub(id: id)?.name ?? "") paid") { [weak self] in self?.restore(id, due, before) }
            return nil
        } catch { return Self.reason(error) }
    }

    func restore(_ id: String, _ due: Int32, _ before: SubPayment?) { run { try actions.restore(id: id, due: due, before: before) } }

    func pay(_ id: String, _ due: Int32) { record(id, due, "paid") { try actions.paid(id: id, due: due) } }
    func skip(_ id: String, _ due: Int32) { record(id, due, "skipped") { try actions.skip(id: id, due: due) } }
    func fail(_ id: String, _ due: Int32) { record(id, due, "charge failed") { try actions.failed(id: id, due: due) } }
    func notPaid(_ id: String, _ due: Int32) { record(id, due, "not paid") { try actions.notPaid(id: id, due: due) } }

    /// The oldest first; Undo opens all of them again.
    func payAll(_ id: String) {
        let late = (center.schedule(id: id)?.open() ?? []).filter { $0.state == .late }.map(\.due)
        guard run({ try actions.paidAll(id: id) }) else { return }
        note("\(center.sub(id: id)?.name ?? "") paid") { [weak self] in
            guard let self else { return }
            run { for due in late.reversed() { _ = try self.actions.clear(id: id, due: due) } }
        }
    }

    /// Space on a row: the answer its first button gives. False when there is nothing to say yes to.
    func yes(_ row: SubRow) -> Bool {
        guard row.sub.cancelledOn == nil else { return false }
        if row.need == .trial || row.need == .ask { keep(row.sub.id); return true }
        guard row.need != nil || row.sign == .ring, let due = row.due?.int32Value else { return false }
        pay(row.sub.id, due)
        return true
    }

    func keep(_ id: String) {
        var before: KotlinInt?
        guard run({ before = try actions.keep(id: id) }) else { return }
        let old = before
        note("\(center.sub(id: id)?.name ?? "") kept") { [weak self] in self?.actions.restoreKept(id: id, before: old) }
    }

    /// "I cancelled it", usable until [until].
    func cancel(_ id: String, until: Int32) {
        guard run({ try actions.cancel(id: id, until: KotlinInt(int: until)) }) else { return }
        note("\(center.sub(id: id)?.name ?? "") cancelled") { [weak self] in self?.actions.restoreCancelled(id: id) }
    }

    func fields(_ id: String) -> SubFields? { actions.fields(id: id) }

    /// The editor's Save. Returns why not.
    func save(_ original: SubFields, sub: Sub, plan: SubPlan, next: Int32?) -> String? {
        do { try actions.save(original: original, edited: SubFields(sub: sub, plan: plan, next: next.map { KotlinInt(int: $0) }, trial: original.trial)); return nil }
        catch { return Self.reason(error) }
    }

    /// From its sheet. Returns why not.
    func renew(_ id: String, from: Int32, plan: SubPlan) -> String? {
        do {
            let before = try actions.renew(id: id, from: from, plan: plan)
            note("\(center.sub(id: id)?.name ?? "") renewed") { [weak self] in self?.actions.restoreRenewed(id: id, before: before) }
            return nil
        } catch { return Self.reason(error) }
    }

    func usable(_ id: String, until: Int32) { run { try actions.usableUntil(id: id, day: until) } }
    func delete(_ id: String) { actions.delete(id: id) }
    func moveNext(_ id: String, _ plan: SubPlan, to: Int32) { run { try actions.moveNext(id: id, plan: plan, to: to) } }
    func moveTrial(_ id: String, to: Int32) { run { try actions.moveTrial(id: id, to: to) } }

    /// The new price from the next date on; nil takes it away.
    func setPrice(_ id: String, _ amount: Int64?) { run { try actions.setPrice(id: id, amount: amount.map { KotlinLong(value: $0) }, from: nil) } }

    /// One field of the subscription itself.
    func edit(_ id: String, _ change: (Sub) -> Sub) {
        guard let sub = center.sub(id: id) else { return }
        run { try actions.update(original: sub, edited: change(sub)) }
    }

    func payWith(_ id: String, _ card: String?) { edit(id) { $0.with(cardId: card) } }

    func addPerson(_ id: String, _ name: String) { run { _ = try actions.addPerson(subId: id, name: name, part: nil) } }
    func update(_ person: SubPerson, name: String, part: Int64?, paidUntil: Int32?) -> Bool {
        run { try actions.updatePerson(original: person, name: name, part: part.map { KotlinLong(value: $0) }, paidUntil: paidUntil.map { KotlinInt(int: $0) }) }
    }
    func personPaid(_ person: SubPerson, ahead months: Int32 = 0) {
        guard run({ try actions.personPaid(personId: person.id, monthsAhead: months) }) else { return }
        note("\(person.name) paid") { [weak self] in
            guard let self, let now = details(person.subId)?.people.first(where: { $0.person.id == person.id })?.person else { return }
            run { try self.actions.updatePerson(original: now, name: now.name, part: now.part, paidUntil: person.paidUntil) }
        }
    }
    func remove(_ person: SubPerson) { actions.removePerson(personId: person.id) }

    /// A name, a wallet or a bank. Nil when the core refused it.
    func addCard(_ name: String, expires: Int32?) throws -> PayCard { try actions.addCard(name: name, tone: nil, expires: expires.map { KotlinInt(int: $0) }) }
    func update(_ card: PayCard, name: String, expires: Int32?) throws {
        try actions.updateCard(original: card, name: name, tone: card.tone, expires: expires.map { KotlinInt(int: $0) }, archived: card.archived)
    }
    func delete(_ card: PayCard) { actions.deleteCard(id: card.id) }

    func moveCard(_ from: PayCard, to: PayCard) {
        var moved: [String] = []
        guard run({ moved = try actions.moveCard(from: from.id, to: to.id) }) else { return }
        let ids = moved
        note("\(ids.count) moved to \(to.name)") { [weak self] in self?.actions.payWith(ids: ids, cardId: from.id) }
    }

    // MARK: Currency and settings

    /// Of this Mac's region, offered first.
    static var region: String? { Locale.current.currency?.identifier }

    func currencies(_ text: String) -> [SubCurrency] { center.currencies(text: text, region: Self.region) }
    var currency: SubCurrency? { board?.currency.map { center.currencyOf(code: $0) } }
    /// What to ask before the currency changes; nil = nothing to ask.
    func confirmCurrency(_ code: String) -> CurrencyChange? { center.confirmCurrency(code: code) }
    /// The answer to the first question; one that is already there, or still on its way here, stays.
    func pickCurrency(_ code: String) { run { try center.pickCurrency(code: code) } }
    func setCurrency(_ code: String) { run { try center.setCurrency(code: code) } }

    func set(_ prefs: SubPrefs) {
        self.prefs = prefs
        center.setPrefs(prefs: prefs)
    }
}

extension Sub {
    /// A copy with one thing changed (the generated copy wants every field).
    func with(name: String? = nil, iconId: String?? = nil, tone: String?? = nil, note: String? = nil, cancelUrl: String?? = nil, cardId: String?? = nil,
              trialRemind: String?? = nil, askEvery: Int32?? = nil) -> Sub {
        doCopy(id: id, createdAt: createdAt, updatedAt: updatedAt, deleted: deleted, ticktickId: ticktickId, name: name ?? self.name, iconId: iconId ?? self.iconId,
               tone: tone ?? self.tone, note: note ?? self.note, cancelUrl: cancelUrl ?? self.cancelUrl, cardId: cardId ?? self.cardId, trialEnds: trialEnds,
               trialRemind: trialRemind ?? self.trialRemind, cancelledOn: cancelledOn, usableUntil: usableUntil,
               askEvery: askEvery.map { $0.map { KotlinInt(int: $0) } } ?? self.askEvery, keptOn: keptOn, sortOrder: sortOrder)
    }
}

extension SubPlan {
    func with(amount: KotlinLong?? = nil, every: Int32? = nil, unit: String? = nil, day: Int32? = nil, pays: String? = nil, counts: String? = nil) -> SubPlan {
        doCopy(amount: amount ?? self.amount, every: every ?? self.every, unit: unit ?? self.unit, day: day ?? self.day, pays: pays ?? self.pays, counts: counts ?? self.counts)
    }
}
