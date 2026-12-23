import SwiftUI

/// Light or dark look, chosen by the user or taken from iOS.
enum Appearance: String, CaseIterable, Identifiable {
    case system = "Ikuti sistem", light = "Terang", dark = "Gelap"
    static let key = "geoar.appearance"
    var id: String { rawValue }

    private var style: UIUserInterfaceStyle {
        switch self {
        case .system: .unspecified
        case .light: .light
        case .dark: .dark
        }
    }

    /// Set on the window, because `preferredColorScheme(nil)` does not return to the system style.
    /// The camera view is always dark so its cards stay readable over the street.
    @MainActor
    func apply(overCamera: Bool) {
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
            for window in scene.windows { window.overrideUserInterfaceStyle = overCamera ? .dark : style }
        }
    }
}
