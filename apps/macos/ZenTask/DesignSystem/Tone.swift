import AppKit
import SwiftUI

/// Calm versions of a content colour (calendar, list, priority, habit and countdown colours), so a screen full of
/// them stays easy on the eyes: a pastel `fill` to put text on, a slightly stronger `fillStrong` (gradient end, a
/// done day) and a deep `ink` of the same hue for that text. Built from hue/saturation/brightness, so every colour
/// lands at the same lightness and a pale one (white, light yellow) still gets readable ink.
struct Tone: Equatable {
    let fill: Color
    let fillStrong: Color
    let ink: Color

    /// `env` resolves dynamic colours (the theme accent, `.secondary`) for the current appearance.
    /// `block`: the calendar block steps (pale fill, `fillStrong` = the left bar, ink), else the card steps.
    init(_ color: Color, in env: EnvironmentValues, block: Bool = false) {
        let resolved = NSColor(Color(color.resolve(in: env))).usingColorSpace(.sRGB) ?? .gray
        var h: CGFloat = 0, s: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        resolved.getHue(&h, saturation: &s, brightness: &b, alpha: &a)
        let dark = env.colorScheme == .dark
        let t = block ? (dark ? Theme.Tone.blockDark : Theme.Tone.blockLight) : (dark ? Theme.Tone.dark : Theme.Tone.light)
        let neutral = s < Theme.Tone.neutralSaturation
        func make(_ step: Theme.Tone.Step) -> Color {
            let brightness = neutral ? (step.neutralBrightness ?? step.brightness) : step.brightness
            return Color(hue: h, saturation: min(s * step.saturation, step.maxSaturation), brightness: brightness)
        }
        fill = make(t.fill)
        fillStrong = make(t.fillStrong)
        ink = make(t.ink)
    }
}
