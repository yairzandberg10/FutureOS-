import SwiftUI

/// The studio of the new phone's first setup, the same as the Android app (ui/Style.kt):
/// a bright room, black words, and red only for light and progress.
enum Ink {
    static let room = Color(red: 0xE4 / 255, green: 0xE5 / 255, blue: 0xE8 / 255)
    static let text = Color(red: 0x12 / 255, green: 0x12 / 255, blue: 0x14 / 255)
    static let muted = text.opacity(0.6)
    static let tile = Color.white.opacity(0.72)
    static let red = Color(red: 1, green: 0x34 / 255, blue: 0x34 / 255)
    /// Red for words: the brand red alone is too pale to read on the bright room.
    static let redText = Color(red: 0xC8 / 255, green: 0x1E / 255, blue: 0x1E / 255)
}

extension Font {
    static func heavy(_ size: CGFloat) -> Font { .custom("Heebo-ExtraBold", size: size, relativeTo: .largeTitle) }
    static let pageTitle = heavy(44)
    static let number = heavy(34)
    static let copy = Font.custom("Heebo-Medium", size: 19, relativeTo: .body)
    static let row = Font.custom("Heebo-Bold", size: 19, relativeTo: .body)
    static let small = Font.custom("Heebo-Medium", size: 15, relativeTo: .footnote)
    static let action = Font.custom("Heebo-Bold", size: 20, relativeTo: .body)
}

/// Comes up into place, a moment after the one before it.
private struct Arrive: ViewModifier {
    let order: Int
    @State private var here = false
    @Environment(\.accessibilityReduceMotion) private var still
    func body(content: Content) -> some View {
        content.opacity(here || still ? 1 : 0).offset(y: here || still ? 0 : 36)
            .onAppear { withAnimation(.spring(response: 0.5, dampingFraction: 0.86).delay(Double(order) * 0.045)) { here = true } }
    }
}

extension View {
    func arrive(_ order: Int = 0) -> some View { modifier(Arrive(order: order)) }
}

/// The empty room behind every screen.
struct Room: View {
    var picture = "StudioBack"
    var body: some View {
        Ink.room.overlay(Image(picture).resizable().scaledToFill()).clipped().ignoresSafeArea().accessibilityHidden(true)
    }
}

/// One big line at the top, what belongs to it, and the actions always in reach at the bottom.
struct Page<Content: View, Actions: View>: View {
    let title: String
    var picture = "StudioBack"
    var titleSize: CGFloat = 44
    @ViewBuilder var content: Content
    @ViewBuilder var actions: Actions

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 0) {
                    // Heebo's own lines stand far apart, so a title of two lines is two texts pulled together.
                    VStack(alignment: .leading, spacing: -0.4 * titleSize) {
                        ForEach(NSLocalizedString(title, comment: "").components(separatedBy: "\n"), id: \.self) {
                            Text(verbatim: $0).font(.heavy(titleSize)).tracking(-0.02 * titleSize).lineLimit(1).minimumScaleFactor(0.6)
                        }
                    }
                    .foregroundColor(Ink.text).padding(.top, 20).padding(.bottom, 12).accessibilityElement(children: .combine).accessibilityAddTraits(.isHeader).arrive()
                    content
                    Color.clear.frame(height: 28)
                }.frame(maxWidth: .infinity, alignment: .leading)
            }
            // What goes on below the buttons fades out instead of being cut.
            .mask(VStack(spacing: 0) { Color.black; LinearGradient(colors: [.black, .clear], startPoint: .top, endPoint: .bottom).frame(height: 28) })
            VStack(spacing: 8) { actions }.padding(.top, 4).padding(.bottom, 8)
        }
        .padding(.horizontal, 24)
        .background(Room(picture: picture))
    }
}

private struct Pill: ButtonStyle {
    let fill: Color
    let ink: Color
    @Environment(\.isEnabled) private var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.action).foregroundColor(ink).multilineTextAlignment(.center).padding(.horizontal, 20).frame(maxWidth: .infinity, minHeight: 60)
            .background(fill.opacity(enabled ? 1 : 0.3), in: Capsule()).contentShape(Capsule())
            .scaleEffect(configuration.isPressed ? 0.96 : 1).animation(.spring(response: 0.25, dampingFraction: 0.7), value: configuration.isPressed)
    }
}

extension View {
    func primary() -> some View { buttonStyle(Pill(fill: Ink.text, ink: .white)) }
    func light() -> some View { buttonStyle(Pill(fill: .white, ink: Ink.text)) }
    func quiet() -> some View { buttonStyle(Pill(fill: .clear, ink: Ink.text)) }
}

struct Para: View {
    let text: LocalizedStringKey
    init(_ text: LocalizedStringKey) { self.text = text }
    var body: some View { Text(text).font(.copy).lineSpacing(3).foregroundColor(Ink.muted).fixedSize(horizontal: false, vertical: true) }
}
