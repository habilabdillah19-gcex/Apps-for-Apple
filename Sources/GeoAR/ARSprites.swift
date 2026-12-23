import RealityKit
import UIKit

/// Flat artwork for the AR scene, drawn once with a soft glow.
@MainActor
enum ARSprites {
    private static let magenta = UIColor(Theme.arMagenta)

    static func chevron(_ color: UIColor) -> TextureResource? {
        texture(CGSize(width: 256, height: 256)) { context in
            let path = UIBezierPath()
            path.move(to: CGPoint(x: 52, y: 176))
            path.addLine(to: CGPoint(x: 128, y: 84))
            path.addLine(to: CGPoint(x: 204, y: 176))
            glowStroke(path, 38, color, context)
        }
    }

    /// Bent arrow for a turn, or a straight one when `turn` is nil. Positive turns right.
    static func sign(turn: Double?, _ color: UIColor) -> TextureResource? {
        texture(CGSize(width: 512, height: 512)) { context in
            let path = UIBezierPath()
            if let turn {
                if turn < 0 {
                    context.translateBy(x: 512, y: 0)
                    context.scaleBy(x: -1, y: 1)
                }
                path.move(to: CGPoint(x: 130, y: 420))
                path.addLine(to: CGPoint(x: 130, y: 280))
                path.addQuadCurve(to: CGPoint(x: 210, y: 200), controlPoint: CGPoint(x: 130, y: 200))
                path.addLine(to: CGPoint(x: 400, y: 200))
                path.move(to: CGPoint(x: 310, y: 100))
                path.addLine(to: CGPoint(x: 410, y: 200))
                path.addLine(to: CGPoint(x: 310, y: 300))
            } else {
                path.move(to: CGPoint(x: 256, y: 430))
                path.addLine(to: CGPoint(x: 256, y: 100))
                path.move(to: CGPoint(x: 146, y: 200))
                path.addLine(to: CGPoint(x: 256, y: 90))
                path.addLine(to: CGPoint(x: 366, y: 200))
            }
            glowStroke(path, 62, color, context)
        }
    }

    static func pin() -> TextureResource? {
        texture(CGSize(width: 256, height: 384)) { context in
            context.setShadow(offset: .zero, blur: 24, color: magenta.cgColor)
            let body = UIBezierPath()
            body.move(to: CGPoint(x: 128, y: 350))
            body.addCurve(to: CGPoint(x: 34, y: 140), controlPoint1: CGPoint(x: 100, y: 290), controlPoint2: CGPoint(x: 34, y: 230))
            body.addArc(withCenter: CGPoint(x: 128, y: 140), radius: 94, startAngle: .pi, endAngle: 0, clockwise: true)
            body.addCurve(to: CGPoint(x: 128, y: 350), controlPoint1: CGPoint(x: 222, y: 230), controlPoint2: CGPoint(x: 156, y: 290))
            magenta.setFill()
            body.fill()
            context.setShadow(offset: .zero, blur: 0)
            UIColor.white.setFill()
            UIBezierPath(ovalIn: CGRect(x: 92, y: 104, width: 72, height: 72)).fill()
        }
    }

    static func ring() -> TextureResource? {
        texture(CGSize(width: 256, height: 256)) { context in
            context.setShadow(offset: .zero, blur: 20, color: magenta.cgColor)
            let path = UIBezierPath(ovalIn: CGRect(x: 36, y: 36, width: 184, height: 184))
            path.lineWidth = 14
            magenta.setStroke()
            path.stroke()
        }
    }

    /// Light column that fades toward the top.
    static func pillar() -> TextureResource? {
        texture(CGSize(width: 64, height: 512)) { context in
            for x in 0..<64 {
                let edge = 1 - abs(Double(x) - 31.5) / 32
                gradient(context, magenta, from: 0.8 * edge, CGRect(x: x, y: 0, width: 1, height: 512))
            }
        }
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

    private static func glowStroke(_ path: UIBezierPath, _ width: CGFloat, _ color: UIColor, _ context: CGContext) {
        path.lineWidth = width
        path.lineCapStyle = .round
        path.lineJoinStyle = .round
        context.setShadow(offset: .zero, blur: 30, color: color.cgColor)
        color.setStroke()
        path.stroke()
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
