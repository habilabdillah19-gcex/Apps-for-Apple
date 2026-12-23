import Foundation

@main
struct RouteProgressChecks {
    static func main() {
        let route = RouteProgress(segments: [
            RouteSegment(start: RoutePoint(x: 0, y: 0), end: RoutePoint(x: 100, y: 0), offset: 0, step: 0),
            RouteSegment(start: RoutePoint(x: 100, y: 0), end: RoutePoint(x: 100, y: 100), offset: 100, step: 1)
        ])
        let first = route.match(RoutePoint(x: 40, y: 5), previous: nil)!
        precondition(abs(first.progress - 40) < 0.01 && abs(first.distance - 5) < 0.01 && first.step == 0)
        let second = route.match(RoutePoint(x: 102, y: 70), previous: 100)!
        precondition(abs(second.progress - 170) < 0.01 && second.step == 1)
        precondition(route.total == 200)
        precondition(!route.isNearEnd(first, point: RoutePoint(x: 40, y: 5), tolerance: 15))
        let end = route.match(RoutePoint(x: 100, y: 95), previous: 170)!
        precondition(route.isNearEnd(end, point: RoutePoint(x: 100, y: 95), tolerance: 15))
        let off = route.match(RoutePoint(x: 200, y: 0), previous: 100)!
        precondition(off.distance >= 99)
        let limited = route.match(RoutePoint(x: 100, y: 100), previous: 0, lookAhead: 30)!
        precondition(limited.progress <= 30)
        precondition(RouteProgress(segments: []).match(RoutePoint(x: 0, y: 0), previous: nil) == nil)
        print("Route progress checks passed")
    }
}
