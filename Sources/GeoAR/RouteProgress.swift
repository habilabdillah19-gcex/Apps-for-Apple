import Foundation

// Coordinates are projected into a local metric plane before matching.
struct RoutePoint {
    let x: Double
    let y: Double
    func distance(to other: RoutePoint) -> Double { hypot(other.x - x, other.y - y) }
}

struct RouteSegment {
    let start: RoutePoint
    let end: RoutePoint
    let offset: Double
    let step: Int
    var length: Double { start.distance(to: end) }
}

struct RouteMatch {
    let distance: Double
    let progress: Double
    let step: Int
}

struct RouteProgress {
    let segments: [RouteSegment]
    var total: Double { segments.last.map { $0.offset + $0.length } ?? 0 }

    // Search near previous progress; do not jump across loops or intersections.
    func match(_ point: RoutePoint, previous: Double?, lookAhead: Double = 250) -> RouteMatch? {
        let lower = max(0, (previous ?? 0) - 45)
        let upper = (previous ?? 0) + lookAhead
        var best: RouteMatch?
        for segment in segments {
            let length = segment.length
            guard length > 0, segment.offset <= upper, segment.offset + length >= lower else { continue }
            let dx = segment.end.x - segment.start.x
            let dy = segment.end.y - segment.start.y
            let raw = ((point.x - segment.start.x) * dx + (point.y - segment.start.y) * dy) / (length * length)
            let lowT = max(0, (lower - segment.offset) / length)
            let highT = min(1, (upper - segment.offset) / length)
            let t = min(highT, max(lowT, raw))
            let projection = RoutePoint(x: segment.start.x + t * dx, y: segment.start.y + t * dy)
            let candidate = RouteMatch(distance: point.distance(to: projection), progress: segment.offset + t * length, step: segment.step)
            if let old = best {
                if candidate.distance < old.distance - 0.1 { best = candidate }
            } else { best = candidate }
        }
        return best
    }

    // Avoid announcing arrival based solely on a nearby crossing or GPS jump.
    func isNearEnd(_ match: RouteMatch, point: RoutePoint, tolerance: Double) -> Bool {
        guard let end = segments.last?.end else { return false }
        return total - match.progress <= tolerance && point.distance(to: end) <= tolerance
    }
}
