import RealityKit
import SwiftUI

/// Camera view with the route in 3D on the street.
struct ARRouteView: View {
    @StateObject private var controller: ARRouteController
    let trip: ARTrip
    let navigation: NavigationSession
    let content: ARHudContent

    init(trip: ARTrip, color: PathColor, navigation: NavigationSession, content: ARHudContent) {
        _controller = StateObject(wrappedValue: ARRouteController(color: UIColor(color.color)))
        self.trip = trip
        self.navigation = navigation
        self.content = content
    }

    var body: some View {
        ZStack {
            ARContainer(controller: controller, trip: trip).ignoresSafeArea()
            ARFades()
            if trip.guiding {
                if controller.mode == .full {
                    ARLabels(controller: controller).ignoresSafeArea().allowsHitTesting(false)
                } else if controller.mode == .approximate, let angle = controller.approximateAngle {
                    ARApproximateBadge(angle: angle, accuracy: content.accuracy)
                }
            }
            ARHud(navigation: navigation, controller: controller, trip: trip, content: content)
        }
        .onAppear { controller.start() }
        .onDisappear { controller.stop() }
    }
}

struct ARContainer: UIViewRepresentable {
    let controller: ARRouteController
    let trip: ARTrip

    func makeUIView(context: Context) -> ARView { controller.view }
    func updateUIView(_ view: ARView, context: Context) { controller.update(trip) }
}
