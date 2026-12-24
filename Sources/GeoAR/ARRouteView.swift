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

/// ARView can miss the new size when the phone turns: its drawing layer then stays as wide as before, with a blank
/// area beside it. It takes over the next change of size after the turn, so a layer that is behind gets one.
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
        guard content.frame != bounds else { return }
        content.frame = bounds
        catchUp(tries: 4)
    }

    private func catchUp(tries: Int) {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in
            guard let self, tries > 0, self.isBehind else { return }
            self.content.frame = self.bounds.insetBy(dx: 0, dy: 1)
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { [weak self] in
                guard let self else { return }
                self.content.frame = self.bounds
                self.catchUp(tries: tries - 1)
            }
        }
    }

    private var isBehind: Bool {
        (content.layer.sublayers ?? []).contains {
            $0 is CAMetalLayer && (abs($0.frame.width - bounds.width) > 2 || abs($0.frame.height - bounds.height) > 2)
        }
    }
}
