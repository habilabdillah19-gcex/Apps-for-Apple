import RealityKit
import UIKit

/// Flat, soft artwork for the AR scene. The solid parts are in ARModels.
@MainActor
enum ARSprites {
    /// White image from AR3D whose alpha is the light, drawn in the given color.
    static func glow(_ name: String, _ color: UIColor) -> TextureResource? {
        guard let path = Bundle.main.path(forResource: "ar3d-\(name)", ofType: "png"),
              let image = UIImage(contentsOfFile: path) else { return nil }
        return texture(image.size) { _ in
            image.withTintColor(color, renderingMode: .alwaysOriginal).draw(in: CGRect(origin: .zero, size: image.size))
        }
    }

    static func material(_ texture: TextureResource?) -> UnlitMaterial {
        var material = UnlitMaterial()
        material.color = .init(tint: .white, texture: texture.map { .init($0) })
        material.blending = .transparent(opacity: .init(floatLiteral: texture == nil ? 0 : 1))
        return material
    }

    /// Path ribbon: bright edges, fading into the distance.
    static func ribbon(_ color: UIColor) -> TextureResource? {
        texture(CGSize(width: 128, height: 512)) { context in
            for x in 0..<128 {
                let fromEdge = min(Double(x), 127 - Double(x))
                let line = max(0, 1 - abs(fromEdge - 12) / 4)
                let glow = max(0, 1 - abs(fromEdge - 12) / 12) * 0.35
                let fill = fromEdge > 12 ? 0.1 : 0
                gradient(context, color, from: min(1, line + glow + fill), CGRect(x: x, y: 0, width: 1, height: 512))
            }
        }
    }

    private static func gradient(_ context: CGContext, _ color: UIColor, from alpha: Double, _ rect: CGRect) {
        let colors = [color.withAlphaComponent(0).cgColor, color.withAlphaComponent(alpha).cgColor] as CFArray
        guard let gradient = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB), colors: colors, locations: [0, 0.8]) else { return }
        context.saveGState()
        context.clip(to: rect)
        context.drawLinearGradient(gradient, start: rect.origin, end: CGPoint(x: rect.minX, y: rect.maxY),
                                   options: .drawsAfterEndLocation)
        context.restoreGState()
    }

    private static func texture(_ size: CGSize, draw: (CGContext) -> Void) -> TextureResource? {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = false
        format.preferredRange = .standard
        let image = UIGraphicsImageRenderer(size: size, format: format).image { draw($0.cgContext) }
        guard let cgImage = image.cgImage else { return nil }
        return try? TextureResource.generate(from: cgImage, options: .init(semantic: .color))
    }
}

/// Meshes with explicit texture coordinates.
@MainActor
enum ARMeshes {
    /// Lies on the ground with the top of the image toward -z.
    static func flat(width: Float, depth: Float) -> MeshResource? {
        let x = width / 2, z = depth / 2
        return quad([[-x, 0, z], [x, 0, z], [x, 0, -z], [-x, 0, -z]], normal: [0, 1, 0])
    }

    /// Stands on its lower edge and faces +z.
    static func upright(width: Float, height: Float) -> MeshResource? {
        let x = width / 2
        return quad([[-x, 0, 0], [x, 0, 0], [x, height, 0], [-x, height, 0]], normal: [0, 0, 1])
    }

    private static func quad(_ corners: [SIMD3<Float>], normal: SIMD3<Float>) -> MeshResource? {
        var mesh = MeshDescriptor()
        mesh.positions = MeshBuffers.Positions(corners)
        mesh.normals = MeshBuffers.Normals(Array(repeating: normal, count: 4))
        mesh.textureCoordinates = MeshBuffers.TextureCoordinates([[0, 0], [1, 0], [1, 1], [0, 1]])
        mesh.primitives = .triangles([0, 1, 2, 0, 2, 3])
        return try? MeshResource.generate(from: [mesh])
    }

    /// Ribbon along the route, relative to `origin`.
    static func ribbon(route: RouteProgress, from start: Double, to end: Double, width: Double,
                       origin: RoutePoint) -> MeshResource? {
        let count = max(1, Int(((end - start) / 0.5).rounded(.up)))
        var positions: [SIMD3<Float>] = []
        var coordinates: [SIMD2<Float>] = []
        for i in 0...count {
            let t = Double(i) / Double(count)
            let at = start + (end - start) * t
            guard let p = route.point(at: at), let d = route.tangent(at: at) else { continue }
            for side in [-0.5, 0.5] {
                positions.append([Float(p.x - origin.x - d.y * side * width), 0, Float(p.y - origin.y + d.x * side * width)])
                coordinates.append([side < 0 ? 0 : 1, Float(t)])
            }
        }
        guard positions.count >= 4 else { return nil }
        var indices: [UInt32] = []
        for i in stride(from: UInt32(0), to: UInt32(positions.count - 2), by: 2) {
            indices += [i, i + 1, i + 3, i, i + 3, i + 2]
        }
        var mesh = MeshDescriptor()
        mesh.positions = MeshBuffers.Positions(positions)
        mesh.normals = MeshBuffers.Normals(Array(repeating: [0, 1, 0], count: positions.count))
        mesh.textureCoordinates = MeshBuffers.TextureCoordinates(coordinates)
        mesh.primitives = .triangles(indices)
        return try? MeshResource.generate(from: [mesh])
    }
}
