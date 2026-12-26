import AppKit
import SwiftUI
import ZenTaskShared

/// Light, dark, or follow the system (Settings → Look).
enum AppearanceMode: String, CaseIterable, Identifiable {
    case system, light, dark
    var id: String { rawValue }
    var title: String { rawValue.capitalized }
}

/// The colours a theme sets for one appearance. Anything nil keeps the system colour.
struct ThemeColors: Equatable {
    var accent: Color
    var background: Color?
    /// The rail and the sidebar.
    var surface: Color?
    /// Cards, when the theme names them (palette themes); else mixed from the background.
    var cardFill: Color? = nil
    /// Default text colour (palette themes); nil = the system's.
    var text: Color? = nil
    /// The shared palette behind this look: `Palette` roles (priority, borders, rail pill…) come from it.
    var paletteId: String? = nil
}

extension ThemeColors {
    /// Cards (kanban, habits, focus) sit on the background: a little lighter in dark, near white in light.
    /// nil = the theme keeps the system background, so cards keep the system colour too.
    func card(_ scheme: ColorScheme) -> Color? {
        cardFill ?? background.map { scheme == .dark ? $0.mix(with: .white, by: Theme.Opacity.cardLift) : $0.mix(with: .white, by: Theme.Opacity.cardLight) }
    }

    /// Built from a shared palette: every colour of the look is the palette's.
    init(_ p: ThemePalette) {
        self.init(accent: AppTheme.hex(p.accent), background: AppTheme.hex(p.window), surface: AppTheme.hex(p.sidebar),
                  cardFill: AppTheme.hex(p.card), text: AppTheme.hex(p.text), paletteId: p.id)
    }
}

/// `.background` (the shape style cards fill with) is the system colour unless the environment sets one.
private struct CardBackground: ViewModifier {
    let card: Color?

    func body(content: Content) -> some View {
        if let card { content.backgroundStyle(card) } else { content }
    }
}

/// Text colour of a palette look; other themes keep the system's.
private struct TextColour: ViewModifier {
    let text: Color?

    func body(content: Content) -> some View {
        if let text { content.foregroundStyle(text) } else { content }
    }
}

extension Color {
    /// The current theme's accent, resolved per appearance when drawn. Use it instead of `.accentColor`, which is the
    /// AccentColor asset (ZenTask's default indigo) whatever the theme.
    static let themeAccent = Color(nsColor: NSColor(name: "ZenTask.themeAccent") { appearance in
        let dark = appearance.bestMatch(from: [.darkAqua, .aqua]) == .darkAqua
        return NSColor(AppTheme.active(dark ? .dark : .light).accent)
    })
}

/// A colour theme. ZenTask's own looks come from the shared `ThemePalettes` (Graphite, Slate, Warm paper, Sage, Plum
/// in light; Dim, Ocean, Mocha in dark; Classic = round 4, id "default"); the others use well-known open palettes
/// (Catppuccin, Dracula, Nord, Solarized, Rosé Pine). The light look and the dark look are picked separately
/// (UserDefaults `appearance.lightTheme` / `appearance.darkTheme`); `appearance.mode` says which one shows.
struct AppTheme: Identifiable, Equatable {
    let id: String
    let name: String
    let light: ThemeColors?
    let dark: ThemeColors?

    static func hex(_ s: String) -> Color { Color(hex: s) ?? .indigo }

    static let lightKey = "appearance.lightTheme"
    static let darkKey = "appearance.darkTheme"
    static let defaultLight = ThemePalettes.shared.DEFAULT_LIGHT
    static let defaultDark = ThemePalettes.shared.DEFAULT_DARK

    private static func palette(_ p: ThemePalette) -> AppTheme {
        AppTheme(id: p.id, name: p.name, light: p.isDark ? nil : ThemeColors(p), dark: p.isDark ? ThemeColors(p) : nil)
    }

    static let all: [AppTheme] = {
        let shared = ThemePalettes.shared
        let own = (shared.light + shared.dark).filter { $0.id != shared.CLASSIC }.map(palette)
        // Classic keeps its old id ("default") and its system dark background; its roles come from the classic palettes.
        var classicDark = ThemeColors(accent: hex(shared.classicDark.accent))
        classicDark.paletteId = shared.CLASSIC
        var classicLight = ThemeColors(accent: hex("#5357D6"), background: hex("#F3F3F8"), surface: hex("#EBEBF2"))
        classicLight.paletteId = shared.CLASSIC
        return own + [
            AppTheme(id: "default", name: "Classic", light: classicLight, dark: classicDark),
            AppTheme(id: "catppuccin", name: "Catppuccin",
                     light: ThemeColors(accent: hex("#8839EF"), background: hex("#EFF1F5"), surface: hex("#E6E9EF")),
                     dark: ThemeColors(accent: hex("#CBA6F7"), background: hex("#1E1E2E"), surface: hex("#181825"))),
            // Light = Dracula's Alucard (frame #F5F5F5 / #E6E6E6, accent #644AC9), dark = Dracula.
            AppTheme(id: "dracula", name: "Dracula",
                     light: ThemeColors(accent: hex("#644AC9"), background: hex("#F5F5F5"), surface: hex("#E6E6E6")),
                     dark: ThemeColors(accent: hex("#BD93F9"), background: hex("#282A36"), surface: hex("#21222C"))),
            AppTheme(id: "nord", name: "Nord",
                     light: ThemeColors(accent: hex("#5E81AC"), background: hex("#ECEFF4"), surface: hex("#E5E9F0")),
                     dark: ThemeColors(accent: hex("#88C0D0"), background: hex("#2E3440"), surface: hex("#272C36"))),
            AppTheme(id: "solarized", name: "Solarized",
                     light: ThemeColors(accent: hex("#268BD2"), background: hex("#FDF6E3"), surface: hex("#EEE8D5")),
                     dark: ThemeColors(accent: hex("#2AA198"), background: hex("#002B36"), surface: hex("#073642"))),
            AppTheme(id: "rosepine", name: "Rosé Pine",
                     light: ThemeColors(accent: hex("#907AA9"), background: hex("#FAF4ED"), surface: hex("#F2E9E1")),
                     dark: ThemeColors(accent: hex("#C4A7E7"), background: hex("#191724"), surface: hex("#1F1D2E"))),
        ]
    }()

    static let lightThemes = all.filter { $0.light != nil }
    static let darkThemes = all.filter { $0.dark != nil }

    static func named(_ id: String) -> AppTheme? { all.first { $0.id == id } }

    /// The look for one appearance: the chosen light (or dark) theme; unknown ids fall back to Graphite / Dim.
    static func look(_ scheme: ColorScheme, lightId: String?, darkId: String?) -> ThemeColors {
        if scheme == .dark {
            return named(darkId ?? defaultDark)?.dark ?? named(defaultDark)!.dark!
        }
        return named(lightId ?? defaultLight)?.light ?? named(defaultLight)!.light!
    }

    /// The look in use for this appearance, read from UserDefaults (for colours resolved outside the view tree).
    static func active(_ scheme: ColorScheme) -> ThemeColors {
        let d = UserDefaults.standard
        return look(scheme, lightId: d.string(forKey: lightKey), darkId: d.string(forKey: darkKey))
    }

    /// The scheme to force for a mode; nil = follow the system.
    static func forcedScheme(_ mode: AppearanceMode) -> ColorScheme? {
        switch mode {
        case .system: nil
        case .light: .light
        case .dark: .dark
        }
    }
}

extension EnvironmentValues {
    /// The active theme's colours (backgrounds nil = system).
    @Entry var themeColors = ThemeColors(accent: .themeAccent)
}

/// Applies Settings → Look to a window's content: forced light/dark, accent, background and text colours.
struct Themed: ViewModifier {
    /// Paints the window background; a popover keeps its own material.
    var fills = true
    @AppStorage("appearance.mode") private var mode = AppearanceMode.system.rawValue
    @AppStorage(AppTheme.lightKey) private var lightId = AppTheme.defaultLight
    @AppStorage(AppTheme.darkKey) private var darkId = AppTheme.defaultDark

    func body(content: Content) -> some View {
        let forced = AppTheme.forcedScheme(AppearanceMode(rawValue: mode) ?? .system)
        content
            .modifier(ThemeColorsApplier(lightId: lightId, darkId: darkId, fills: fills))
            .preferredColorScheme(forced)
            .onAppear { apply(forced) }
            .onChange(of: forced) { _, f in apply(f) }
    }

    /// Menus, popovers and sheets follow too.
    private func apply(_ scheme: ColorScheme?) {
        NSApp.appearance = scheme.map { NSAppearance(named: $0 == .dark ? .darkAqua : .aqua) } ?? nil
    }
}

private struct ThemeColorsApplier: ViewModifier {
    @Environment(\.colorScheme) private var scheme
    let lightId: String
    let darkId: String
    let fills: Bool

    func body(content: Content) -> some View {
        let c = AppTheme.look(scheme, lightId: lightId, darkId: darkId)
        content
            .modifier(CardBackground(card: c.card(scheme)))
            .modifier(TextColour(text: c.text))
            .tint(c.accent)
            .environment(\.themeColors, c)
            .background(fills ? c.background ?? Color(nsColor: .windowBackgroundColor) : .clear)
            // Palette roles are dynamic colours that read the chosen look when drawn: redraw when it changes.
            .id("\(lightId)|\(darkId)")
    }
}

extension View {
    /// Lists draw their own background; with a themed background they let it show through.
    func themedListBackground(_ colors: ThemeColors, surface: Bool = false) -> some View {
        let fill = surface ? colors.surface : colors.background
        return self.scrollContentBackground(fill == nil ? .automatic : .hidden)
            .background(fill ?? .clear)
    }
}
