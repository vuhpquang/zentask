import AppKit
import SwiftUI
import ZenTaskShared

/// ZenTask's colours. The roles that change with the look (priority, text, borders, rail pill…) come from the shared
/// `ThemePalettes` of the chosen light or dark theme (Classic = round 4 for the other themes) and resolve when drawn;
/// the rest are fixed per appearance. Views use these, never hex literals.
enum Palette {
    /// Colours offered for lists, tags, habits and countdowns (stored as #RRGGBB).
    static let colors = ["#5357D6", "#5F8FE0", "#9479E0", "#DD78A8", "#D9534F", "#E39A52", "#4FB3A6", "#9DBA4C", "#6B7280"]

    /// A colour with a light and a dark value, resolved when drawn.
    static func dynamic(_ light: String, _ dark: String) -> Color {
        let l = NSColor(Color(hex: light) ?? .gray), d = NSColor(Color(hex: dark) ?? .gray)
        return Color(nsColor: NSColor(name: nil) { $0.bestMatch(from: [.darkAqua, .aqua]) == .darkAqua ? d : l })
    }

    /// A role of the chosen look's palette, resolved when drawn.
    static func role(_ key: KeyPath<ThemePalette, String>) -> Color {
        let name = ActivePalette.roleName(key)
        return Color(nsColor: NSColor(name: nil) { appearance in
            let dark = appearance.bestMatch(from: [.darkAqua, .aqua]) == .darkAqua
            return ActivePalette.color(name, dark: dark)
        })
    }

    static let high = role(\.high)
    static let medium = role(\.medium)
    static let low = role(\.low)
    static let done = role(\.done)
    /// Overdue dates and the Overdue caption.
    static let overdue = role(\.overdue)
    /// Secondary text on the background and on cards: darker than `.secondary`, so it reads for long.
    static let secondaryText = role(\.secondary)
    /// Captions above cards ("SCHEDULE", "ANY TIME").
    static let caption = role(\.secondary)
    /// Card edge and dividers inside cards.
    static let border = role(\.line)
    /// Cards on the background (the theme may override through `.background`).
    static let card = role(\.card)
    /// Selected row inside a card.
    static let selectedRow = role(\.selectedRow)
    /// Accent-tinted pill behind the selected rail item, and its ink.
    static let railSelected = role(\.selected)
    static let railSelectedInk = role(\.accentInk)
    /// Rail icons and labels that aren't selected.
    static let railInk = role(\.rail)
    /// Text and icons on an accent fill (add buttons): white, or dark on a dark look's light accent.
    static let onAccent = role(\.onAccent)
    /// Placeholder text and decorative marks.
    static let faint = role(\.faint)
    /// Week dots and month-map days: done, missed.
    static let doneFill = role(\.done)
    static let missedRing = dynamic("#DDAAAC", "#8A4F52")
    static let doneDay = dynamic("#DDF0E5", "#21402F")
    static let missedDay = dynamic("#F7E6E6", "#46282A")
    static let doneDayInk = dynamic("#234F37", "#BFE6CF")
    static let missedDayInk = dynamic("#852F31", "#F2C2C3")

    /// Habits: good words (a run, clean days), a clean day on dots and maps, and its stronger step on heatmaps.
    static let goodInk = dynamic("#1D5B3F", "#8FDDB9")
    static let goodSoft = dynamic("#D3E7DC", "#24453A")
    static let goodPale = dynamic("#BFDCCB", "#2C5446")
    /// A slip, going over a limit, and "Missed yesterday".
    static let slip = dynamic("#C06A20", "#E0924A")
    static let slipInk = dynamic("#7A3F0C", "#F2C08F")
    static let onSlip = dynamic("#FFFFFF", "#17181D")
    /// Behind what is late: a subscription that wasn't paid, a charge that failed.
    static let lateWash = dynamic("#F7E1DF", "#43282B")
    /// On the gold of a finished quest.
    static let onGold = dynamic("#2E2208", "#17181D")

    /// Progress: the streak flame, its deep ink (numbers) and the wash behind an active day.
    static let flame = dynamic("#E08A3C", "#F0A45E")
    static let flameCore = dynamic("#F6CF8F", "#FBE0B0")
    static let flameInk = dynamic("#B8641E", "#F3B57A")
    static let flameWash = dynamic("#FBE9D6", "#4A3018")
    /// Empty day dots and the goal picker's track.
    static let track = role(\.chip)

    static func priority(_ p: Int32) -> Color {
        switch p {
        case 5: high
        case 3: medium
        case 1: low
        default: Color.secondary
        }
    }
}

/// The palette of the chosen look, per appearance: a palette theme's own, Classic (round 4) for the other themes.
enum ActivePalette {
    /// Every palette's colours by "id|dark|role", made once and never written after, so any thread may read them.
    private static let colours: [String: NSColor] = {
        let shared = ThemePalettes.shared
        let keys: [KeyPath<ThemePalette, String>] = [
            \.window, \.card, \.sidebar, \.chip, \.line, \.text, \.secondary, \.rail, \.faint, \.accent, \.accentInk,
            \.selected, \.selectedRow, \.onAccent, \.high, \.medium, \.low, \.done, \.overdue,
        ]
        var out: [String: NSColor] = [:]
        for p in shared.light + shared.dark {
            for key in keys {
                out[cacheKey(p.id, p.isDark, roleName(key))] = NSColor(Color(hex: p[keyPath: key]) ?? .gray)
            }
        }
        return out
    }()

    private static let ids: Set<String> = Set((ThemePalettes.shared.light + ThemePalettes.shared.dark).map(\.id))

    static func roleName(_ key: KeyPath<ThemePalette, String>) -> String { String(describing: key) }

    private static func cacheKey(_ id: String, _ dark: Bool, _ role: String) -> String { "\(id)|\(dark)|\(role)" }

    /// The palette id in use for this appearance (Classic for themes without one).
    static func paletteId(dark: Bool) -> String {
        guard let id = AppTheme.active(dark ? .dark : .light).paletteId, ids.contains(id) else { return ThemePalettes.shared.CLASSIC }
        return id
    }

    static func color(_ role: String, dark: Bool) -> NSColor {
        colours[cacheKey(paletteId(dark: dark), dark, role)] ?? .gray
    }
}
