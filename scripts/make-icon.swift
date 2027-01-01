// Renders the ZenTask logo: a brush-stroke ensō whose gap is closed by a check mark, on a blue→violet squircle.
//   swift scripts/make-icon.swift <AppIcon.appiconset> [logo.png] [ZenTask.icon] [apps/desktop]
// Writes every macOS icon size + Contents.json, optionally a 1024 px logo PNG, and optionally an Icon
// Composer bundle (the macOS 26 app icon): the white mark as its own layer over a gradient fill set for
// light AND dark, so the system's dark icon style keeps ZenTask's colours instead of recolouring a flat PNG.
// With the desktop module's folder it also writes the Windows and Linux icon: the same squircle without the Mac's wide
// margin, which would make it smaller than its neighbours in a taskbar. "-" skips an output.
import AppKit

let args = CommandLine.arguments
guard args.count >= 2 else { fatalError("usage: make-icon.swift <AppIcon.appiconset> [logo.png] [ZenTask.icon] [apps/desktop]") }
func output(_ i: Int) -> URL? { args.count > i && args[i] != "-" ? URL(fileURLWithPath: args[i]) : nil }
let iconSet = output(1)
let logoURL = output(2)
let composerURL = output(3)
let desktopURL = output(4)

func rgb(_ r: CGFloat, _ g: CGFloat, _ b: CGFloat, _ a: CGFloat = 1) -> NSColor {
    NSColor(srgbRed: r / 255, green: g / 255, blue: b / 255, alpha: a)
}

// Palette (ZenTask's own): blue → violet background, near-white ink.
let blue = rgb(59, 130, 246)
let indigo = rgb(99, 102, 241)
let violet = rgb(139, 92, 246)
let deep = rgb(76, 29, 149)
let ink = rgb(255, 255, 255)
let inkShade = rgb(224, 231, 255)

/// Polygon of a stroke along an arc whose width follows `width(t)`, t in 0...1.
func brushArc(center c: NSPoint, radius r: CGFloat, from a0: CGFloat, to a1: CGFloat,
              steps: Int = 240, width: (CGFloat) -> CGFloat) -> NSBezierPath {
    var outer: [NSPoint] = [], inner: [NSPoint] = []
    for i in 0...steps {
        let t = CGFloat(i) / CGFloat(steps)
        let a = a0 + (a1 - a0) * t
        // Slight wobble in radius so it reads as hand-drawn, not geometric.
        let rr = r * (1 + 0.012 * sin(t * .pi * 3))
        let w = width(t) / 2
        outer.append(NSPoint(x: c.x + (rr + w) * cos(a), y: c.y + (rr + w) * sin(a)))
        inner.append(NSPoint(x: c.x + (rr - w) * cos(a), y: c.y + (rr - w) * sin(a)))
    }
    let p = NSBezierPath()
    p.move(to: outer[0])
    outer.dropFirst().forEach { p.line(to: $0) }
    inner.reversed().forEach { p.line(to: $0) }
    p.close()
    return p
}

/// The ensō + check in white. [scale] is the full canvas of the classic icon (body = 824/1024 of it).
func drawMark(center c: NSPoint, scale s: CGFloat) {
    ink.setFill()
    ink.setStroke()
    let r = s * 0.255
    // Ensō: starts just past the upper-right gap, sweeps counter-clockwise almost all the way round.
    // Brush: enters thin, swells through the bottom, lifts off with a dry taper.
    let start = CGFloat(62) * .pi / 180
    let end = CGFloat(62 + 318) * .pi / 180
    let maxW = s * 0.068
    let enso = brushArc(center: c, radius: r, from: start, to: end) { t in
        let enter = min(1, t / 0.12)
        let exit = min(1, (1 - t) / 0.22)
        let swell = 0.86 + 0.14 * sin(t * .pi * 0.9)
        return maxW * swell * pow(enter, 0.6) * pow(exit, 0.8) + s * 0.004
    }
    NSGraphicsContext.saveGraphicsState()
    enso.addClip()
    NSGradient(starting: ink, ending: inkShade)!.draw(in: enso.bounds, angle: -90)
    NSGraphicsContext.restoreGraphicsState()

    // Check mark: short stroke, then a long stroke that exits through the ensō's gap.
    let check = NSBezierPath()
    check.move(to: NSPoint(x: c.x - s * 0.105, y: c.y + s * 0.005))
    check.line(to: NSPoint(x: c.x - s * 0.030, y: c.y - s * 0.075))
    check.line(to: NSPoint(x: c.x + s * 0.205, y: c.y + s * 0.200))
    check.lineWidth = s * 0.056
    check.lineCapStyle = .round
    check.lineJoinStyle = .round
    check.stroke()
}

func bitmap(_ px: Int, _ draw: () -> Void) -> Data {
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: px, pixelsHigh: px, bitsPerSample: 8,
                               samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                               colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    NSGraphicsContext.saveGraphicsState()
    let ctx = NSGraphicsContext(bitmapImageRep: rep)!
    NSGraphicsContext.current = ctx
    ctx.imageInterpolation = .high
    draw()
    NSGraphicsContext.restoreGraphicsState()
    return rep.representation(using: .png, properties: [:])!
}

/// [margin]: the empty edge on each side, in 1024ths (100 = the macOS icon grid, 824/1024 body).
func render(_ px: Int, margin: CGFloat = 100) -> Data {
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: px, pixelsHigh: px, bitsPerSample: 8,
                               samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                               colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    NSGraphicsContext.saveGraphicsState()
    let ctx = NSGraphicsContext(bitmapImageRep: rep)!
    NSGraphicsContext.current = ctx
    ctx.imageInterpolation = .high
    ctx.cgContext.setShouldAntialias(true)

    let s = CGFloat(px)
    let inset = s * margin / 1024
    let body = NSRect(x: inset, y: inset, width: s - 2 * inset, height: s - 2 * inset)
    let squircle = NSBezierPath(roundedRect: body, xRadius: body.width * 0.225, yRadius: body.width * 0.225)

    // Soft drop shadow under the body.
    NSGraphicsContext.saveGraphicsState()
    let shadow = NSShadow()
    shadow.shadowColor = NSColor.black.withAlphaComponent(0.28)
    shadow.shadowBlurRadius = s * 0.025
    shadow.shadowOffset = NSSize(width: 0, height: -s * 0.01)
    shadow.set()
    deep.setFill()
    squircle.fill()
    NSGraphicsContext.restoreGraphicsState()

    // Diagonal blue → indigo → violet, a deeper violet corner, a soft light from the top-left.
    NSGradient(colors: [blue, indigo, violet], atLocations: [0, 0.5, 1], colorSpace: .sRGB)!.draw(in: squircle, angle: -45)
    NSGraphicsContext.saveGraphicsState()
    squircle.addClip()
    let corner = NSPoint(x: body.maxX, y: body.minY)
    NSGradient(colors: [deep.withAlphaComponent(0.55), deep.withAlphaComponent(0)])!
        .draw(fromCenter: corner, radius: 0, toCenter: corner, radius: body.width * 0.8, options: [])
    let glowCenter = NSPoint(x: body.minX + body.width * 0.3, y: body.maxY)
    NSGradient(colors: [NSColor.white.withAlphaComponent(0.30), NSColor.white.withAlphaComponent(0)])!
        .draw(fromCenter: glowCenter, radius: 0, toCenter: glowCenter, radius: body.width * 0.8, options: [])
    // Thin inner highlight along the edge.
    let rim = NSBezierPath(roundedRect: body.insetBy(dx: s * 0.006, dy: s * 0.006), xRadius: body.width * 0.22, yRadius: body.width * 0.22)
    rim.lineWidth = s * 0.006
    NSColor.white.withAlphaComponent(0.22).setStroke()
    rim.stroke()
    NSGraphicsContext.restoreGraphicsState()

    // A faint halo behind the mark.
    NSGraphicsContext.saveGraphicsState()
    squircle.addClip()
    let mid = NSPoint(x: body.midX, y: body.midY)
    NSGradient(colors: [NSColor.white.withAlphaComponent(0.16), NSColor.white.withAlphaComponent(0)])!
        .draw(fromCenter: mid, radius: 0, toCenter: mid, radius: body.width * 0.42, options: [])
    NSGraphicsContext.restoreGraphicsState()

    // Ink with a faint shadow for depth.
    NSGraphicsContext.saveGraphicsState()
    let inkShadow = NSShadow()
    inkShadow.shadowColor = deep.withAlphaComponent(0.45)
    inkShadow.shadowBlurRadius = s * 0.012
    inkShadow.shadowOffset = NSSize(width: 0, height: -s * 0.006)
    inkShadow.set()
    drawMark(center: NSPoint(x: s * 0.5, y: s * 0.5), scale: body.width * 1024 / 824)
    NSGraphicsContext.restoreGraphicsState()

    NSGraphicsContext.restoreGraphicsState()
    return rep.representation(using: .png, properties: [:])!
}

if let iconSet {
    let sizes: [(Int, Int)] = [(16, 1), (16, 2), (32, 1), (32, 2), (128, 1), (128, 2), (256, 1), (256, 2), (512, 1), (512, 2)]
    var images: [[String: String]] = []
    for (pt, scale) in sizes {
        let name = "icon_\(pt)x\(pt)\(scale == 2 ? "@2x" : "").png"
        try! render(pt * scale).write(to: iconSet.appendingPathComponent(name))
        images.append(["idiom": "mac", "size": "\(pt)x\(pt)", "scale": "\(scale)x", "filename": name])
    }
    let json: [String: Any] = ["images": images, "info": ["author": "xcode", "version": 1]]
    try! JSONSerialization.data(withJSONObject: json, options: [.prettyPrinted, .sortedKeys])
        .write(to: iconSet.appendingPathComponent("Contents.json"))
}

if let logoURL {
    try! FileManager.default.createDirectory(at: logoURL.deletingLastPathComponent(), withIntermediateDirectories: true)
    try! render(1024).write(to: logoURL)
}

if let composerURL {
    // Icon Composer's canvas is the icon body itself (1024 px), so the mark is scaled up by 1024/824.
    let assets = composerURL.appendingPathComponent("Assets")
    try! FileManager.default.createDirectory(at: assets, withIntermediateDirectories: true)
    try! bitmap(1024) { drawMark(center: NSPoint(x: 512, y: 512), scale: 1024 * 1024 / 824) }
        .write(to: assets.appendingPathComponent("Mark.png"))
    func hex(_ c: NSColor) -> String {
        let s = c.usingColorSpace(.sRGB)!
        return String(format: "srgb:%.5f,%.5f,%.5f,1.00000", s.redComponent, s.greenComponent, s.blueComponent)
    }
    // Light: the logo's blue → violet. Dark: the same hues, deeper, so the mark still pops.
    let darkTop = rgb(49, 72, 200), darkBottom = rgb(76, 29, 149)
    let icon: [String: Any] = [
        "fill-specializations": [
            ["value": ["linear-gradient": [hex(blue), hex(violet)]]],
            ["appearance": "dark", "value": ["linear-gradient": [hex(darkTop), hex(darkBottom)]]],
        ],
        "groups": [[
            "layers": [["image-name": "Mark.png", "name": "Mark", "fill": "automatic", "glass": true]],
            "shadow": ["kind": "neutral", "opacity": 0.5],
            "translucency": ["enabled": false, "value": 0.5],
        ]],
        "supported-platforms": ["squares": "shared"],
    ]
    try! JSONSerialization.data(withJSONObject: icon, options: [.prettyPrinted, .sortedKeys])
        .write(to: composerURL.appendingPathComponent("icon.json"))
}

/// A Windows icon file: 32-bit bitmaps (what every reader of .ico understands), the 256 px one as a PNG.
func ico(_ sizes: [Int], _ png: (Int) -> Data) -> Data {
    func le(_ v: Int, _ bytes: Int) -> Data { Data((0..<bytes).map { UInt8((v >> (8 * $0)) & 0xFF) }) }
    func dib(_ px: Int) -> Data {
        let rep = NSBitmapImageRep(data: png(px))!
        // Header: the height counts the colours and the 1-bit mask; the mask stays empty, the alpha channel says it all.
        var d = le(40, 4) + le(px, 4) + le(px * 2, 4) + le(1, 2) + le(32, 2) + le(0, 4) + le(px * px * 4, 4) + le(0, 16)
        for y in (0..<px).reversed() {
            for x in 0..<px {
                let c = rep.colorAt(x: x, y: y)!
                d += Data([c.blueComponent, c.greenComponent, c.redComponent, c.alphaComponent].map { UInt8(($0 * 255).rounded()) })
            }
        }
        return d + Data(count: (px + 31) / 32 * 4 * px)
    }
    let images = sizes.map { $0 >= 256 ? png($0) : dib($0) }
    var file = le(0, 2) + le(1, 2) + le(sizes.count, 2)
    var at = 6 + 16 * sizes.count
    for (px, data) in zip(sizes, images) {
        file += le(px % 256, 1) + le(px % 256, 1) + le(0, 2) + le(1, 2) + le(32, 2) + le(data.count, 4) + le(at, 4)
        at += data.count
    }
    return images.reduce(file, +)
}

if let desktopURL {
    let margin: CGFloat = 36 // Room for the soft shadow, no more.
    let png = desktopURL.appendingPathComponent("src/main/resources/zentask.png")
    let windows = desktopURL.appendingPathComponent("packaging/zentask.ico")
    for file in [png, windows] {
        try! FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
    }
    try! render(512, margin: margin).write(to: png)
    try! ico([16, 20, 24, 32, 40, 48, 64, 128, 256]) { render($0, margin: margin) }.write(to: windows)
}
