import SwiftUI

/// The same tokens as the Android app (ui/Style.kt): black, one surface step, red for the one action.
enum Ink {
    static let surface = Color(red: 0x1C / 255, green: 0x1C / 255, blue: 0x1E / 255)
    static let muted = Color.white.opacity(0.6)
    static let line = Color.white.opacity(0.12)
    static let red = Color(red: 1, green: 0x34 / 255, blue: 0x34 / 255)
    static let green = Color(red: 0x32 / 255, green: 0xD7 / 255, blue: 0x4B / 255)
}

extension Font {
    static let pageTitle = Font.custom("Heebo-Bold", size: 34, relativeTo: .largeTitle)
    static let copy = Font.custom("Heebo-Regular", size: 17, relativeTo: .body)
    static let row = Font.custom("Heebo-Medium", size: 18, relativeTo: .body)
    static let small = Font.custom("Heebo-Regular", size: 14, relativeTo: .footnote)
    static let action = Font.custom("Heebo-Bold", size: 18, relativeTo: .body)
}

/// Title at the top, content that scrolls, and the actions always in reach at the bottom.
struct Page<Content: View, Actions: View>: View {
    let title: LocalizedStringKey
    @ViewBuilder var content: Content
    @ViewBuilder var actions: Actions

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Text(title).font(.pageTitle).foregroundColor(.white).padding(.top, 32).padding(.bottom, 12).accessibilityAddTraits(.isHeader)
                    content
                }.frame(maxWidth: .infinity, alignment: .leading)
            }
            VStack(spacing: 8) { actions }.padding(.top, 12).padding(.bottom, 8)
        }
        .padding(.horizontal, 24)
        .background(Color.black.ignoresSafeArea())
        .preferredColorScheme(.dark)
    }
}

struct Primary: ButtonStyle {
    @Environment(\.isEnabled) private var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.action).foregroundColor(.white.opacity(enabled ? 1 : 0.6)).frame(maxWidth: .infinity, minHeight: 56)
            .background(Ink.red.opacity(enabled ? (configuration.isPressed ? 0.8 : 1) : 0.35), in: Capsule())
    }
}

struct Quiet: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.action).foregroundColor(.white.opacity(configuration.isPressed ? 0.6 : 1)).frame(maxWidth: .infinity, minHeight: 56).contentShape(Rectangle())
    }
}

struct Body: View {
    let text: LocalizedStringKey
    init(_ text: LocalizedStringKey) { self.text = text }
    var body: some View { Text(text).font(.copy).lineSpacing(4).foregroundColor(Ink.muted).fixedSize(horizontal: false, vertical: true) }
}

struct Line: View { var body: some View { Rectangle().fill(Ink.line).frame(height: 1) } }
