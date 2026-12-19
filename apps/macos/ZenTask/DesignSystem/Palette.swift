import AppKit
import SwiftUI

/// ZenTask's colours (revamp round 4, spec 2026-12-19 §4): moderate contrast — neither bright outlines nor
/// pastel on pastel. Each colour resolves per appearance; views use these, never hex literals.
enum Palette {
    /// Colours offered for lists, tags, habits and countdowns (stored as #RRGGBB).
    static let colors = ["#5357D6", "#5F8FE0", "#9479E0", "#DD78A8", "#D9534F", "#E39A52", "#4FB3A6", "#9DBA4C", "#6B7280"]

    /// A colour with a light and a dark value, resolved when drawn.
    static func dynamic(_ light: String, _ dark: String) -> Color {
        let l = NSColor(Color(hex: light) ?? .gray), d = NSColor(Color(hex: dark) ?? .gray)
        return Color(nsColor: NSColor(name: nil) { $0.bestMatch(from: [.darkAqua, .aqua]) == .darkAqua ? d : l })
    }

    static let high = dynamic("#D9534F", "#F07A76")
    static let medium = dynamic("#CC8530", "#E8A65A")
    static let low = dynamic("#4F86D6", "#7DA8EE")
    static let done = dynamic("#3E9D73", "#4FB386")
    /// Overdue dates and the Overdue caption.
    static let overdue = dynamic("#A93D40", "#E8888A")
    /// Secondary text on the background and on cards: darker than `.secondary` in light, so it reads for long.
    static let secondaryText = dynamic("#4F5163", "#A9AABB")
    /// Captions above cards ("SCHEDULE", "ANY TIME").
    static let caption = dynamic("#4F5163", "#9FA0B2")
    /// Card edge and dividers inside cards.
    static let border = dynamic("#DEDEE8", "#34343F")
    /// White cards on the background (the theme may override through `.background`).
    static let card = dynamic("#FFFFFF", "#1F1F26")
    /// Selected row inside a card.
    static let selectedRow = dynamic("#EFEFFB", "#2A2B45")
    /// Accent-tinted pill behind the selected rail item, and its ink.
    static let railSelected = dynamic("#E3E4F8", "#2B2D52")
    static let railSelectedInk = dynamic("#33378F", "#C9CAF7")
    /// Rail icons and labels that aren't selected.
    static let railInk = dynamic("#4A4C5E", "#B4B5C6")
    /// Week dots and month-map days: done, missed.
    static let doneFill = dynamic("#3E9D73", "#3E9D73")
    static let missedRing = dynamic("#DDAAAC", "#8A4F52")
    static let doneDay = dynamic("#DDF0E5", "#21402F")
    static let missedDay = dynamic("#F7E6E6", "#46282A")
    static let doneDayInk = dynamic("#234F37", "#BFE6CF")
    static let missedDayInk = dynamic("#852F31", "#F2C2C3")

    /// Progress: the streak flame, its deep ink (numbers) and the wash behind an active day.
    static let flame = dynamic("#E08A3C", "#F0A45E")
    static let flameCore = dynamic("#F6CF8F", "#FBE0B0")
    static let flameInk = dynamic("#B8641E", "#F3B57A")
    static let flameWash = dynamic("#FBE9D6", "#4A3018")
    /// Empty day dots and the goal picker's track.
    static let track = dynamic("#EBEBF2", "#2C2C36")

    static func priority(_ p: Int32) -> Color {
        switch p {
        case 5: high
        case 3: medium
        case 1: low
        default: Color.secondary
        }
    }
}
