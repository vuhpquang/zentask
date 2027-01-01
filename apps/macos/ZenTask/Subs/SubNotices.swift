import UserNotifications
@preconcurrency import ZenTaskShared

/// The buttons under a subscription's notification and what they do. What is said, and when, is planned in shared `SubReminders`.
@MainActor
enum SubNotice {
    private static let prefix = "sub."
    /// The sets of buttons the core gives ([PlannedReminder.buttons]), each a category of its own.
    private static let sets: [(id: String, buttons: [String])] = [
        ("zentask.sub.paid", [SubReminders.shared.PAID]),
        ("zentask.sub.due", [SubReminders.shared.PAID, SubReminders.shared.TOMORROW]),
        ("zentask.sub.ask", [SubReminders.shared.KEEP, SubReminders.shared.CANCEL]),
    ]

    enum Outcome: Equatable {
        case done
        /// The same notification again tomorrow.
        case tomorrow
        /// The dialog with its two steps.
        case cancel
    }

    static var categories: [UNNotificationCategory] {
        sets.map { set in
            UNNotificationCategory(identifier: set.id, actions: set.buttons.map { UNNotificationAction(identifier: prefix + $0, title: title($0)) }, intentIdentifiers: [])
        }
    }

    /// Nil = no buttons.
    static func category(_ buttons: [String]) -> String? { sets.first { $0.buttons == buttons }?.id }

    private static func title(_ button: String) -> String {
        switch button {
        case SubReminders.shared.PAID: "Paid"
        case SubReminders.shared.TOMORROW: "Tomorrow"
        case SubReminders.shared.KEEP: "Keep"
        default: "Cancel…"
        }
    }

    /// Nil when [action] isn't one of these. A date already paid on another device keeps what was said there.
    static func answer(_ action: String, id: String, due: Int32, center: SubCenter) -> Outcome? {
        guard action.hasPrefix(prefix) else { return nil }
        switch String(action.dropFirst(prefix.count)) {
        case SubReminders.shared.PAID:
            _ = try? center.actions.paid(id: id, due: due)
            return .done
        // With "Every day until paid" tomorrow's is planned already.
        case SubReminders.shared.TOMORROW: return center.prefs().dailyUntilPaid ? .done : .tomorrow
        case SubReminders.shared.KEEP:
            _ = try? center.actions.keep(id: id)
            return .done
        case SubReminders.shared.CANCEL: return .cancel
        default: return nil
        }
    }
}
