#if targetEnvironment(simulator)
import RealityKit
import UIKit

/// The simulator has no camera, so an invented street at dusk stands in for the picture.
/// Never part of the app on a device. The buildings are not real places.
/// With GEOAR_SIM_WALK set to a folder of rendered frames, a walk through a photographed street is shown instead.
@MainActor
final class SimulatedStreet {
    let root = Entity()
    private let city = Entity()
    private let sky = ModelEntity()
    private var random = SeededRandom()

    /// A walk toward Tugu Kujang, rendered from one photo by Showcase/scene.py. Every frame is the view
    /// `step` meters further along the straight path. The values match Showcase/frames.py.
    struct Walk {
        /// Focal length and vanishing point of the path in pixels, and the window of the frame around it.
        static let focal: Float = 716, centerX: Float = 235, centerY: Float = 458, distance: Float = 160
        static let left: Float = 40, top: Float = -15, size = SIMD2<Float>(860, 1360)
        static let first = -4.0, last = 22.0, step = 0.05
        /// One meter in the photo is a little shorter than a real one.
        static let meter = 1.5 / 1.45
        static let pitch: Float = 0.149, fieldOfView: Float = 72
        /// Where the monument stands, in meters ahead of the photographer and to the right of the path.
        static let landmark = RoutePoint(x: 13.2, y: 47.6)
        /// Meters walked when the camera opens and when the trip ends.
        static let opening = -3.0, arrival = 21.0, corner = 15.0
        /// The video plays the recording faster, so that the slow simulator still gives a smooth picture.
        static let slowdown = ProcessInfo.processInfo.environment["GEOAR_SIM_SLOW"].flatMap(Double.init) ?? 1

        let folder: URL
        let entity: ModelEntity
        let texture: TextureResource

        /// The monument seen from `walked` meters along the path: ahead and to the right.
        static func view(_ walked: Double) -> (ahead: Double, right: Double) { (landmark.y - walked, landmark.x) }
        static func bearing(_ walked: Double) -> Double { atan2(view(walked).right, view(walked).ahead) }

        static func frame(_ index: Int, in folder: URL) -> CGImage? {
            UIImage(contentsOfFile: folder.appendingPathComponent(String(format: "%04d.jpg", index)).path)?.cgImage
        }
    }
    let walk: Walk?
    private var shown = 0

    init() {
        walk = ProcessInfo.processInfo.environment["GEOAR_SIM_WALK"].map { URL(fileURLWithPath: $0) }.flatMap { folder in
            guard let image = Walk.frame(0, in: folder),
                  let texture = try? TextureResource.generate(from: image, options: Self.frameOptions) else { return nil }
            var material = UnlitMaterial()
            material.color = .init(tint: .white, texture: .init(texture))
            let size = Walk.size / Walk.focal * Walk.distance
            return Walk(folder: folder, entity: ModelEntity(mesh: .generatePlane(width: size.x, height: size.y), materials: [material]), texture: texture)
        }
        if let walk {
            root.addChild(walk.entity)
            return
        }
        root.addChild(city)
        root.addChild(sky)
        if let image = Self.gradient([(0, 0x141A3C), (0.36, 0x2C2F63), (0.47, 0x9A5A86), (0.5, 0xF0A07A), (0.52, 0x23263F), (1, 0x1B1E30)]) {
            sky.model = ModelComponent(mesh: .generateSphere(radius: 400), materials: [Self.material(image)])
            sky.scale = [-1, 1, 1]
        }
    }

    private static let frameOptions = TextureResource.CreateOptions(semantic: .color, mipmapsMode: .none)

    /// `axis` is the direction of the path, and `walked` the distance along it in meters.
    func follow(_ position: SIMD3<Float>, axis: SIMD2<Float>, walked: Double) {
        guard let walk else {
            sky.setPosition(position, relativeTo: nil)
            return
        }
        let at = min(max(walked / Walk.meter, Walk.first), Walk.last)
        let index = Int(((at - Walk.first) / Walk.step).rounded())
        if index != shown, let image = Walk.frame(index, in: walk.folder) {
            shown = index
            try? walk.texture.replace(withImage: image, options: Self.frameOptions)
        }
        let scale = Walk.distance / Walk.focal
        let right = (Walk.left + Walk.size.x / 2 - Walk.centerX) * scale, up = (Walk.centerY - Walk.top - Walk.size.y / 2) * scale
        let place = SIMD3(position.x + axis.x * Walk.distance - axis.y * right, position.y + up,
                          position.z + axis.y * Walk.distance + axis.x * right)
        walk.entity.setPosition(place, relativeTo: nil)
        walk.entity.setOrientation(simd_quatf(angle: atan2(-axis.x, -axis.y), axis: [0, 1, 0]), relativeTo: nil)
    }

    /// Coordinates are relative to `origin`. Without a route the user stands on a crossing.
    func build(_ route: RouteProgress, origin: RoutePoint) {
        guard walk == nil else { return }
        city.children.removeAll()
        random = SeededRandom()
        let ground = ModelEntity(mesh: .generatePlane(width: 900, depth: 900), materials: [Self.color(0x262A42)])
        ground.position.y = -0.06
        city.addChild(ground)
        let facades = (0..<4).compactMap { _ in facade() }
        guard !facades.isEmpty else { return }

        if route.total < 1 {
            for i in -5..<5 {
                for j in -5..<5 {
                    building(at: [Float(i) * 30 + 15, Float(j) * 30 + 15], angle: 0, facades)
                }
            }
            return
        }
        if let road = ARMeshes.ribbon(route: route, from: 0, to: route.total, width: 7, origin: origin) {
            let entity = ModelEntity(mesh: road, materials: [Self.color(0x3A3F5C)])
            entity.position.y = -0.03
            city.addChild(entity)
        }
        let line = stride(from: 0, through: route.total, by: 3).compactMap { route.point(at: $0) }
        var used: [RoutePoint] = []
        for at in stride(from: 4.0, to: route.total, by: 6) {
            guard let p = route.point(at: at), let d = route.tangent(at: at) else { continue }
            let angle = Float(atan2(-d.x, -d.y))
            for side in [-1.0, 1.0] {
                let spot = RoutePoint(x: p.x - d.y * side * 15, y: p.y + d.x * side * 15)
                if !line.contains(where: { $0.distance(to: spot) < 13 }), !used.contains(where: { $0.distance(to: spot) < 15 }) {
                    used.append(spot)
                    building(at: [Float(spot.x - origin.x), Float(spot.y - origin.y)], angle: angle, facades)
                }
                let pole = RoutePoint(x: p.x - d.y * side * 4.4, y: p.y + d.x * side * 4.4)
                if Int(at / 6) % 3 == (side < 0 ? 0 : 1), !line.contains(where: { $0.distance(to: pole) < 4 }) {
                    lamp(at: [Float(pole.x - origin.x), Float(pole.y - origin.y)])
                }
            }
        }
    }

    private func building(at spot: SIMD2<Float>, angle: Float, _ facades: [(UnlitMaterial, UnlitMaterial)]) {
        let height = Float.random(in: 7...20, using: &random)
        let mesh = MeshResource.generateBox(width: 13, height: height, depth: 13, cornerRadius: 0, splitFaces: true)
        let (front, side) = facades[Int.random(in: 0..<facades.count, using: &random)]
        let roof = Self.color(0x1C2038)
        let entity = ModelEntity(mesh: mesh, materials: [front, roof, front, roof, side, side])
        entity.position = [spot.x, height / 2 - 0.05, spot.y]
        entity.orientation = simd_quatf(angle: angle, axis: [0, 1, 0])
        city.addChild(entity)
    }

    private func lamp(at spot: SIMD2<Float>) {
        let pole = ModelEntity(mesh: .generateBox(width: 0.12, height: 4.6, depth: 0.12), materials: [Self.color(0x14172A)])
        pole.position = [spot.x, 2.3, spot.y]
        let light = ModelEntity(mesh: .generateSphere(radius: 0.24), materials: [Self.color(0xFFE2A8)])
        light.position.y = 2.4
        pole.addChild(light)
        city.addChild(pole)
    }

    /// A wall with some windows lit, in a brighter and a darker version.
    private func facade() -> (UnlitMaterial, UnlitMaterial)? {
        let lit = (0..<48).map { _ in Int.random(in: 0..<10, using: &random) }
        let wall = [0x3A3F6B, 0x453C66, 0x34456B, 0x4A4560][Int.random(in: 0..<4, using: &random)]
        func image(_ shade: CGFloat) -> CGImage? {
            Self.draw(CGSize(width: 384, height: 512)) { context in
                Self.uiColor(wall, shade).setFill()
                context.fill(CGRect(x: 0, y: 0, width: 384, height: 512))
                for (i, value) in lit.enumerated() {
                    Self.uiColor(value < 3 ? 0xFFD08A : value == 3 ? 0x9FE8FF : 0x20243F, value < 4 ? 1 : shade).setFill()
                    UIBezierPath(roundedRect: CGRect(x: 18 + (i % 6) * 60, y: 20 + (i / 6) * 60, width: 40, height: 38), cornerRadius: 4).fill()
                }
            }
        }
        guard let bright = image(1), let dark = image(0.72) else { return nil }
        return (Self.material(bright), Self.material(dark))
    }

    private static func color(_ hex: Int) -> UnlitMaterial { UnlitMaterial(color: uiColor(hex, 1)) }

    private static func material(_ image: CGImage) -> UnlitMaterial {
        var material = UnlitMaterial()
        let texture = try? TextureResource.generate(from: image, options: .init(semantic: .color))
        material.color = .init(tint: .white, texture: texture.map { .init($0) })
        return material
    }

    private static func gradient(_ stops: [(CGFloat, Int)]) -> CGImage? {
        draw(CGSize(width: 16, height: 1024)) { context in
            let colors = stops.map { uiColor($0.1, 1).cgColor } as CFArray
            guard let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: stops.map(\.0)) else { return }
            context.drawLinearGradient(gradient, start: .zero, end: CGPoint(x: 0, y: 1024), options: [])
        }
    }

    private static func draw(_ size: CGSize, _ body: (CGContext) -> Void) -> CGImage? {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).image { body($0.cgContext) }.cgImage
    }

    private static func uiColor(_ hex: Int, _ shade: CGFloat) -> UIColor {
        UIColor(red: CGFloat(hex >> 16 & 255) / 255 * shade, green: CGFloat(hex >> 8 & 255) / 255 * shade,
                blue: CGFloat(hex & 255) / 255 * shade, alpha: 1)
    }
}

/// The same street every time, so screenshots can be compared.
private struct SeededRandom: RandomNumberGenerator {
    private var state: UInt64 = 7
    mutating func next() -> UInt64 {
        state &+= 0x9E3779B97F4A7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9
        z = (z ^ (z >> 27)) &* 0x94D049BB133111EB
        return z ^ (z >> 31)
    }
}
#endif
