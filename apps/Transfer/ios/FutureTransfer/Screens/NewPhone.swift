import SwiftUI

/// The new phone with its screen on. `kind` is what is on its way into it, drawn as small tiles
/// that rise from below and shrink into the display.
struct NewPhone: View {
    var kind: Kind?
    @Environment(\.accessibilityReduceMotion) private var still
    private let started = Date()
    /// The display inside StudioPhone.png, as parts of the picture.
    private static let display = CGRect(x: 18.2 / 198, y: 28.8 / 479, width: 161.2 / 198, height: 241.9 / 479)
    private static let wallpaper = Gradient(stops: [
        .init(color: Color(red: 0.937, green: 0.714, blue: 0.788), location: 0), .init(color: Color(red: 0.867, green: 0.565, blue: 0.659), location: 0.4),
        .init(color: Color(red: 0.541, green: 0.275, blue: 0.408), location: 0.72), .init(color: Color(red: 0.173, green: 0.090, blue: 0.275), location: 0.86),
        .init(color: Color(red: 0.106, green: 0.051, blue: 0.188), location: 1),
    ])

    var body: some View {
        TimelineView(.animation(minimumInterval: nil, paused: kind == nil || still)) { time in
            Canvas { g, size in
                let h = min(size.height * 0.74, size.width * 1.7), w = h * 198 / 479, left = (size.width - w) / 2
                g.draw(Image("StudioPhone"), in: CGRect(x: left, y: 0, width: w, height: h))
                let d = Self.display
                let box = CGRect(x: left + w * d.minX, y: h * d.minY, width: w * d.width, height: h * d.height)
                g.fill(Path(roundedRect: box, cornerRadius: w * 0.02), with: .linearGradient(Self.wallpaper, startPoint: box.origin, endPoint: CGPoint(x: box.minX, y: box.maxY)))
                guard let kind, !still else { return }
                let t = time.date.timeIntervalSince(started), to = CGPoint(x: box.midX, y: box.minY + box.height * 0.55), z: CGFloat = 58
                for i in 0 ..< 16 {
                    let q = (t * 0.42 + Double(i) / 16).truncatingRemainder(dividingBy: 1), r = Self.random(i + 3)
                    let ease = q * q * (3 - 2 * q), rise = pow(q, 0.8)
                    let x = (0.06 + 0.88 * r) * size.width * (1 - ease) + to.x * ease
                    let y = (size.height - z * 0.6) * (1 - rise) + to.y * rise
                    var layer = g
                    layer.opacity = min(q * 6, 1) * min((1 - q) * 7, 1)
                    layer.translateBy(x: x, y: y)
                    layer.rotate(by: .degrees((r - 0.5) * 30 * (1 - q)))
                    let s = z * (1.05 - 0.73 * ease)
                    layer.scaleBy(x: s, y: s)
                    Tile.draw(kind, i, in: &layer)
                }
            }
        }
        // The picture isn't a mirror image in Hebrew.
        .environment(\.layoutDirection, .leftToRight).accessibilityHidden(true)
    }

    private static func random(_ i: Int) -> Double { let x = abs(sin(Double(i) * 127.1 + 3) * 4375.85); return x - floor(x) }
}

/// Small drawings of what moves, in a square of one point around the middle.
private enum Tile {
    static let ink = Ink.text
    static let faces: [Color] = [grey(0x2A), grey(0x6B), grey(0xD9), Ink.red, grey(0x47), grey(0x9A)]
    static let letters = Array("משדנארלי").map(String.init)
    static let views: [[Int]] = [
        [0x8EC5E8, 0xF3D9B0, 0x5D7F95, 0x2C4A5C], [0xF6B98A, 0xFBE3C0, 0xB5584A, 0x5A2B3C], [0xBFE0C8, 0xEEF6DF, 0x5F9A6C, 0x2B5540],
        [0xD8D3EA, 0xF7E6EA, 0x8A7BB0, 0x463A6B], [0xFFD98F, 0xFFF1CF, 0xE08A3C, 0x8A4A22], [0xA9D6DD, 0xE9F5F2, 0x3F8B98, 0x1D4B58],
    ]

    static func grey(_ v: Int) -> Color { Color(red: Double(v) / 255, green: Double(v) / 255, blue: Double(v + 4) / 255) }
    static func color(_ v: Int) -> Color { Color(red: Double(v >> 16 & 255) / 255, green: Double(v >> 8 & 255) / 255, blue: Double(v & 255) / 255) }
    static func rect(_ x: Double, _ y: Double, _ w: Double, _ h: Double) -> CGRect { CGRect(x: x - 0.5, y: y - 0.5, width: w, height: h) }

    static func draw(_ kind: Kind, _ i: Int, in g: inout GraphicsContext) {
        let all = rect(0, 0, 1, 1)
        if kind == .contacts {
            g.fill(Path(ellipseIn: all), with: .color(faces[i % 6]))
            // Letters are laid out in points, so they are drawn large and scaled with the rest.
            var t = g; t.scaleBy(x: 0.01, y: 0.01)
            t.draw(Text(letters[i % letters.count]).font(.custom("Heebo-Bold", fixedSize: 52)).foregroundColor(i % 6 == 2 ? ink : .white), at: .zero)
            return
        }
        g.clip(to: Path(roundedRect: all, cornerRadius: 0.2))
        switch kind {
        case .photos, .videos:
            let v = views[(i + (kind == .videos ? 3 : 0)) % 6]
            g.fill(Path(all), with: .linearGradient(Gradient(colors: [color(v[0]), color(v[1])]), startPoint: CGPoint(x: 0, y: -0.5), endPoint: CGPoint(x: 0, y: 0.12)))
            g.fill(Path(ellipseIn: rect(0.2 + 0.09 * Double(i % 6), 0.18, 0.15, 0.15)), with: .color(.white.opacity(0.9)))
            for j in 0 ... 1 {
                let y = 0.08 + 0.17 * Double(j), k = Double(i % 4) * 0.04
                var p = Path()
                p.move(to: CGPoint(x: -0.5, y: 0.5)); p.addLine(to: CGPoint(x: -0.5, y: y + k))
                p.addCurve(to: CGPoint(x: 0.5, y: y - k / 2), control1: CGPoint(x: -0.2, y: y - 0.16 + k), control2: CGPoint(x: 0.1, y: y + 0.18 - k))
                p.addLine(to: CGPoint(x: 0.5, y: 0.5)); p.closeSubpath()
                g.fill(p, with: .color(color(v[2 + j])))
            }
            if kind == .videos {
                g.fill(Path(ellipseIn: rect(0.25, 0.25, 0.5, 0.5)), with: .color(.black.opacity(0.4)))
                g.fill(Path { $0.move(to: CGPoint(x: -0.06, y: -0.12)); $0.addLine(to: CGPoint(x: 0.13, y: 0)); $0.addLine(to: CGPoint(x: -0.06, y: 0.12)); $0.closeSubpath() }, with: .color(.white))
            }
        case .music:
            let back = [Ink.red, grey(0x17), grey(0xF1), color(0xB3182C)][i % 4], note = i % 4 == 2 ? Ink.red : .white
            g.fill(Path(all), with: .color(back))
            g.fill(Path(ellipseIn: rect(0.25, 0.58, 0.27, 0.2)), with: .color(note))
            g.fill(Path(rect(0.47, 0.24, 0.055, 0.45)), with: .color(note))
            g.fill(Path { $0.move(to: CGPoint(x: -0.03, y: -0.26)); $0.addLine(to: CGPoint(x: 0.22, y: -0.2)); $0.addLine(to: CGPoint(x: 0.22, y: -0.08)); $0.addLine(to: CGPoint(x: -0.03, y: -0.14)); $0.closeSubpath() }, with: .color(note))
        case .calendar:
            g.fill(Path(all), with: .color(.white))
            g.fill(Path(rect(0, 0, 1, 0.26)), with: .color(Ink.red))
            var t = g; t.scaleBy(x: 0.01, y: 0.01)
            t.draw(Text(verbatim: "\(i * 5 % 28 + 1)").font(.custom("Heebo-Bold", fixedSize: 50)).foregroundColor(ink), at: CGPoint(x: 0, y: 13))
        case .settings:
            g.fill(Path(all), with: .color(grey(0xE9)))
            for (y, x) in [(0.36, 0.62), (0.64, 0.38)] {
                g.fill(Path(roundedRect: rect(0.2, y - 0.03, 0.6, 0.06), cornerRadius: 0.03), with: .color(ink))
                g.fill(Path(ellipseIn: rect(x - 0.1, y - 0.1, 0.2, 0.2)), with: .color(Ink.red))
            }
        default:
            g.fill(Path(all), with: .color(i % 2 == 0 ? .white : grey(0xD9)))
            for j in 0 ... 3 { let x = j == 3 ? 0.5 : 0.24; g.fill(Path(roundedRect: rect(x, 0.26 + 0.14 * Double(j), 0.76 - x, 0.06), cornerRadius: 0.03), with: .color(ink)) }
        }
    }
}
