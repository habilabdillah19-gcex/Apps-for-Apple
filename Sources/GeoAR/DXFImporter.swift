import Foundation

struct DXFImporter {
    enum ImportError: Error {
        case invalidText
    }

    static func decode(_ data: Data) throws -> [DXFEntity] {
        guard let text = String(data: data, encoding: .utf8)
                ?? String(data: data, encoding: .ascii) else {
            throw ImportError.invalidText
        }

        let lines = text.components(separatedBy: .newlines)
        var pairs: [(Int, String)] = []
        var index = 0
        while index + 1 < lines.count {
            if let code = Int(lines[index].trimmingCharacters(in: .whitespacesAndNewlines)) {
                pairs.append((code, lines[index + 1].trimmingCharacters(in: .whitespacesAndNewlines)))
            }
            index += 2
        }

        var inEntities = false
        var currentType: String?
        var current: [(Int, String)] = []
        var entities: [DXFEntity] = []

        func appendCurrent() {
            guard let type = currentType else { return }
            if type == "LINE" {
                let start = point(current, xCode: 10, yCode: 20, zCode: 30)
                let end = point(current, xCode: 11, yCode: 21, zCode: 31)
                if let start, let end {
                    entities.append(.line(start: start, end: end, layer: value(8, in: current) ?? "0"))
                }
            } else if type == "LWPOLYLINE" {
                let vertices = polylineVertices(current)
                if vertices.count >= 2 {
                    let flags = Int(value(70, in: current) ?? "0") ?? 0
                    entities.append(.polyline(
                        vertices: vertices,
                        isClosed: flags & 1 == 1,
                        layer: value(8, in: current) ?? "0"
                    ))
                }
            }
        }

        for pair in pairs {
            if pair.0 == 0 {
                if currentType != nil { appendCurrent() }
                current.removeAll(keepingCapacity: true)
                let token = pair.1.uppercased()
                if token == "SECTION" {
                    currentType = nil
                } else if token == "ENDSEC" {
                    inEntities = false
                    currentType = nil
                } else if inEntities {
                    currentType = token
                } else {
                    currentType = nil
                }
            } else if pair.0 == 2 && !inEntities && pair.1.uppercased() == "ENTITIES" {
                inEntities = true
            } else if inEntities && currentType != nil {
                current.append(pair)
            }
        }
        if currentType != nil { appendCurrent() }
        return entities
    }

    private static func value(_ code: Int, in pairs: [(Int, String)]) -> String? {
        pairs.first(where: { $0.0 == code })?.1
    }

    private static func point(
        _ pairs: [(Int, String)],
        xCode: Int,
        yCode: Int,
        zCode: Int
    ) -> SIMD3<Double>? {
        guard let x = value(xCode, in: pairs).flatMap(Double.init),
              let y = value(yCode, in: pairs).flatMap(Double.init) else { return nil }
        let z = value(zCode, in: pairs).flatMap(Double.init) ?? 0
        return SIMD3<Double>(x, y, z)
    }

    private static func polylineVertices(_ pairs: [(Int, String)]) -> [SIMD3<Double>] {
        let elevation = value(38, in: pairs).flatMap(Double.init) ?? 0
        var vertices: [SIMD3<Double>] = []
        var pendingX: Double?
        for pair in pairs {
            if pair.0 == 10 {
                pendingX = Double(pair.1)
            } else if pair.0 == 20, let x = pendingX, let y = Double(pair.1) {
                vertices.append(SIMD3<Double>(x, y, elevation))
                pendingX = nil
            }
        }
        return vertices
    }
}

enum DXFEntity {
    case line(start: SIMD3<Double>, end: SIMD3<Double>, layer: String)
    case polyline(vertices: [SIMD3<Double>], isClosed: Bool, layer: String)
}
