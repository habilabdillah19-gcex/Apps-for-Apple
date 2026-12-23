import SwiftUI

/// Main sections. The bar is hidden while a route is open, so the map keeps its space.
enum AppTab: String, CaseIterable, Identifiable {
    case map = "Peta", explore = "Jelajah", trips = "Perjalanan", journal = "Jurnal"
    var id: String { rawValue }

    var symbol: String {
        switch self {
        case .map: "map"
        case .explore: "binoculars"
        case .trips: "point.topleft.down.to.point.bottomright.curvepath"
        case .journal: "book"
        }
    }
}

struct AppTabBar: View {
    let selected: AppTab
    let select: (AppTab) -> Void

    var body: some View {
        HStack(spacing: 4) {
            ForEach(AppTab.allCases.filter { $0 != .explore || ARRouteController.isSupported }) { tab in
                let active = tab == selected
                Button { select(tab) } label: {
                    VStack(spacing: 3) {
                        Image(systemName: tab.symbol)
                            .symbolVariant(active && tab != .trips ? .fill : .none)
                            .font(.system(size: 18, weight: .medium))
                            .frame(height: 22)
                        Text(tab.rawValue).font(Theme.body(12, bold: active, relativeTo: .caption)).lineLimit(1)
                    }
                    .foregroundStyle(active ? Theme.mint : Theme.text)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .background(active ? Theme.mint.opacity(0.16) : .clear, in: Capsule())
                    .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .padding(5)
        .glassCard(radius: 31)
        .padding(.horizontal, 12)
        .padding(.bottom, 6)
    }
}
