import RealityKit
import SwiftUI

/// Camera view with the route in 3D on the street.
struct ARRouteView: View {
    @StateObject private var controller: ARRouteController
    let trip: ARTrip
    let navigation: NavigationSession
    let content: ARHudContent

    init(trip: ARTrip, color: PathColor, navigation: NavigationSession, content: ARHudContent) {
        _controller = StateObject(wrappedValue: ARRouteController(color: UIColor(color.color), driving: trip.driving))
        self.trip = trip
        self.navigation = navigation
        self.content = content
    }

    var body: some View {
        ZStack {
            ARContainer(controller: controller, trip: trip).ignoresSafeArea()
            ARFades()
            if trip.guiding {
                ARLabels(controller: controller).ignoresSafeArea().allowsHitTesting(false)
                if controller.mode == .approximate, let angle = controller.approximateAngle {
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

    func makeUIView(context: Context) -> ARHostView { ARHostView(controller.view) }
    func updateUIView(_ view: ARHostView, context: Context) { controller.update(trip) }
}

/// Turning the phone while the camera is open leaves RealityKit drawing at the old size, with a blank area beside it.
/// Putting the view in again makes it start over at the new size.
final class ARHostView: UIView {
    private let content: ARView

    init(_ content: ARView) {
        self.content = content
        super.init(frame: .zero)
        addSubview(content)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

    override func layoutSubviews() {
        super.layoutSubviews()
        guard content.frame.size != bounds.size else { return }
        let isTurned = !content.frame.isEmpty
        if isTurned { content.removeFromSuperview() }
        content.frame = bounds
        if isTurned { addSubview(content) }
    }
}
