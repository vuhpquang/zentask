import AppKit
import SwiftUI

/// The mark in the menu bar (Settings → General). Raw values are stored: add, never rename.
enum MenuBarIcon: String, CaseIterable, Identifiable {
    /// ZenTask's blue → violet mark, in its own colours on every menu bar.
    case colour
    /// The same mark in the menu bar's colour, the check cut out.
    case filled
    /// The thin circle ZenTask had before.
    case outline

    var id: String { rawValue }

    var title: String {
        switch self {
        case .colour: "Colour"
        case .filled: "Black and white"
        case .outline: "Outline"
        }
    }

    static func stored(_ defaults: UserDefaults = .standard) -> MenuBarIcon {
        defaults.string(forKey: Theme.MenuBar.iconKey).flatMap(MenuBarIcon.init(rawValue:)) ?? .colour
    }

    /// Drawn for the screen it is on. The body lies on whole points, so its edges are sharp at 1x too.
    var image: NSImage {
        if self == .outline { return NSImage(systemSymbolName: "checkmark.circle", accessibilityDescription: nil) ?? NSImage() }
        let side = Theme.MenuBar.icon
        let image = NSImage(size: NSSize(width: side, height: side), flipped: true) { rect in
            guard let context = NSGraphicsContext.current?.cgContext else { return false }
            draw(in: context, rect: rect)
            return true
        }
        image.isTemplate = self == .filled
        return image
    }

    private static let body = Path(roundedRect: CGRect(x: 0, y: 0, width: 18, height: 18), cornerRadius: 5, style: .continuous)
    private static let check = Path { p in
        p.move(to: CGPoint(x: 4.75, y: 9.5))
        p.addLine(to: CGPoint(x: 7.75, y: 12.5))
        p.addLine(to: CGPoint(x: 13.25, y: 6))
    }
    /// The logo's gradient (`scripts/make-icon.swift`).
    private static let brand = [(59, 130, 246), (99, 102, 241), (139, 92, 246)].map { CGColor(srgbRed: $0.0 / 255, green: $0.1 / 255, blue: $0.2 / 255, alpha: 1) }

    private func draw(in context: CGContext, rect: CGRect) {
        context.scaleBy(x: rect.width / 18, y: rect.height / 18)
        context.addPath(Self.body.cgPath)
        if self == .filled {
            context.fillPath()
        } else {
            context.clip()
            if let gradient = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB), colors: Self.brand as CFArray, locations: [0, 0.5, 1]) {
                context.drawLinearGradient(gradient, start: .zero, end: CGPoint(x: 18, y: 18), options: [])
            }
            // A light edge keeps it apart from a blue or violet wallpaper behind the menu bar.
            context.addPath(Self.body.cgPath)
            context.setStrokeColor(CGColor(gray: 1, alpha: 0.35))
            context.setLineWidth(2) // the outer half is clipped
            context.strokePath()
        }
        context.addPath(Self.check.cgPath)
        context.setLineWidth(2.25)
        context.setLineCap(.round)
        context.setLineJoin(.round)
        context.setStrokeColor(CGColor(gray: 1, alpha: 1))
        if self == .filled { context.setBlendMode(.destinationOut) }
        context.strokePath()
    }
}

enum MenuBarLayout: String, CaseIterable, Identifiable {
    case list, timeline

    var id: String { rawValue }
    var title: String { self == .list ? "List" : "Timeline" }
}
