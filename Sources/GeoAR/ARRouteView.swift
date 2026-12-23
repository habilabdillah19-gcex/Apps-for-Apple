import MapKit
import RealityKit
import SwiftUI

/// Camera view with the route drawn on the ground.
struct ARRouteView: View {
    @StateObject private var controller: ARRouteController
    let trip: ARTrip

    init(trip: ARTrip, color: PathColor) {
        _controller = StateObject(wrappedValue: ARRouteController(color: UIColor(color.color)))
        self.trip = trip
    }

    var body: some View {
        ZStack {
            ARContainer(controller: controller, trip: trip).ignoresSafeArea()
            LinearGradient(colors: [Theme.navy.opacity(0.7), .clear], startPoint: .top, endPoint: .bottom)
                .frame(height: 190)
                .frame(maxHeight: .infinity, alignment: .top)
                .ignoresSafeArea()
                .allowsHitTesting(false)
            // The top card already explains uncertain positions.
            if trip.guiding {
                if controller.mode == .full { ARLabels(controller: controller).ignoresSafeArea().allowsHitTesting(false) }
                guidance
            }
        }
        .onAppear { controller.start() }
        .onDisappear { controller.stop() }
    }

    @ViewBuilder private var guidance: some View {
        switch controller.mode {
        case .full:
            EmptyView()
        case .approximate:
            VStack(spacing: 8) {
                if let angle = controller.approximateAngle {
                    Image(systemName: "location.north.fill")
                        .font(.system(size: 64, weight: .bold))
                        .rotationEffect(.degrees(angle))
                    Text("Arah perkiraan").font(Theme.title(18, relativeTo: .headline))
                    Text("Lihat peta untuk jalur sebenarnya.").font(Theme.body(14, relativeTo: .footnote))
                } else {
                    Text("Arah belum pasti. Gunakan peta.").font(Theme.title(18, relativeTo: .headline))
                }
            }
            .foregroundStyle(Theme.yellow)
            .padding(20)
            .glassCard()
            .accessibilityElement(children: .combine)
        case .unavailable(let reason):
            Text(reason)
                .font(Theme.title(18, relativeTo: .headline))
                .foregroundStyle(Theme.yellow)
                .multilineTextAlignment(.center)
                .padding(20)
                .glassCard()
                .padding(.horizontal, 32)
        }
    }
}

struct ARContainer: UIViewRepresentable {
    let controller: ARRouteController
    let trip: ARTrip

    func makeUIView(context: Context) -> ARView { controller.view }
    func updateUIView(_ view: ARView, context: Context) { controller.update(trip) }
}

/// Bottom card over the camera: small while walking, with a mini map and more detail when standing still.
struct ARNavigationCard: View {
    @ObservedObject var navigation: NavigationSession
    let destination: String
    let route: MKRoute?
    let compact: Bool
    let showMap: () -> Void
    let keepWalking: () -> Void
    @Environment(\.verticalSizeClass) private var height

    var body: some View {
        VStack(alignment: .trailing, spacing: 12) {
            if !compact, height != .compact, let route { miniMap(route) }
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(navigation.remaining.map { "\(TravelFormat.distance($0)) lagi" } ?? "Memeriksa posisi…")
                            .font(Theme.title(24))
                        Text(destination).font(Theme.body()).lineLimit(compact ? 1 : 2)
                    }
                    Spacer(minLength: 0)
                    if compact {
                        mapButton.fixedSize()
                    } else if navigation.remaining != nil {
                        Text("\(TravelFormat.distance(navigation.covered)) dari \(TravelFormat.distance(navigation.total))")
                            .font(Theme.body(14, relativeTo: .subheadline))
                            .multilineTextAlignment(.trailing)
                    }
                }
                if navigation.total > 0 {
                    ProgressView(value: min(1, max(0, navigation.covered / navigation.total)))
                        .tint(Theme.mint)
                        .accessibilityLabel("Kemajuan perjalanan")
                }
                if !compact {
                    HStack(spacing: 12) {
                        mapButton
                        Button("Lanjut jalan", action: keepWalking).buttonStyle(PrimaryButtonStyle())
                    }
                    Text("Posisi AR adalah perkiraan. Perhatikan jalan dan sekitar.")
                        .font(Theme.body(13, relativeTo: .footnote))
                }
            }
            .foregroundStyle(Theme.text)
            .padding(.horizontal, 20)
            .padding(.vertical, 16)
            .glassCard()
        }
        .padding(12)
    }

    private var mapButton: some View {
        Button("Peta", action: showMap)
            .buttonStyle(SecondaryButtonStyle())
            .accessibilityLabel("Kembali ke peta")
    }

    private func miniMap(_ route: MKRoute) -> some View {
        Map(initialPosition: .userLocation(followsHeading: true, fallback: .automatic),
            bounds: MapCameraBounds(maximumDistance: 500), interactionModes: []) {
            UserAnnotation()
            MapPolyline(route.polyline).stroke(Theme.arMint, lineWidth: 5)
        }
        .mapControlVisibility(.hidden)
        .frame(width: 112, height: 112)
        .clipShape(Circle())
        .overlay(Circle().strokeBorder(Theme.text.opacity(0.18), lineWidth: 1))
        .accessibilityLabel("Peta mini")
    }
}
