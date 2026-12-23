import CoreText
import SwiftUI

/// Visual language shared with Map.AR Android: navy, mint, magenta for destinations,
/// yellow only for uncertain positions, and rounded translucent cards.
enum Theme {
    static let navy = Color(red: 16 / 255, green: 21 / 255, blue: 29 / 255)
    static let mint = Color(red: 82 / 255, green: 1, blue: 192 / 255)
    static let magenta = Color(red: 1, green: 79 / 255, blue: 139 / 255)
    static let yellow = Color(red: 1, green: 217 / 255, blue: 138 / 255)
    static let text = Color(red: 234 / 255, green: 244 / 255, blue: 242 / 255)
    static let onMint = Color(red: 11 / 255, green: 26 / 255, blue: 22 / 255)
    static let danger = Color(red: 1, green: 158 / 255, blue: 158 / 255)

    static func title(_ size: CGFloat, relativeTo style: Font.TextStyle = .title2) -> Font {
        .custom("Quicksand-Bold", size: size, relativeTo: style)
    }

    static func body(_ size: CGFloat = 15, bold: Bool = false, relativeTo style: Font.TextStyle = .body) -> Font {
        .custom(bold ? "Inter-Bold" : "Inter-Regular", size: size, relativeTo: style)
    }

    static func registerFonts() {
        for name in ["Quicksand-Bold", "Inter-Regular", "Inter-Bold"] {
            guard let url = Bundle.main.url(forResource: name, withExtension: "ttf") else { continue }
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        }
    }
}

private struct GlassCard: ViewModifier {
    let radius: CGFloat
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        content
            .background(Theme.navy.opacity(reduceTransparency ? 1 : 0.56), in: shape)
            .background(.ultraThinMaterial, in: shape)
            .overlay(shape.strokeBorder(Theme.text.opacity(0.18), lineWidth: 1))
    }
}

extension View {
    func glassCard(radius: CGFloat = 28) -> some View { modifier(GlassCard(radius: radius)) }

    /// Navy list background for sheets.
    func sheetStyle() -> some View {
        font(Theme.body())
            .scrollContentBackground(.hidden)
            .background(Theme.navy)
            .tint(Theme.mint)
            .preferredColorScheme(.dark)
    }
}

struct PrimaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Theme.title(18, relativeTo: .headline))
            .foregroundStyle(Theme.onMint)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(Theme.mint.opacity(configuration.isPressed ? 0.75 : 1), in: Capsule())
    }
}

struct SecondaryButtonStyle: ButtonStyle {
    var color = Theme.text
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Theme.body(15, bold: true, relativeTo: .subheadline))
            .foregroundStyle(color)
            .lineLimit(1)
            .fixedSize()
            .padding(.horizontal, 18)
            .frame(minHeight: 48)
            .background(Theme.text.opacity(configuration.isPressed ? 0.3 : 0.18), in: Capsule())
    }
}

/// Round 48 pt icon button that floats above the map.
struct MapButton: View {
    let symbol: String
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 19, weight: .medium))
                .foregroundStyle(Theme.text)
                .frame(width: 48, height: 48)
                .glassCard(radius: 24)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}
