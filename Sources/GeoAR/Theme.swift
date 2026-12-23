import CoreText
import SwiftUI

/// Visual language shared with Map.AR Android: navy, mint, magenta for destinations,
/// yellow only for uncertain positions, and rounded translucent cards.
/// The light variants are darker shades of the same hues, so text keeps its contrast.
enum Theme {
    static let navy = adaptive(light: 0xF4F7F9, dark: 0x10151D)
    static let mint = adaptive(light: 0x06755A, dark: 0x52FFC0)
    static let magenta = adaptive(light: 0xC2185B, dark: 0xFF4F8B)
    static let yellow = adaptive(light: 0x7A5200, dark: 0xFFD98A)
    static let text = adaptive(light: 0x141C26, dark: 0xEAF4F2)
    static let onMint = adaptive(light: 0xFFFFFF, dark: 0x0B1A16)
    static let danger = adaptive(light: 0xB3261E, dark: 0xFF9E9E)

    /// Fixed colors for the camera scene, which looks the same in both themes.
    static let arMint = Color(uiColor: rgb(0x52FFC0))
    static let deepMint = Color(uiColor: rgb(0x06755A))
    static let arMagenta = Color(uiColor: rgb(0xFF4F8B))
    static let ink = Color(uiColor: rgb(0x10151D))

    private static func adaptive(light: Int, dark: Int) -> Color {
        Color(uiColor: UIColor { rgb($0.userInterfaceStyle == .dark ? dark : light) })
    }

    private static func rgb(_ hex: Int) -> UIColor {
        UIColor(red: CGFloat(hex >> 16 & 255) / 255, green: CGFloat(hex >> 8 & 255) / 255,
                blue: CGFloat(hex & 255) / 255, alpha: 1)
    }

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
    @Environment(\.colorScheme) private var scheme

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        content
            .background(Theme.navy.opacity(reduceTransparency ? 1 : scheme == .dark ? 0.56 : 0.72), in: shape)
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
        Button(action: action) { Self.icon(symbol) }
            .buttonStyle(.plain)
            .accessibilityLabel(label)
    }

    static func icon(_ symbol: String) -> some View {
        Image(systemName: symbol)
            .font(.system(size: 19, weight: .medium))
            .foregroundStyle(Theme.text)
            .frame(width: 48, height: 48)
            .glassCard(radius: 24)
    }
}
