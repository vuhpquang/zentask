import AboutKit
import AppShellCore
import SwiftUI
import TelemetryKit
import UpdaterKit

// ZenTask's values for the shared app shell (Vendor/app-shell): who it is, where its releases are and
// where the update setting lives (`updates.autoCheck` in UserDefaults — the key stays as it was), and its
// usage analytics source (Pulse, hub rule `.claude/rules/pulse.md`).

extension AppIdentity {
    static let zenTask = AppIdentity(
        name: "ZenTask",
        tagline: "Your tasks, habits and calendar, calm and in one place.",
        repo: "vuhpquang/zentask",
        firstYear: 2026,
        whatsNew: .automatic
    )
}

extension Updater {
    /// ZenTask's one updater: GitHub release `vX.Y.Z` with `ZenTask-X.Y.Z.zip` (the APKs beside it are ignored).
    /// No auto-install option: an update is always installed by the user.
    @MainActor static let shared = Updater(
        app: .zenTask,
        matcher: .zip(prefix: "ZenTask-"),
        settings: UserDefaultsUpdateSettings(autoCheckKey: "updates.autoCheck", autoInstallKey: nil)
    )
}

extension WhatsNewTracker {
    /// ZenTask has a main window, so What's New opens by itself on the first launch of a new version.
    @MainActor static let shared = WhatsNewTracker(app: .zenTask)

    /// Call once at launch: records the version, and shows What's New after an update.
    @MainActor static func showAfterUpdate() {
        shared.evaluateLaunch()
        guard let version = shared.pendingVersion else { return }
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
            WhatsNewWindow.show(app: .zenTask, version: version, tracker: shared)
        }
    }
}

extension Telemetry {
    /// Anonymous usage events to Pulse as `zentask-macos` (the App Depot slug Pulse allow-lists). Call once at
    /// launch, before Settings is built: Settings → Updates shows the Privacy switch when `Telemetry.shared` is set.
    /// DEBUG builds send nothing (`APPSHELL_TELEMETRY_LOG=1` prints the payloads instead).
    @MainActor static func startZenTask() {
        configure(source: "zentask-macos", identity: .zenTask)
    }
}

/// `feature_opened {feature}` — call where the user navigates to something (a model's state change, a window or
/// sheet being shown), never from a view body. Ids are Pulse dashboard keys shared with the Android app where the
/// screens match: add, never rename; never user content (task titles, list names, …).
@MainActor
enum Usage {
    static func opened(_ feature: String) {
        Telemetry.shared?.track("feature_opened", ["feature": .string(feature)])
    }
}
