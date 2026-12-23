import Foundation

// Geometry and policy for the AR camera, free of ARKit so it can be checked on its own.
// Ground plane: RoutePoint.x is meters east and RoutePoint.y is meters south, like ARKit's x and z.

extension RouteProgress {
    /// Point on the route at a distance from its start, in meters.
    func point(at distance: Double) -> RoutePoint? {
        guard let first = segments.first, let last = segments.last else { return nil }
        if distance <= 0 { return first.start }
        if distance >= total { return last.end }
        // Binary search, because the AR scene asks for many points per frame and long routes have many segments.
        var low = 0, high = segments.count - 1
        while low < high {
            let middle = (low + high + 1) / 2
            if segments[middle].offset <= distance { low = middle } else { high = middle - 1 }
        }
        let segment = segments[low]
        guard segment.length > 0 else { return last.end }
        let t = min(1, (distance - segment.offset) / segment.length)
        return RoutePoint(x: segment.start.x + (segment.end.x - segment.start.x) * t,
                          y: segment.start.y + (segment.end.y - segment.start.y) * t)
    }

    /// Unit direction of travel, smoothed over 2 m.
    func tangent(at distance: Double) -> RoutePoint? {
        guard let a = point(at: max(0, distance - 1)), let b = point(at: min(total, distance + 1)) else { return nil }
        let length = a.distance(to: b)
        guard length > 0.01 else { return nil }
        return RoutePoint(x: (b.x - a.x) / length, y: (b.y - a.y) / length)
    }

    /// Turn at a distance along the route, in degrees. Positive is to the right.
    func turn(at distance: Double) -> Double? {
        guard distance >= 4, total - distance >= 4, let a = point(at: distance - 8),
              let b = point(at: distance), let c = point(at: distance + 8),
              a.distance(to: b) >= 2, b.distance(to: c) >= 2 else { return nil }
        return ARGuide.wrap(ARGuide.bearing(b, c) - ARGuide.bearing(a, b))
    }
}

enum ARGuide {
    static let maxAccuracy = 15.0
    static let maxApproximateAccuracy = 80.0

    static func wrap(_ degrees: Double) -> Double {
        let a = (degrees + 180).truncatingRemainder(dividingBy: 360)
        return (a < 0 ? a + 360 : a) - 180
    }

    /// Degrees clockwise from north.
    static func bearing(_ from: RoutePoint, _ to: RoutePoint) -> Double {
        atan2(to.x - from.x, from.y - to.y) * 180 / .pi
    }

    static func ease(_ value: Double) -> Double {
        let x = max(0, min(1, value))
        return x * x * (3 - 2 * x)
    }

    /// Slowest speed in m/s at which the GPS course is steady enough to turn the scene.
    static let courseSpeed = 4.0

    /// How far away a turn sign is drawn in a vehicle: near enough to read, and closer as the turn comes.
    static func signDistance(_ away: Double, range: Double) -> Double { 9 + 15 * min(1, max(0, away / range)) }

    /// GPS reports once per second. In between, a vehicle goes on along the route at the same speed.
    static func ahead(_ progress: Double, speed: Double, age: Double, total: Double) -> Double {
        min(total, progress + max(0, speed) * min(2, max(0, age)))
    }

    /// Bearing to a point on the route when the position is too uncertain for ground arrows.
    /// Returns nil when that point is within the uncertainty radius or beyond the next turn.
    static func approximateBearing(route: RouteProgress, from: RoutePoint, progress: Double,
                                   nextTurn: Double?, accuracy: Double) -> Double? {
        guard accuracy > 0, accuracy <= maxApproximateAccuracy,
              let match = route.match(from, previous: progress),
              match.distance <= min(30, max(15, accuracy)) else { return nil }
        let minimum = max(15, 2 * accuracy)
        let along = max(progress, match.progress)
        let at = min(route.total, nextTurn ?? route.total, along + max(30, 2.5 * accuracy))
        guard at - along >= minimum, let target = route.point(at: at),
              from.distance(to: target) >= minimum else { return nil }
        return bearing(from, target)
    }
}

enum ARMode: Equatable {
    /// Path and arrows on the ground.
    case full
    /// In a vehicle: the turn sign and the destination in their directions, nothing fixed to the road.
    case driving
    /// One yellow arrow toward the route.
    case approximate
    /// Camera guidance is unavailable; the text says why.
    case unavailable(String)

    var isAvailable: Bool {
        if case .unavailable = self { return false }
        return true
    }
}

struct ARConditions {
    var onRoute: Bool
    var accuracy: Double?
    var headingAccuracy: Double?
    var cameraReady: Bool
    var trackingNormal: Bool
    var groundFound: Bool
    var tooHot = false
    /// In a vehicle, where the direction of travel replaces the compass.
    var driving = false
    var courseKnown = false

    var mode: ARMode {
        guard !tooHot else { return .unavailable("iPhone terlalu panas untuk AR. Gunakan peta dulu.") }
        guard cameraReady else { return .unavailable("Menyiapkan kamera…") }
        guard let accuracy, accuracy >= 0, accuracy <= ARGuide.maxApproximateAccuracy else {
            return .unavailable("Lokasi belum akurat. Gunakan peta.")
        }
        if driving {
            guard courseKnown || (headingAccuracy ?? -1) >= 0 else { return .unavailable("Arah belum diketahui. Mulai berjalan, lalu tunggu sebentar.") }
            return onRoute ? .driving : .approximate
        }
        guard let headingAccuracy, headingAccuracy >= 0 else {
            return .unavailable("Kompas belum siap. Gunakan peta.")
        }
        guard onRoute, accuracy <= ARGuide.maxAccuracy, headingAccuracy <= 25, trackingNormal else { return .approximate }
        return groundFound ? .full : .unavailable("Arahkan kamera ke tanah di depan Anda.")
    }
}

/// Requires a new mode to hold briefly, so the view does not flicker at a threshold.
struct ARModeGate {
    private(set) var mode: ARMode = .unavailable("Menyiapkan kamera…")
    private var candidate: ARMode?
    private var since = 0.0

    mutating func update(_ new: ARMode, at time: Double) {
        if new == mode { candidate = nil; return }
        if candidate != new { candidate = new; since = time }
        if time - since >= 0.75 { mode = new; candidate = nil }
    }
}

/// Maps route coordinates to ARKit world coordinates: a rotation about the vertical axis and a shift.
/// ARKit keeps objects in place between fixes; each good fix corrects the mapping a little.
struct ARAlignment {
    private(set) var yaw = 0.0
    private(set) var shift: RoutePoint?
    private var base: (route: RoutePoint, world: RoutePoint)?

    var isReady: Bool { shift != nil }

    /// Same sense as a RealityKit rotation about +Y.
    static func rotate(_ p: RoutePoint, _ yaw: Double) -> RoutePoint {
        RoutePoint(x: p.x * cos(yaw) + p.y * sin(yaw), y: p.y * cos(yaw) - p.x * sin(yaw))
    }

    func world(_ route: RoutePoint) -> RoutePoint? {
        guard let shift else { return nil }
        let r = Self.rotate(route, yaw)
        return RoutePoint(x: r.x + shift.x, y: r.y + shift.y)
    }

    func route(_ world: RoutePoint) -> RoutePoint? {
        guard let shift else { return nil }
        return Self.rotate(RoutePoint(x: world.x - shift.x, y: world.y - shift.y), -yaw)
    }

    /// In a vehicle the metal disturbs the compass. The phone sits in a mount and faces forward,
    /// so the direction of travel from GPS shows how far the camera heading is off. Both are bearings in degrees.
    mutating func follow(course: Double, camera: Double, first: Bool) {
        let error = ARGuide.wrap(course - camera - yaw * 180 / .pi)
        yaw += (first ? 1 : 0.25) * error * .pi / 180
    }

    /// A new route has its own origin, but the compass correction still applies.
    mutating func resetPosition() {
        shift = nil
        base = nil
    }

    /// The user was at `route` when the camera was at `world`.
    mutating func add(route: RoutePoint, world: RoutePoint, accuracy: Double) {
        guard accuracy >= 0, accuracy <= ARGuide.maxAccuracy else { return }
        guard let estimate = self.route(world), estimate.distance(to: route) <= 25 else {
            place(route, at: world)
            base = (route, world)
            return
        }
        let gain = min(0.3, 1.5 / max(accuracy, 1))
        let corrected = RoutePoint(x: estimate.x + (route.x - estimate.x) * gain,
                                   y: estimate.y + (route.y - estimate.y) * gain)
        if let base {
            let walked = base.world.distance(to: world)
            let matched = base.route.distance(to: route)
            // A straight enough walk shows how far the compass was off.
            if walked >= max(12, 2 * accuracy) {
                if abs(walked - matched) < 0.3 * walked {
                    let expected = Self.rotate(RoutePoint(x: route.x - base.route.x, y: route.y - base.route.y), yaw)
                    let actual = RoutePoint(x: world.x - base.world.x, y: world.y - base.world.y)
                    let error = ARGuide.wrap((atan2(expected.y, expected.x) - atan2(actual.y, actual.x)) * 180 / .pi)
                    if abs(error) < 60 { yaw += 0.5 * error * .pi / 180 }
                }
                self.base = (route, world)
            }
        } else { base = (route, world) }
        place(corrected, at: world)
    }

    private mutating func place(_ route: RoutePoint, at world: RoutePoint) {
        let r = Self.rotate(route, yaw)
        shift = RoutePoint(x: world.x - r.x, y: world.y - r.y)
    }
}
