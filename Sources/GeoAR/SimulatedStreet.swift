#if targetEnvironment(simulator)
import RealityKit
import UIKit

/// The simulator has no camera, so an invented street at dusk stands in for the picture.
/// Never part of the app on a device. The buildings are not real places.
/// With GEOAR_SIM_PHOTO set to an image file, that photo of a real street is shown instead.
@MainActor
final class SimulatedStreet {
    let root = Entity()
    private let city = Entity()
    private let sky = ModelEntity()
    private var random = SeededRandom()

    /// How the photo was taken: focal length and vanishing point of the path, in pixels.
    struct Photo {
        static let focal: Float = 716, centerX: Float = 235, centerY: Float = 458, distance: Float = 160
        /// The camera looks slightly right of and below the vanishing point, so the photo fills the screen.
        static let yaw: Float = 0.125, pitch: Float = 0.149, fieldOfView: Float = 72
        /// Bearing of the landmark in the photo, right of the path.
        static let landmark = 0.265
        let size: SIMD2<Float>
        let entity: ModelEntity
    }
    let photo: Photo?

    init() {
        photo = ProcessInfo.processInfo.environment["GEOAR_SIM_PHOTO"].flatMap { UIImage(contentsOfFile: $0)?.cgImage }.map { image in
            let size = SIMD2(Float(image.width), Float(image.height)) / Photo.focal * Photo.distance
            return Photo(size: SIMD2(Float(image.width), Float(image.height)),
                         entity: ModelEntity(mesh: .generatePlane(width: size.x, height: size.y), materials: [Self.material(image)]))
        }
        if let photo {
            root.addChild(photo.entity)
            return
        }
        root.addChild(city)
        root.addChild(sky)
        if let image = Self.gradient([(0, 0x141A3C), (0.36, 0x2C2F63), (0.47, 0x9A5A86), (0.5, 0xF0A07A), (0.52, 0x23263F), (1, 0x1B1E30)]) {
            sky.model = ModelComponent(mesh: .generateSphere(radius: 400), materials: [Self.material(image)])
            sky.scale = [-1, 1, 1]
        }
    }

    /// `axis` is the direction of the path, and `zoom` stands in for walking into the photo.
    func follow(_ position: SIMD3<Float>, axis: SIMD2<Float>, zoom: Float) {
        guard let photo else {
            sky.setPosition(position, relativeTo: nil)
            return
        }
        let scale = Photo.distance / Photo.focal * zoom
        let right = (photo.size.x / 2 - Photo.centerX) * scale, up = (Photo.centerY - photo.size.y / 2) * scale
        let place = SIMD3(position.x + axis.x * Photo.distance - axis.y * right, position.y + up,
                          position.z + axis.y * Photo.distance + axis.x * right)
        photo.entity.setPosition(place, relativeTo: nil)
        photo.entity.setOrientation(simd_quatf(angle: atan2(-axis.x, -axis.y), axis: [0, 1, 0]), relativeTo: nil)
        photo.entity.setScale([zoom, zoom, 1], relativeTo: nil)
    }

    /// Coordinates are relative to `origin`. Without a route the user stands on a crossing.
    func build(_ route: RouteProgress, origin: RoutePoint) {
        guard photo == nil else { return }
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
