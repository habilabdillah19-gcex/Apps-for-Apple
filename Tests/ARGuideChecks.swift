import Foundation

@main
struct ARGuideChecks {
    static func near(_ a: Double, _ b: Double, _ tolerance: Double = 0.01) -> Bool { abs(a - b) <= tolerance }

    static func main() {
        // 50 m north, then 50 m east: a right turn.
        let route = RouteProgress(segments: [
            RouteSegment(start: RoutePoint(x: 0, y: 0), end: RoutePoint(x: 0, y: -50), offset: 0, step: 0),
            RouteSegment(start: RoutePoint(x: 0, y: -50), end: RoutePoint(x: 50, y: -50), offset: 50, step: 1)
        ])
        let p = route.point(at: 60)!
        precondition(near(p.x, 10) && near(p.y, -50))
        precondition(near(route.turn(at: 50)!, 90))
        precondition(near(ARGuide.bearing(RoutePoint(x: 0, y: 0), RoutePoint(x: 0, y: -1)), 0))
        precondition(near(ARGuide.bearing(RoutePoint(x: 0, y: 0), RoutePoint(x: 1, y: 0)), 90))
        precondition(near(ARGuide.wrap(270), -90) && near(ARGuide.wrap(-190), 170))
        let ahead = route.tangent(at: 20)!
        precondition(near(ahead.x, 0) && near(ahead.y, -1))

        // Every point of a 10 km route is found, also on the borders of its segments.
        let long = RouteProgress(segments: (0..<1000).map {
            RouteSegment(start: RoutePoint(x: Double($0) * 10, y: 0), end: RoutePoint(x: Double($0 + 1) * 10, y: 0), offset: Double($0) * 10, step: 0)
        })
        for at in stride(from: 0.0, through: 10_000, by: 2.5) { precondition(near(long.point(at: at)!.x, at)) }

        // The approximate arrow must not point across the turn.
        let start = RoutePoint(x: 0, y: 0)
        precondition(near(ARGuide.approximateBearing(route: route, from: start, progress: 0, nextTurn: 50, accuracy: 20)!, 0))
        precondition(ARGuide.approximateBearing(route: route, from: RoutePoint(x: 0, y: -40), progress: 40, nextTurn: 50, accuracy: 20) == nil)
        precondition(ARGuide.approximateBearing(route: route, from: start, progress: 0, nextTurn: 50, accuracy: 90) == nil)

        var conditions = ARConditions(onRoute: true, accuracy: 6, headingAccuracy: 10,
                                      cameraReady: true, trackingNormal: true, groundFound: true)
        precondition(conditions.mode == .full)
        conditions.tooHot = true
        precondition(conditions.mode != .approximate && conditions.mode != .full)
        conditions.tooHot = false
        // In a vehicle neither the compass nor the ground is needed once the direction of travel is known.
        conditions.driving = true
        conditions.headingAccuracy = nil
        conditions.groundFound = false
        precondition(!conditions.mode.isAvailable)
        conditions.courseKnown = true
        precondition(conditions.mode == .driving)
        conditions.driving = false
        conditions.headingAccuracy = 10
        conditions.groundFound = true
        var vehicle = ARAlignment()
        // The camera claims north while the vehicle goes east.
        vehicle.follow(course: 90, camera: 0, first: true)
        let north = ARAlignment.rotate(RoutePoint(x: 0, y: -1), -vehicle.yaw)
        precondition(near(ARGuide.bearing(RoutePoint(x: 0, y: 0), north), 90))
        vehicle.follow(course: 350, camera: 270, first: false)
        precondition(near(vehicle.yaw * 180 / .pi, 87.5))
        precondition(near(ARGuide.ahead(100, speed: 15, age: 1, total: 110), 110))
        precondition(ARGuide.signDistance(300, range: 300) > ARGuide.signDistance(50, range: 300))

        conditions.accuracy = 16
        precondition(conditions.mode == .approximate)
        conditions.accuracy = 81
        precondition(conditions.mode != .approximate && conditions.mode != .full)
        conditions.accuracy = 6
        conditions.headingAccuracy = -1
        precondition(conditions.mode != .approximate && conditions.mode != .full)

        var gate = ARModeGate()
        gate.update(.full, at: 0)
        precondition(gate.mode != .full)
        gate.update(.full, at: 1)
        precondition(gate.mode == .full)
        gate.update(.approximate, at: 1.1)
        gate.update(.full, at: 1.5)
        gate.update(.approximate, at: 2)
        precondition(gate.mode == .full)

        // World and route coordinates convert both ways.
        var alignment = ARAlignment()
        precondition(alignment.world(start) == nil)
        alignment.add(route: RoutePoint(x: 3, y: 4), world: RoutePoint(x: 1, y: 1), accuracy: 5)
        let world = alignment.world(RoutePoint(x: 5, y: 4))!
        precondition(near(world.x, 3) && near(world.y, 1))
        let back = alignment.route(world)!
        precondition(near(back.x, 5) && near(back.y, 4))

        // A compass that is 20 degrees off is corrected while walking straight north.
        alignment = ARAlignment()
        let trueYaw = 20 * Double.pi / 180
        for step in 0...80 {
            let walked = RoutePoint(x: 0, y: Double(-step) * 1.4)
            alignment.add(route: walked, world: ARAlignment.rotate(walked, trueYaw), accuracy: 5)
        }
        precondition(near(alignment.yaw, trueYaw, 0.03), "yaw \(alignment.yaw)")

        // One noisy fix may move the path only a little.
        let before = alignment.world(start)!
        let here = RoutePoint(x: 0, y: -112)
        alignment.add(route: RoutePoint(x: 8, y: -112), world: ARAlignment.rotate(here, trueYaw), accuracy: 10)
        precondition(before.distance(to: alignment.world(start)!) < 2.5)
        print("AR guide checks passed")
    }
}
