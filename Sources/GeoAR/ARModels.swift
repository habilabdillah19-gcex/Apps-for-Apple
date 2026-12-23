import RealityKit
import UIKit

/// The 3D parts shared with Map.AR Android, read from AR3D/ar3d.bin (see Tools/ar3d).
/// Meters, y up, and forward is -z. A mesh is built the first time it is used.
@MainActor
final class ARModels {
    static let shared = ARModels()

    /// Width of each digit model, for text one unit high.
    private(set) var widths: [Character: Float] = [:]
    private struct Part { let vertices: Int; let indices: Int; let offset: Int }
    private var parts: [String: Part] = [:]
    private var meshes: [String: MeshResource] = [:]
    private var glows: [String: UnlitMaterial] = [:]
    private var data = Data()

    private init() {
        guard let url = Bundle.main.url(forResource: "ar3d", withExtension: "bin"),
              let data = try? Data(contentsOf: url, options: .mappedIfSafe), data.count > 8,
              data.prefix(4) == Data("GAR1".utf8) else {
            assertionFailure("ar3d.bin is missing")
            return
        }
        self.data = data
        var at = 4
        func number() -> Int {
            defer { at += 4 }
            return Int(read(UInt32.self, at))
        }
        func text() -> String {
            let count = number()
            defer { at += (count + 3) / 4 * 4 }
            return String(decoding: data[at..<at + count], as: UTF8.self)
        }
        for _ in 0..<number() {
            let name = text(), vertices = number(), indices = number()
            parts[name] = Part(vertices: vertices, indices: indices, offset: at)
            at += vertices * 16 + (indices + indices % 2) * 2
        }
        for _ in 0..<number() {
            let glyph = text()
            widths[Character(glyph)] = read(Float.self, at)
            at += 4
        }
    }

    private func read<T>(_ type: T.Type, _ offset: Int) -> T {
        data.withUnsafeBytes { $0.loadUnaligned(fromByteOffset: offset, as: type) }
    }

    private func mesh(_ name: String) -> MeshResource? {
        if let mesh = meshes[name] { return mesh }
        guard let part = parts[name] else { return nil }
        var positions: [SIMD3<Float>] = [], normals: [SIMD3<Float>] = [], indices: [UInt32] = []
        positions.reserveCapacity(part.vertices)
        normals.reserveCapacity(part.vertices)
        indices.reserveCapacity(part.indices)
        data.withUnsafeBytes { bytes in
            func value<T>(_ type: T.Type, _ offset: Int) -> T { bytes.loadUnaligned(fromByteOffset: offset, as: type) }
            let normalStart = part.offset + part.vertices * 12, indexStart = part.offset + part.vertices * 16
            for i in 0..<part.vertices {
                let p = part.offset + i * 12, n = normalStart + i * 4
                positions.append([value(Float.self, p), value(Float.self, p + 4), value(Float.self, p + 8)])
                normals.append([Float(value(Int8.self, n)) / 127, Float(value(Int8.self, n + 1)) / 127, Float(value(Int8.self, n + 2)) / 127])
            }
            for i in 0..<part.indices { indices.append(UInt32(value(UInt16.self, indexStart + i * 2))) }
        }
        var descriptor = MeshDescriptor(name: name)
        descriptor.positions = MeshBuffers.Positions(positions)
        descriptor.normals = MeshBuffers.Normals(normals)
        descriptor.primitives = .triangles(indices)
        let mesh = try? MeshResource.generate(from: [descriptor])
        meshes[name] = mesh
        return mesh
    }

    func part(_ name: String, _ material: any RealityKit.Material) -> ModelEntity {
        let entity = ModelEntity()
        if let mesh = mesh(name) { entity.model = ModelComponent(mesh: mesh, materials: [material]) }
        return entity
    }

    /// Soft light or shadow: a flat image on the ground, or an upright one that faces +z.
    func glow(_ name: String, _ color: UIColor, _ size: SIMD2<Float>, upright: Bool = false, order: Int32) -> ModelEntity {
        let entity = ModelEntity()
        if let mesh = upright ? ARMeshes.upright(width: size.x, height: size.y) : ARMeshes.flat(width: size.x, depth: size.y) {
            let key = "\(name) \(color)"
            let material = glows[key] ?? ARSprites.material(ARSprites.glow(name, color))
            glows[key] = material
            entity.model = ModelComponent(mesh: mesh, materials: [material])
        }
        Self.setOrder(entity, order)
        return entity
    }

    /// Draw order for the transparent layers. iOS 17 sorts them by distance instead.
    static func setOrder(_ entity: Entity, _ order: Int32) {
        if #available(iOS 18.0, *) {
            entity.components.set(ModelSortGroupComponent(group: SortGroup.shared, order: order))
        }
    }

    @available(iOS 18.0, *)
    private enum SortGroup { static let shared = ModelSortGroup(depthPass: nil) }
}

/// Colors of one set of parts: the user's path color, or amber for an uncertain position.
@MainActor
struct ARLook {
    let core: UIColor
    let rim: UIColor

    init(_ color: UIColor) {
        core = color
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        color.getRed(&r, green: &g, blue: &b, alpha: &a)
        rim = UIColor(red: (r + 1) / 2, green: (g + 1) / 2, blue: (b + 1) / 2, alpha: 1)
    }

    static let amber = ARLook(UIColor(red: 1, green: 0.784, blue: 0.38, alpha: 1))
    static let destination = ARLook(UIColor(red: 1, green: 0.31, blue: 0.545, alpha: 1))

    var coreMaterial: any RealityKit.Material { Self.solid(core, roughness: 0.35, glow: 0.5) }
    var rimMaterial: any RealityKit.Material { UnlitMaterial(color: rim) }

    /// Dark glass behind the bright parts, so they stay readable against a bright street.
    static var glass: any RealityKit.Material {
        solid(UIColor(red: 0.07, green: 0.1, blue: 0.145, alpha: 1), roughness: 0.22, metallic: 0.5, glow: 0)
    }

    static func solid(_ color: UIColor, roughness: Float, metallic: Float = 0, glow: Float) -> any RealityKit.Material {
        var material = PhysicallyBasedMaterial()
        material.baseColor = .init(tint: color)
        material.roughness = .init(floatLiteral: roughness)
        material.metallic = .init(floatLiteral: metallic)
        material.clearcoat = .init(floatLiteral: 1)
        material.clearcoatRoughness = .init(floatLiteral: 0.05)
        if glow > 0 {
            // Bright by itself, so it also reads at night.
            material.emissiveColor = .init(color: color)
            material.emissiveIntensity = glow
        }
        return material
    }
}

/// Chevron that floats just above the ground.
@MainActor
final class ARArrow {
    let root = Entity()
    private let body = Entity()

    init(_ look: ARLook) {
        let models = ARModels.shared
        let shadow = models.glow("path-shadow", .black, [1.8, 1.4], order: 0)
        shadow.position = [0.03, 0.008, 0.02]
        let light = models.glow("path-light", look.core, [2.2, 1.8], order: 1)
        light.position.y = 0.012
        for child in [shadow, light, body] { root.addChild(child) }
        body.addChild(models.part("path_glass", ARLook.glass))
        body.addChild(models.part("path_core", look.coreMaterial))
        body.addChild(models.part("path_rim", look.rimMaterial))
    }

    func place(_ position: SIMD3<Float>, yaw: Float, size: Float, lift: Float) {
        root.isEnabled = size >= 0.03
        guard root.isEnabled else { return }
        root.position = position
        root.orientation = simd_quatf(angle: yaw, axis: [0, 1, 0])
        root.scale = [size, size, size]
        body.position.y = lift
    }
}

/// Round badge with the turn, and the distance in standing digits below it.
@MainActor
final class ARTurnSign {
    enum Turn: String, CaseIterable { case left = "turn_left", right = "turn_right", straight = "turn_up" }

    let root = Entity()
    private let rim: ModelEntity
    private var arrows: [Turn: ModelEntity] = [:]
    private let words = Entity()
    private var text = ""
    private let look: ARLook

    init(_ look: ARLook) {
        self.look = look
        let models = ARModels.shared
        rim = models.part("turn_rim", look.rimMaterial)
        root.addChild(models.part("turn_disc", ARLook.glass))
        root.addChild(models.part("turn_ring", look.coreMaterial))
        root.addChild(rim)
        for turn in Turn.allCases {
            let arrow = models.part(turn.rawValue, look.rimMaterial)
            arrows[turn] = arrow
            root.addChild(arrow)
        }
        words.position.y = -1.42
        words.scale = [0.9, 0.9, 0.9]
        root.addChild(words)
    }

    func show(_ turn: Turn, _ text: String, pulse: Float) {
        rim.scale = SIMD3(repeating: 1 + 0.07 * pulse)
        for (kind, arrow) in arrows {
            arrow.isEnabled = kind == turn
            arrow.scale = SIMD3(repeating: 1 + 0.03 * pulse)
        }
        if self.text != text {
            self.text = text
            spell(text)
        }
    }

    /// A character without a model hides the whole text, because a part of it could be misread.
    private func spell(_ text: String) {
        words.children.removeAll()
        let models = ARModels.shared
        let widths = text.compactMap { models.widths[$0] }
        guard widths.count == text.count else { return }
        var pen = -widths.reduce(0, +) / 2
        for (character, width) in zip(text, widths) {
            if character != " " {
                for (part, material) in [("glass", ARLook.glass), ("face", look.rimMaterial)] {
                    let entity = models.part("g\(character)_\(part)", material)
                    entity.position.x = pen + width / 2
                    words.addChild(entity)
                }
            }
            pen += width
        }
    }
}

/// Destination pin with rings on the ground and a light beam that is visible from afar.
@MainActor
final class ARPin {
    let root = Entity()
    private let head = Entity()
    private let eye: ModelEntity
    private let beams = Entity()
    private let arrival = Entity()

    init() {
        let models = ARModels.shared, look = ARLook.destination
        eye = models.part("pin_eye", UnlitMaterial(color: UIColor(red: 0.957, green: 0.984, blue: 0.976, alpha: 1)))
        let shadow = models.glow("pin-shadow", .black, [1.24, 1.24], order: 0)
        // Flat layers hide what lies below them, so their heights follow the draw order.
        shadow.position.y = 0.008
        let light = models.glow("pin-light", look.core, [3.8, 3.8], order: 1)
        light.position.y = 0.012
        let wide = models.glow("pin-beam", look.core, [1.24, 1], upright: true, order: 3)
        wide.position.z = -0.1
        let bright = models.glow("pin-beam2", look.rim, [0.34, 1], upright: true, order: 4)
        bright.position.z = -0.05
        beams.addChild(wide)
        beams.addChild(bright)
        let arrivalLight = models.glow("arrive-light", look.core, [2.96, 2.96], order: 1)
        arrivalLight.position.y = 0.016
        arrival.addChild(arrivalLight)
        arrival.addChild(models.part("arrive_ring", look.rimMaterial))
        head.addChild(models.part("pin_body", ARLook.solid(look.core, roughness: 0.3, glow: 0.7)))
        head.addChild(eye)
        eye.scale = [0.15, 0.15, 0.15]
        for child in [shadow, light, beams, arrival, head] { root.addChild(child) }
        root.addChild(models.part("pin_ring", look.rimMaterial))
        root.addChild(models.part("pin_ring2", look.rimMaterial))
    }

    static func scale(away: Double, arrived: Bool) -> Double { max(arrived ? 1.35 : 1.1, 0.85 + 0.07 * away) }
    /// Height of the top of the pin above the ground.
    static func top(away: Double, arrived: Bool) -> Double { 1.45 * scale(away: away, arrived: arrived) }

    /// `yaw` turns +z toward the user.
    func place(_ position: SIMD3<Float>, yaw: Float, away: Double, grow: Double, arrived: Bool, bob: Double) {
        root.isEnabled = grow > 0.02
        guard root.isEnabled else { return }
        let size = Float(Self.scale(away: away, arrived: arrived) * grow)
        root.position = position
        root.scale = [size, size, size]
        head.position.y = Float(0.42 + 0.05 * bob)
        eye.position = [0.2 * sin(yaw), 0.68, 0.2 * cos(yaw)]
        beams.orientation = simd_quatf(angle: yaw, axis: [0, 1, 0])
        // Up close the beam would cover the whole screen, so it gets thinner on the last meters.
        let width = Float(ARGuide.ease((away - 3) / 5))
        beams.isEnabled = width > 0.02
        beams.scale = [max(width, 0.02), (arrived ? 14 : 30) / size, 1]
        arrival.isEnabled = arrived
    }
}

/// Beam alone, without a pin, because the destination does not stand where the beam is drawn.
@MainActor
final class ARBeacon {
    let root = Entity()

    init() {
        let look = ARLook.destination
        root.addChild(ARModels.shared.glow("pin-beam", look.core, [6, 45], upright: true, order: 3))
        let bright = ARModels.shared.glow("pin-beam2", look.rim, [1.6, 45], upright: true, order: 4)
        bright.position.z = 0.1
        root.addChild(bright)
    }
}

/// Ring at the user's feet: closed for a good position, dashed, wide and amber for an uncertain one.
@MainActor
final class ARFeet {
    let root = Entity()
    private let good = Entity()
    private let uncertain = Entity()

    init(_ look: ARLook) {
        let models = ARModels.shared
        for (entity, name, look, size) in [(good, "me", look, Float(4.48)), (uncertain, "me_weak", ARLook.amber, Float(7.02))] {
            let light = models.glow("\(name.replacingOccurrences(of: "_", with: "-"))-light", look.core, [size, size], order: 1)
            light.position.y = 0.008
            entity.addChild(light)
            entity.addChild(models.part("\(name)_ring", look.rimMaterial))
            root.addChild(entity)
        }
    }

    func show(certain: Bool) {
        good.isEnabled = certain
        uncertain.isEnabled = !certain
    }
}
