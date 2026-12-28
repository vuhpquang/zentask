import SwiftUI
@preconcurrency import ZenTaskShared

/// The three steps of a drawn icon's tone: its pale tile, the main colour and the deep ink.
struct IconTone: Sendable {
    let tile: Color
    let main: Color
    let ink: Color
    let light: Color
}

/// ZenTask's own drawings (habit and reward icons, badges, coin, flame), read once from `art/habits/*.json`, the same
/// files Android bundles. Everything is parsed up front and never written after, so any view may read it.
enum DrawnArt {
    /// A glyph on the 48 grid: fills, then round strokes, each in a colour of the tone.
    struct Glyph: Sendable {
        enum Ink { case main, ink, light }
        struct Layer: Sendable {
            let path: Path
            let ink: Ink
            /// nil = filled.
            let width: CGFloat?
        }
        let layers: [Layer]
    }

    /// A drawing with its own colours per appearance (badge, coin, flame).
    struct Picture: Sendable {
        struct Layer: Sendable {
            let path: Path
            let fill: Color?
            let stroke: Color?
            let width: CGFloat
        }
        let box: CGRect
        let light: [Layer]
        let dark: [Layer]
    }

    struct Badge: Sendable {
        let number: String
        let earned: Picture
        let locked: Picture
    }

    struct RewardIcon: Sendable, Identifiable {
        let id: String
        let name: String
        let tone: String
        let price: Int
    }

    static let grid: CGFloat = 48

    static func habit(_ id: String?) -> Glyph? { id.flatMap { habits[$0] } }
    static func reward(_ id: String) -> Glyph? { rewards.glyphs[id] ?? habits[id] }
    static func badge(_ id: String) -> Badge? { art.badges[id] }
    static func tone(_ name: String) -> IconTone { tones[name] ?? tones["blue"]! }

    static var coin: Picture { art.coin }
    static var flame: Picture { art.flame }
    /// What the New reward picker offers (the built-in shield isn't one of them).
    static var rewardIcons: [RewardIcon] { rewards.list }
    static let shieldId = "shield"

    // MARK: Files

    private struct IconFile: Decodable {
        struct Icon: Decodable {
            struct Layers: Decodable {
                let k0, m, k, l, sm, sk, sl: String
                let wm, wk, wl: CGFloat
            }
            let id: String
            let name: String
            let tone: String
            let price: Int?
            let layers: Layers
        }
        struct Tone: Decodable {
            struct Steps: Decodable { let tile, main, ink, light: String }
            let light, dark: Steps
        }
        let icons: [Icon]
        let tones: [String: Tone]
    }

    private struct ArtFile: Decodable {
        struct Layer: Decodable {
            let path: String
            let fill: String?
            let stroke: String?
            let width: CGFloat?
        }
        struct Look: Decodable { let light, dark: [Layer] }
        struct Item: Decodable {
            let id: String
            let number: String
            let earned: Look
            let locked: Look
        }
        struct Badges: Decodable { let viewBox: [CGFloat]; let items: [Item] }
        struct Picture: Decodable { let viewBox: [CGFloat]; let light, dark: [Layer] }
        let badges: Badges
        let coin: Picture
        let flame: Picture
    }

    private static func load<T: Decodable>(_ name: String, as type: T.Type) -> T {
        guard let url = Bundle.main.url(forResource: name, withExtension: "json"), let data = try? Data(contentsOf: url) else {
            fatalError("\(name).json is missing from the app's resources")
        }
        do { return try JSONDecoder().decode(type, from: data) } catch { fatalError("\(name).json: \(error)") }
    }

    private static let habitFile = load("habit-icons", as: IconFile.self)
    private static let habits = glyphs(habitFile)
    private static let tones: [String: IconTone] = habitFile.tones.mapValues { t in
        IconTone(tile: Palette.dynamic(t.light.tile, t.dark.tile), main: Palette.dynamic(t.light.main, t.dark.main),
                 ink: Palette.dynamic(t.light.ink, t.dark.ink), light: Palette.dynamic(t.light.light, t.dark.light))
    }

    private static let rewards: (glyphs: [String: Glyph], list: [RewardIcon]) = {
        let file = load("reward-icons", as: IconFile.self)
        return (glyphs(file), file.icons.filter { $0.id != shieldId }.map { RewardIcon(id: $0.id, name: $0.name, tone: $0.tone, price: $0.price ?? 100) })
    }()

    private static let art: (badges: [String: Badge], coin: Picture, flame: Picture) = {
        let file = load("art", as: ArtFile.self)
        let badges = file.badges.items.map { i in
            (i.id, Badge(number: i.number, earned: picture(i.earned.light, i.earned.dark, file.badges.viewBox), locked: picture(i.locked.light, i.locked.dark, file.badges.viewBox)))
        }
        return (Dictionary(uniqueKeysWithValues: badges), picture(file.coin.light, file.coin.dark, file.coin.viewBox), picture(file.flame.light, file.flame.dark, file.flame.viewBox))
    }()

    private static func glyphs(_ file: IconFile) -> [String: Glyph] {
        Dictionary(uniqueKeysWithValues: file.icons.map { icon in
            let l = icon.layers
            let all: [(String, Glyph.Ink, CGFloat?)] = [(l.k0, .ink, nil), (l.m, .main, nil), (l.k, .ink, nil), (l.l, .light, nil),
                                                       (l.sm, .main, l.wm), (l.sk, .ink, l.wk), (l.sl, .light, l.wl)]
            return (icon.id, Glyph(layers: all.filter { !$0.0.isEmpty }.map { Glyph.Layer(path: path($0.0), ink: $0.1, width: $0.2) }))
        })
    }

    private static func picture(_ light: [ArtFile.Layer], _ dark: [ArtFile.Layer], _ box: [CGFloat]) -> Picture {
        func layers(_ l: [ArtFile.Layer]) -> [Picture.Layer] {
            l.map { Picture.Layer(path: path($0.path), fill: $0.fill.flatMap(Color.init(hex:)), stroke: $0.stroke.flatMap(Color.init(hex:)), width: $0.width ?? 0) }
        }
        return Picture(box: CGRect(x: box[0], y: box[1], width: box[2], height: box[3]), light: layers(light), dark: layers(dark))
    }

    /// Absolute M L C Q Z, every token separated by one space.
    static func path(_ d: String) -> Path {
        var out = Path()
        let tokens = d.split(separator: " ")
        var i = 0
        func point() -> CGPoint {
            defer { i += 2 }
            guard i + 1 < tokens.count, let x = Double(tokens[i]), let y = Double(tokens[i + 1]) else { return .zero }
            return CGPoint(x: x, y: y)
        }
        while i < tokens.count {
            let command = tokens[i]
            i += 1
            switch command {
            case "M": out.move(to: point())
            case "L": out.addLine(to: point())
            case "C":
                let a = point(), b = point(), end = point()
                out.addCurve(to: end, control1: a, control2: b)
            case "Q":
                let c = point(), end = point()
                out.addQuadCurve(to: end, control: c)
            case "Z": out.closeSubpath()
            default: break
            }
        }
        return out
    }
}

/// A drawn glyph in a tone, without its tile.
struct DrawnGlyph: View {
    let glyph: DrawnArt.Glyph
    let tone: String
    let size: CGFloat

    var body: some View {
        let t = DrawnArt.tone(tone)
        Canvas { context, _ in
            context.scaleBy(x: size / DrawnArt.grid, y: size / DrawnArt.grid)
            for layer in glyph.layers {
                let colour: Color = switch layer.ink { case .main: t.main; case .ink: t.ink; case .light: t.light }
                if let width = layer.width {
                    context.stroke(layer.path, with: .color(colour), style: StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round))
                } else {
                    context.fill(layer.path, with: .color(colour))
                }
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// A drawn icon on its pale tile. `emoji` shows when there is no drawing for it (an emoji set on another device).
struct IconTile: View {
    let iconId: String?
    var emoji: String? = nil
    let tone: String
    let size: CGFloat
    var round = false

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: round ? size / 2 : size * Theme.Drawn.tileRadius, style: .continuous)
        ZStack {
            shape.fill(DrawnArt.tone(tone).tile)
            if let glyph = DrawnArt.habit(iconId) {
                DrawnGlyph(glyph: glyph, tone: tone, size: size * (round ? Theme.Drawn.roundGlyph : Theme.Drawn.glyph))
            } else if let emoji {
                Text(emoji).font(.system(size: size * Theme.Drawn.emoji))
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// A reward's drawing on its tile, with the store's thin edge.
struct RewardTile: View {
    let icon: String
    let tone: String
    let size: CGFloat

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: size * Theme.Drawn.rewardRadius, style: .continuous)
        let t = DrawnArt.tone(tone)
        ZStack {
            shape.fill(t.tile)
            shape.strokeBorder(t.main.opacity(Theme.Drawn.rewardEdge), lineWidth: Theme.Card.border)
            if let glyph = DrawnArt.reward(icon) { DrawnGlyph(glyph: glyph, tone: tone, size: size * Theme.Drawn.rewardGlyph) }
            else { Text(icon).font(.system(size: size * Theme.Drawn.emoji)) }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// A picture with its own colours; `text` = a badge's number on its tag.
struct DrawnPicture: View {
    let picture: DrawnArt.Picture
    let height: CGFloat
    var text = ""
    @Environment(\.colorScheme) private var scheme
    @Environment(\.themeColors) private var themeColors

    var body: some View {
        let k = height / picture.box.height
        Canvas { context, _ in
            context.scaleBy(x: k, y: k)
            context.translateBy(x: -picture.box.minX, y: -picture.box.minY)
            for layer in scheme == .dark ? picture.dark : picture.light {
                if let fill = layer.fill { context.fill(layer.path, with: .color(fill)) }
                if let stroke = layer.stroke {
                    // A filled layer with a stroke is the number tag: cut out of the window behind it.
                    let colour = layer.fill == nil ? stroke : (themeColors.background ?? stroke)
                    context.stroke(layer.path, with: .color(colour), style: StrokeStyle(lineWidth: layer.width, lineCap: .round, lineJoin: .round))
                    if let fill = layer.fill { context.fill(layer.path, with: .color(fill)) }
                }
            }
            if !text.isEmpty {
                context.draw(Text(text).font(.system(size: Theme.Drawn.badgeNumber, weight: .heavy, design: .rounded)).foregroundStyle(Color.white),
                             at: Theme.Drawn.badgeNumberAt, anchor: .center)
            }
        }
        .frame(width: picture.box.width * k, height: height)
        .accessibilityHidden(true)
    }
}

struct Coin: View {
    let size: CGFloat
    var body: some View { DrawnPicture(picture: DrawnArt.coin, height: size) }
}

struct BadgeArt: View {
    let id: String
    let earned: Bool
    let height: CGFloat

    var body: some View {
        if let b = DrawnArt.badge(id) { DrawnPicture(picture: earned ? b.earned : b.locked, height: height, text: b.number) }
    }
}

/// "340" with a coin on a gold pill.
struct CoinPill: View {
    let text: String
    var small = false
    var large = false

    var body: some View {
        let gold = DrawnArt.tone("gold")
        HStack(spacing: small ? Theme.Space.xs : Theme.Habits.coinGap) {
            if small { label; Coin(size: Theme.Habits.bonusCoin) } else { Coin(size: large ? Theme.Rewards.pillIcon : Theme.Habits.coin); label }
        }
        .foregroundStyle(gold.ink)
        .padding(.horizontal, small ? Theme.Space.s : Theme.Space.m)
        .frame(height: small ? Theme.Habits.bonusHeight : large ? Theme.Rewards.pillHeight : Theme.Habits.pillHeight)
        .background(gold.tile, in: Capsule())
        .fixedSize()
    }

    private var label: some View { Text(text).font((small ? Font.caption : large ? .title3 : .callout).weight(.bold).monospacedDigit()).contentTransition(.numericText()) }
}
