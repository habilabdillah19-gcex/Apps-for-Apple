import ARKit
import RealityKit
import SwiftUI

struct ARSceneView: UIViewRepresentable {
    func makeUIView(context: Context) -> ARView {
        let view = ARView(frame: .zero)
        let configuration = ARWorldTrackingConfiguration()
        configuration.planeDetection = [.horizontal]
        view.session.run(configuration)

        // Penanda demonstrasi lokal. Belum terikat ke koordinat GPS.
        let marker = ModelEntity(
            mesh: .generateBox(size: 0.18),
            materials: [SimpleMaterial(color: .cyan, isMetallic: false)]
        )
        let anchor = AnchorEntity(world: [0, 0, -1.5])
        anchor.addChild(marker)
        view.scene.addAnchor(anchor)

        return view
    }

    func updateUIView(_ uiView: ARView, context: Context) {}

    static func dismantleUIView(_ uiView: ARView, coordinator: ()) {
        uiView.session.pause()
    }
}
