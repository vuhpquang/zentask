import Foundation
import Observation
@preconcurrency import ZenTaskShared

/// Settings → Account & sync: the code a phone scans to sign this Mac in, and the devices that are signed in.
@MainActor
@Observable
final class AccountModel {
    /// What the sign-in card shows (`QrStep` in Swift's words).
    enum Step: Equatable {
        /// The server doesn't offer it: only the password.
        case off
        case asking
        case scan(code: String, link: String, until: Date)
        case pick(number: Int, until: Date)
        case expired(link: String)
        case refused
        case done
        case problem(String)
    }

    static var deviceName: String { Host.current().localizedName ?? "Mac" }

    private let core: ZenTaskCore
    /// Gets the token of a sign-in with a phone.
    @ObservationIgnored var signedIn: (String) -> Void = { _ in }
    /// Off in snapshots and tests: nothing is asked of a server.
    @ObservationIgnored var online = false

    var step = Step.asking
    /// nil = not loaded yet.
    var info: AccountInfo?
    private(set) var problem: String?
    /// This Mac was let in by a phone, and the switch needs the password typed here once.
    var needsPassword = false

    @ObservationIgnored private var qr: QrSignIn?
    @ObservationIgnored private var following: _Concurrency.Task<Void, Never>?

    init(core: ZenTaskCore) { self.core = core }

    // MARK: Signing in with a phone

    /// The card is on screen ([visible]) or covered: a code is only asked about while somebody can see it.
    func card(visible: Bool) {
        guard online else { return }
        guard visible else { qr?.hide(); return }
        guard let qr else { return begin() }
        // Coming back to a code that ended meanwhile is like opening the page: a new one.
        if case .scan(_, _, let until) = step, until < .now { qr.renew() } else { qr.show() }
    }

    func cardClosed() {
        qr?.close()
        qr = nil
        following?.cancel()
        if step != .done { step = .asking }
    }

    func newCode() { qr?.renew() }

    private func begin() {
        let qr = core.qrSignIn(deviceName: Self.deviceName, app: "ZenTask for Mac", platform: DevicePlatform.shared.MAC) { [weak self] token in
            _Concurrency.Task { @MainActor in self?.signedIn(token) }
        }
        self.qr = qr
        step = .asking
        following = _Concurrency.Task { [weak self] in
            for await s in qr.step {
                guard let self, !_Concurrency.Task.isCancelled else { return }
                self.step = Self.step(s)
            }
        }
        qr.show()
    }

    private static func step(_ s: QrStep) -> Step {
        func date(_ ms: Int64) -> Date { Date(timeIntervalSince1970: Double(ms) / 1000) }
        return switch onEnum(of: s) {
        case .off: .off
        case .asking: .asking
        case .scan(let s): .scan(code: s.code, link: s.link, until: date(s.until))
        case .pick(let p): .pick(number: Int(p.number), until: date(p.until))
        case .expired(let e): .expired(link: e.link)
        case .refused: .refused
        case .done: .done
        case .problem(let p): .problem(p.message)
        }
    }

    // MARK: Devices

    func load() async {
        guard online else { return }
        do {
            let info = try await core.account.load()
            self.info = info
            problem = nil
            // On screen now: no notification needed for these any more.
            core.account.acknowledge(ids: info.devices.map(\.id))
        } catch {
            problem = AppModel.describe(error, server: false)
        }
    }

    func signOut(_ device: DeviceInfo, withLetIn: Bool) async {
        await change { try await self.core.account.signOut(id: device.id, withLetIn: withLetIn) }
    }

    func signOutOthers() async {
        await change { try await self.core.account.signOutOthers() }
    }

    func setPhoneSignIn(_ on: Bool) async {
        guard online else { return }
        switch await setSwitch(on) {
        case .done: await load()
        case .passwordNeeded: needsPassword = true
        default: problem = "The switch didn't change. Check your connection and try again"
        }
    }

    /// The password typed for the switch; nil = right, and it is on.
    func confirm(password: String) async {
        do {
            if let wrong = try await core.account.confirmPassword(password: password) { problem = wrong } else { await setPhoneSignIn(true) }
        } catch {
            problem = AppModel.describe(error, server: false)
        }
    }

    func forget() {
        info = nil
        problem = nil
        following?.cancel()
        step = .asking
        qr?.close()
        qr = nil
    }

    private func setSwitch(_ on: Bool) async -> SwitchSet { (try? await core.account.setPhoneSignIn(on: on)) ?? .failed }

    private func change(_ what: () async throws -> Void) async {
        if await attempt(what) { await load() }
    }

    /// Runs [what]; when it fails, the page says why.
    @discardableResult
    func attempt(_ what: () async throws -> Void) async -> Bool {
        guard online else { return false }
        do {
            try await what()
            return true
        } catch {
            problem = AppModel.describe(error, server: false)
            return false
        }
    }
}
