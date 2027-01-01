import AppKit
import Foundation
import Observation
@preconcurrency import ZenTaskShared

/// App state: the shared core (local DB + sync + TickTick import), sign-in, and the TickTick screen.
@MainActor
@Observable
final class AppModel {
    struct PendingSync {
        let snapshot: TickTickSnapshot
        let plan: SyncPlan
    }

    let core: ZenTaskCore
    private let keychain: Keychain

    /// The devices that are signed in, and signing this Mac in with a phone.
    let account: AccountModel

    var serverHost: String { URL(string: core.serverUrl)?.host() ?? core.serverUrl }

    private(set) var signedIn = false
    private(set) var signingIn = false
    var signInError: String?
    private(set) var syncText = "Not signed in"
    private(set) var syncFailed = false
    private(set) var syncing = false
    /// The first sync since the launch or the sign-in has ended, well or not: what is missing now isn't just on its way.
    private(set) var heard = false
    private(set) var counts = Counts(lists: 0, openTasks: 0, completedTasks: 0, trashedTasks: 0)

    private(set) var hasCookie = false
    private(set) var ticktickBusy = false
    private(set) var ticktickLastSync: Date?
    private(set) var canImportCsv = true
    var ticktickMessage: String?
    var ticktickError: String?
    var pending: PendingSync?
    var confirmMassTrash = false

    init(core: ZenTaskCore, keychain: Keychain) {
        self.core = core
        self.keychain = keychain
        account = AccountModel(core: core)
        account.signedIn = { [weak self] token in self?.finishSignIn(token) }
    }

    /// The app's own model: database in Application Support, secrets in the Keychain (separate for Debug).
    static func live() -> AppModel {
        let bundleId = Bundle.main.bundleIdentifier ?? "com.vuhpquang.zentask"
        let folder = bundleId.hasSuffix(".dev") ? "ZenTask-dev" : "ZenTask"
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent(folder, isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let db = dir.appendingPathComponent("zentask.db").path
        #if DEBUG
        // A server on this machine, with a folder of its own: `ZENTASK_SERVER=http://127.0.0.1:3100 ZENTASK_DB=/tmp/x.db`.
        if let server = ProcessInfo.processInfo.environment["ZENTASK_SERVER"], let other = ProcessInfo.processInfo.environment["ZENTASK_DB"] {
            return AppModel(core: ZenTaskCore.companion.open(dbPath: other, serverUrl: server), keychain: Keychain(service: bundleId + ".local"))
        }
        #endif
        let core = ZenTaskCore.companion.open(dbPath: db)
        return AppModel(core: core, keychain: Keychain(service: bundleId))
    }

    func start() {
        account.online = true
        hasCookie = keychain.read(Keychain.Account.ticktickCookie) != nil
        if let token = keychain.read(Keychain.Account.serverToken) {
            core.token = token
            signedIn = true
            core.startSync()
        }
        refresh()
        _Concurrency.Task { await observeSync() }
    }

    // MARK: ZenTask server

    func signIn(password: String) async {
        guard !password.isEmpty else { return }
        signingIn = true
        signInError = nil
        defer { signingIn = false }
        do {
            finishSignIn(try await core.login(password: password, deviceName: AccountModel.deviceName, platform: DevicePlatform.shared.MAC))
        } catch {
            signInError = Self.describe(error, server: true)
        }
    }

    /// The core already signs its calls with [token] (typed password, or let in by a phone).
    private func finishSignIn(_ token: String) {
        do {
            try keychain.write(token, for: Keychain.Account.serverToken)
        } catch {
            core.signOut()
            signInError = error.localizedDescription
            return
        }
        signInError = nil
        signedIn = true
        core.startSync()
    }

    /// This Mac alone: at once. The session also ends on the server, when it can be reached.
    func signOut() {
        core.signOut()
        forgetSession()
    }

    /// Together with the devices this Mac let in. When it throws, the server didn't do it and everything is still signed in.
    func signOutWithLetIn() async throws {
        let result = try await core.signOutWithLetIn()
        forgetSession()
        if result == .alreadyOut { signInError = DeviceText.shared.ALREADY_OUT }
    }

    private func forgetSession() {
        keychain.delete(Keychain.Account.serverToken)
        signedIn = false
        heard = false
        syncText = "Not signed in"
        syncFailed = false
        account.forget()
    }

    /// Snapshots only: looks signed in, asks nobody.
    func previewSignedIn() {
        signedIn = true
        heard = true
        syncText = "Synced just now"
    }

    /// Signed out from another device: back to the sign-in card. Tasks stay on this Mac.
    private func endedByServer() {
        guard signedIn else { return }
        core.stopSync()
        core.token = nil
        forgetSession()
        signInError = "Signed out by the server. Sign in again"
    }

    func syncNow() {
        core.requestSync()
    }

    private func observeSync() async {
        for await status in core.syncStatus {
            if case .syncing = onEnum(of: status) { syncing = true } else { syncing = false }
            switch onEnum(of: status) {
            case .idle:
                syncText = signedIn ? "Waiting to sync" : "Not signed in"
                syncFailed = false
            case .syncing:
                syncText = "Syncing…"
                syncFailed = false
            case .synced(let s):
                heard = true
                syncText = "Synced " + Formatting.relative(Date(timeIntervalSince1970: Double(s.at) / 1000))
                syncFailed = false
                refresh()
            case .failed(let f):
                if f.kind == .unauthorized { endedByServer(); continue }
                heard = true
                syncFailed = true
                switch f.kind {
                case .network: syncText = "Offline. Changes are saved and will sync later"
                default: syncText = "Sync failed: \(f.message)"
                }
            }
        }
    }

    // MARK: TickTick

    func saveCookie(_ value: String) {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        do {
            try keychain.write(trimmed, for: Keychain.Account.ticktickCookie)
            hasCookie = true
            ticktickError = nil
        } catch {
            ticktickError = error.localizedDescription
        }
    }

    func removeCookie() {
        keychain.delete(Keychain.Account.ticktickCookie)
        hasCookie = false
        pending = nil
    }

    /// Downloads from TickTick and shows what a sync would change; nothing is written yet.
    func previewTickTick() async {
        guard let cookie = keychain.read(Keychain.Account.ticktickCookie) else { return }
        ticktickBusy = true
        ticktickError = nil
        ticktickMessage = nil
        pending = nil
        defer { ticktickBusy = false }
        do {
            let snapshot = try await core.ticktickSnapshot(cookie: cookie)
            let plan = try await core.ticktickPreview(snapshot: snapshot)
            pending = PendingSync(snapshot: snapshot, plan: plan)
            ticktickMessage = Self.summary(plan)
        } catch {
            ticktickError = Self.describe(error, server: false)
        }
    }

    /**
     * Applies the previewed sync. When it would move many items to Trash, the first call only asks
     * ([confirmMassTrash] opens the dialog); the dialog's button calls again with `confirmed: true`.
     */
    func applyTickTick(confirmed: Bool) async {
        guard let pending else { return }
        if pending.plan.needsConfirmation && !confirmed {
            confirmMassTrash = true
            return
        }
        ticktickBusy = true
        defer { ticktickBusy = false }
        do {
            let plan = try await core.ticktickApply(snapshot: pending.snapshot, confirmMassTrash: confirmed)
            self.pending = nil
            ticktickError = nil
            ticktickMessage = "Done: " + Self.summary(plan)
            refresh()
        } catch {
            // TickTick data changed between preview and apply and now trips the guard: ask with the new plan.
            if let guarded = (error as NSError).userInfo["KotlinException"] as? MassTrashException {
                self.pending = PendingSync(snapshot: pending.snapshot, plan: guarded.plan)
                confirmMassTrash = true
            } else {
                ticktickError = Self.describe(error, server: false)
            }
        }
    }

    func importCsv(from url: URL) async {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        ticktickBusy = true
        defer { ticktickBusy = false }
        do {
            let text = try String(contentsOf: url, encoding: .utf8)
            let plan = try await core.importCsv(text: text)
            ticktickError = nil
            ticktickMessage = "Imported: " + Self.summary(plan)
            refresh()
        } catch {
            ticktickError = Self.describe(error, server: false)
        }
    }

    func refresh() {
        counts = core.counts()
        ticktickLastSync = core.ticktickLastSyncAt.map { Date(timeIntervalSince1970: Double($0.int64Value) / 1000) }
        canImportCsv = !core.ticktickHasApiData
    }

    // MARK: Text

    private static func summary(_ plan: SyncPlan) -> String {
        Formatting.plan(created: Int(plan.created), updated: Int(plan.updated), trashed: Int(plan.trashed), restored: Int(plan.restored))
    }

    /// What happened and what to do next.
    static func describe(_ error: Error, server: Bool) -> String {
        let kotlin = (error as NSError).userInfo["KotlinException"]
        if let e = kotlin as? SyncException {
            switch e.kind {
            case .unauthorized: return server ? "Wrong password" : "Signed out by the server. Sign in again"
            case .network: return "Can't reach the ZenTask server. Check your connection and try again"
            default:
                switch e.message {
                case "google_not_configured": return "Google Calendar isn't set up on the server yet (setup guide, section 3)"
                case "encryption_not_configured": return "The server has no encryption key for calendars (setup guide, section 2)"
                case "forbidden": return "This sign-in can't do that"
                default: return e.message ?? "The server answered with an error"
                }
            }
        }
        if let e = kotlin as? TickTickException {
            switch e.kind {
            case .cookieExpired: return "The TickTick cookie has expired. Copy a new one from ticktick.com"
            case .network: return "Can't reach TickTick. Check your connection and try again"
            default: return "TickTick answered unexpectedly: \(e.message ?? "unknown error")"
            }
        }
        if let e = kotlin as? KotlinThrowable {
            return e.message ?? (server ? "Sign-in failed" : "Import failed")
        }
        return error.localizedDescription
    }
}
