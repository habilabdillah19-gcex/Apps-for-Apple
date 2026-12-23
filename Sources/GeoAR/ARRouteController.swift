import ARKit
import Combine
import MapKit
import RealityKit
import UIKit

/// Everything the AR scene needs to know about the trip, in route coordinates.
struct ARTrip {
    var routeID: UUID
    var route: RouteProgress
    /// Distance matched along the route, or nil before the first match.
    var progress: Double?
    var position: RoutePoint?
    var fixTime: Date?
    var accuracy: Double?
    var headingAccuracy: Double?
    var nextTurn: Double?
    /// -1 for left and 1 for right, when the instruction names a side.
    var turnSide: Double?
    var destination: RoutePoint
    var guiding: Bool
    var arrived: Bool
    var walking: Bool
    var reduceMotion: Bool
    var destinationName = ""
    /// No route: only the places around the user are shown.
    var exploring = false
    /// In a car or on a motorcycle, with the phone in a mount.
    var driving = false
    /// Direction of travel in degrees from north, and speed in m/s.
    var course: Double?
    var speed: Double?
    var places: [ARPlace] = []
}

struct ARPlace {
    let id: String
    let name: String
    let point: RoutePoint

    init(_ place: SavedPlace, _ frame: LocalFrame) {
        id = NearbyPlace.id(place)
        name = place.name.count > 32 ? "\(place.name.prefix(29))…" : place.name
        point = frame.point(MKMapPoint(CLLocationCoordinate2D(latitude: place.latitude, longitude: place.longitude)))
    }

    #if targetEnvironment(simulator)
    private init(id: String, name: String, point: RoutePoint) {
        self.id = id
        self.name = name
        self.point = point
    }

    func moved(by offset: RoutePoint) -> ARPlace {
        ARPlace(id: id, name: name, point: RoutePoint(x: point.x + offset.x, y: point.y + offset.y))
    }
    #endif
}

/// A place name at its position on the screen.
struct ARLabel: Identifiable, Equatable {
    let id: String
    let name: String
    let meters: Double
    let x: CGFloat
    let y: CGFloat
    /// The distance is a straight line, because the place itself is out of sight.
    var isFar = false

    static let destination = "destination"
    var isDestination: Bool { id == Self.destination }
}

/// Owns the camera session and the 3D objects. In the simulator, which has no camera,
/// a virtual camera stands on the route so the scene can still be checked.
@MainActor
final class ARRouteController: ObservableObject {
    @Published private(set) var mode: ARMode = .unavailable("Menyiapkan kamera…")
    /// Degrees from straight ahead to the route, for the approximate mode.
    @Published private(set) var approximateAngle: Double?
    @Published private(set) var labels: [ARLabel] = []
    /// The turn sign with its distance is inside the picture.
    @Published private(set) var showsSign = false
    /// Degrees clockwise from north that the camera faces. Kept while it points up or down.
    @Published private(set) var heading: Int?

    /// World tracking compares the camera image with the motion sensors, which disagree in a moving vehicle.
    /// Tracking only the orientation does not need the image, so it is used there.
    static var isDrivingSupported: Bool {
        #if targetEnvironment(simulator)
        true
        #else
        AROrientationTrackingConfiguration.isSupported
        #endif
    }

    static var isSupported: Bool {
        #if targetEnvironment(simulator)
        true
        #else
        ARWorldTrackingConfiguration.isSupported
        #endif
    }

    let view: ARView
    private let anchor = AnchorEntity(world: .zero)
    /// Children use route coordinates relative to `origin`, with the ground at y = 0.
    private let content = Entity()
    private var origin = RoutePoint(x: 0, y: 0)
    private var trip: ARTrip?
    private var alignment = ARAlignment()
    private var gate = ARModeGate()
    private var groundHeight: Float?
    private var groundSeen = -Double.infinity
    private var lastFix: Date?
    private var lastRibbon: Double?
    private var hasRibbon = false
    private var clock = 0.0
    /// Time for the animations, which the simulator can slow down for a recording.
    private var motion = 0.0
    private var lastCheck = -Double.infinity
    private var lastLabels = -Double.infinity
    private var updates: Cancellable?

    private let ribbon = ModelEntity()
    private var arrows: [ARArrow] = []
    private let sign: ARTurnSign
    private let pin = ARPin()
    private let feet: ARFeet
    private let beacon = ARBeacon()
    private var beaconPlace: SIMD3<Float>?
    private var arrivalSpot: RoutePoint?

    private let driving: Bool
    private var courseKnown = false
    private var lastCourse: Date?

    private static let ribbonLength = 25.0
    /// Arrows start in front of the feet and stay within a distance that is easy to follow.
    private static let arrowSpacing = 2.1
    private static let arrowRange = 2.0...18.8
    static let turnRange = 45.0
    static let drivingTurnRange = 300.0
    /// The pin stands at the destination from here on. It keeps the same size on the screen.
    static let destinationRange = 120.0
    /// Farther away, a light beam marks the direction of the destination.
    static let beaconRange = 10_000.0

    init(color: UIColor, driving: Bool = false) {
        self.driving = driving
        let look = ARLook(color)
        sign = ARTurnSign(look)
        feet = ARFeet(look)
        #if targetEnvironment(simulator)
        view = ARView(frame: .zero, cameraMode: .nonAR, automaticallyConfigureSession: false)
        view.environment.background = .color(UIColor(red: 0.42, green: 0.44, blue: 0.47, alpha: 1))
        let camera = PerspectiveCamera()
        camera.camera.fieldOfViewInDegrees = 60
        anchor.addChild(camera)
        simulatedCamera = camera
        anchor.addChild(street.root)
        #else
        view = ARView(frame: .zero, cameraMode: .ar, automaticallyConfigureSession: false)
        #endif
        view.renderOptions.formUnion([.disableMotionBlur, .disableDepthOfField, .disableGroundingShadows])
        view.isAccessibilityElement = true
        view.accessibilityLabel = "Kamera AR dengan jalur rute"
        view.scene.addAnchor(anchor)
        anchor.addChild(content)
        buildScene(look)
    }

    #if targetEnvironment(simulator)
    private var simulatedCamera: PerspectiveCamera?
    private let street = SimulatedStreet()
    private var streetReady = false
    /// Follows the matched progress smoothly, because fixes arrive in steps.
    private var simulatedProgress: Double?
    private var simulatedStep = 0.0
    private var simulatedAxis = SIMD2<Float>(0, -1)
    private var simulatedStart: Double?
    #endif

    func start() {
        courseKnown = false
        #if !targetEnvironment(simulator)
        if driving {
            let configuration = AROrientationTrackingConfiguration()
            configuration.worldAlignment = .gravityAndHeading
            view.session.run(configuration, options: [.resetTracking, .removeExistingAnchors])
        } else {
            runWorldTracking()
        }
        #endif
        alignment = ARAlignment()
        groundHeight = nil
        updates = view.scene.subscribe(to: SceneEvents.Update.self) { [weak self] event in
            MainActor.assumeIsolated { self?.frame(event.deltaTime) }
        }
    }

    #if !targetEnvironment(simulator)
    private func runWorldTracking() {
        let configuration = ARWorldTrackingConfiguration()
        // x points east and z points south, using the compass.
        configuration.worldAlignment = .gravityAndHeading
        configuration.planeDetection = [.horizontal]
        if ARWorldTrackingConfiguration.supportsFrameSemantics(.personSegmentationWithDepth),
           ProcessInfo.processInfo.thermalState.rawValue < ProcessInfo.ThermalState.serious.rawValue {
            // Pedestrians stay in front of the drawn path.
            configuration.frameSemantics.insert(.personSegmentationWithDepth)
        }
        view.session.run(configuration, options: [.resetTracking, .removeExistingAnchors])
    }
    #endif

    func stop() {
        updates?.cancel()
        updates = nil
        #if !targetEnvironment(simulator)
        view.session.pause()
        #endif
    }

    func update(_ trip: ARTrip) {
        if trip.routeID != self.trip?.routeID {
            alignment.resetPosition()
            lastFix = nil
            lastRibbon = nil
            #if targetEnvironment(simulator)
            streetReady = false
            simulatedProgress = nil
            simulatedStart = nil
            photoAxis = nil
            #endif
        }
        self.trip = trip
    }

    // MARK: Frame loop

    private struct Camera {
        var position: SIMD3<Float>
        var forward: SIMD3<Float>
        var trackingNormal: Bool

        var ground: RoutePoint { RoutePoint(x: Double(position.x), y: Double(position.z)) }
    }

    private func frame(_ delta: TimeInterval) {
        clock += delta
        #if targetEnvironment(simulator)
        simulatedStep = delta
        motion += delta / SimulatedStreet.Walk.slowdown
        guard let trip = self.trip.map(straightened) else { return }
        #else
        motion = clock
        guard let trip else { return }
        #endif
        let camera = readCamera(trip)
        if let camera {
            if driving { alignCourse(trip, camera) }
            #if targetEnvironment(simulator)
            // The virtual street needs a position in every mode.
            align(trip, camera)
            #else
            if !driving { align(trip, camera) }
            #endif
        }
        if clock - lastCheck >= 0.25 {
            lastCheck = clock
            if let camera, !driving { findGround(camera) }
            check(trip, camera)
        }
        if clock - lastLabels >= 0.1 {
            lastLabels = clock
            let new = camera.map { placeLabels(trip, $0) } ?? []
            if labels != new { labels = new }
            let seen = camera.map(seesSign) ?? false
            if showsSign != seen { showsSign = seen }
            if let facing = camera.flatMap({ bearing($0) }), heading != facing { heading = facing }
        }
        let visible = mode == .full && alignment.isReady && (trip.guiding || trip.arrived)
        content.isEnabled = visible
        drawFeet(trip, camera)
        drawBeacon(trip, camera)
        if driving { drawDrivingSign(trip, camera) }
        #if targetEnvironment(simulator)
        showStreet(trip, camera)
        #endif
        guard visible, let camera, let progress = trip.progress else { return }
        place()
        draw(trip, camera, progress)
    }

    private func readCamera(_ trip: ARTrip) -> Camera? {
        #if targetEnvironment(simulator)
        let spot: (RoutePoint, RoutePoint)? = trip.exploring
            ? trip.position.map { ($0, simulatedView(trip, from: $0)) }
            : simulatedWalk(trip)
        guard let (p, d) = spot, let simulatedCamera else { return nil }
        // Relative to a fixed world point, like a real session.
        if !alignment.isReady { simulatedBase = p }
        let position = SIMD3<Float>(Float(p.x - simulatedBase.x), 1.5, Float(p.y - simulatedBase.y))
        simulatedAxis = SIMD2(Float(d.x), Float(d.y))
        // A phone in a mount stands almost upright.
        var forward = SIMD3<Float>(Float(d.x), trip.exploring ? -0.1 : trip.driving ? -0.05 : -0.25, Float(d.y))
        if street.walk != nil {
            typealias Walk = SimulatedStreet.Walk
            // The head follows the monument, and turns to it on arrival.
            let bearing = Walk.bearing(simulatedMeters(trip))
            let wanted = trip.arrived ? bearing - 0.12 : max(0.125, bearing - 0.2)
            simulatedYaw += (wanted - simulatedYaw) * min(1, simulatedStep * 2 / Walk.slowdown)
            // A step is about 0.7 m.
            let stride = simulatedMeters(trip) * .pi / 0.7
            let yaw = Float(simulatedYaw + 0.002 * sin(stride)), pitch = Walk.pitch + 0.0025 * Float(cos(2 * stride))
            forward = [simulatedAxis.x * cos(yaw) - simulatedAxis.y * sin(yaw), -pitch, simulatedAxis.y * cos(yaw) + simulatedAxis.x * sin(yaw)]
            simulatedCamera.camera.fieldOfViewInDegrees = Walk.fieldOfView
        }
        simulatedCamera.look(at: position + forward, from: position, relativeTo: nil)
        return Camera(position: position, forward: normalize(forward), trackingNormal: true)
        #else
        guard let current = view.session.currentFrame else { return nil }
        let transform = current.camera.transform
        let position = SIMD3<Float>(transform.columns.3.x, transform.columns.3.y, transform.columns.3.z)
        let forward = -SIMD3<Float>(transform.columns.2.x, transform.columns.2.y, transform.columns.2.z)
        var normal = false
        if case .normal = current.camera.trackingState { normal = true }
        return Camera(position: position, forward: forward, trackingNormal: normal)
        #endif
    }

    #if targetEnvironment(simulator)
    private var simulatedBase = RoutePoint(x: 0, y: 0)
    private var simulatedYaw = 0.125
    private var photoAxis: RoutePoint?
    /// Bearing to the monument in the picture, for the compass.
    private(set) var photoBearing: Double?
    private var photoStart = RoutePoint(x: 0, y: 0)

    /// Meters along the photographed street. It is shorter than most routes, so the middle of a long one stands still.
    private func simulatedMeters(_ trip: ARTrip) -> Double {
        typealias Walk = SimulatedStreet.Walk
        if trip.exploring { return min(10, trip.position?.distance(to: photoStart) ?? 0) }
        guard let at = simulatedProgress, let start = simulatedStart else { return Walk.opening }
        // The app announces the arrival 12 m before the end of the route.
        return max(min(Walk.opening + at - start, Walk.corner), Walk.arrival - max(0, trip.route.total - 12 - at))
    }

    /// The photographed street is straight, so the route is laid along it, and the destination stands at the monument.
    private func straightened(_ trip: ARTrip) -> ARTrip {
        typealias Walk = SimulatedStreet.Walk
        guard street.walk != nil else { return trip }
        if trip.exploring {
            if photoAxis == nil, let position = trip.position {
                photoAxis = RoutePoint(x: 0, y: -1)
                photoStart = position
            }
            return trip
        }
        guard let progress = trip.progress, let real = trip.route.point(at: simulatedProgress ?? progress) else { return trip }
        if photoAxis == nil {
            // The compass then shows the real direction to the monument.
            let bearing = ARGuide.bearing(real, trip.destination) * .pi / 180 - Walk.bearing(Walk.opening)
            photoAxis = RoutePoint(x: sin(bearing), y: -cos(bearing))
            photoStart = RoutePoint(x: real.x - sin(bearing) * progress, y: real.y + cos(bearing) * progress)
        }
        guard let axis = photoAxis else { return trip }
        func point(_ ahead: Double, _ right: Double = 0) -> RoutePoint {
            RoutePoint(x: photoStart.x + axis.x * ahead - axis.y * right, y: photoStart.y + axis.y * ahead + axis.x * right)
        }
        var result = trip
        let at = simulatedProgress ?? progress, user = point(at), walked = simulatedMeters(trip), total = trip.route.total
        // The path leads to the monument: it bends there at the next turn, or shortly before the end.
        let bend = min(total, trip.nextTurn.flatMap { $0 > at + 0.5 ? $0 : nil } ?? max(total - 12, at + 1))
        let turn = Walk.bearing(walked + bend - at), rest = total - bend
        let corner = point(bend), end = point(bend + rest * cos(turn), rest * sin(turn))
        result.route = RouteProgress(segments: [RouteSegment(start: point(0), end: corner, offset: 0, step: 0),
                                                RouteSegment(start: corner, end: end, offset: bend, step: 0)])
        let away = real.distance(to: trip.destination), bearing = Walk.bearing(walked)
        photoBearing = ARGuide.bearing(RoutePoint(x: 0, y: 0), axis) + bearing * 180 / .pi
        result.position = user
        result.destination = point(at + away * cos(bearing), away * sin(bearing))
        result.places = trip.places.filter { $0.point.distance(to: trip.destination) > 18 }.map { $0.moved(by: RoutePoint(x: user.x - real.x, y: user.y - real.y)) }
        return result
    }

    private func simulatedWalk(_ trip: ARTrip) -> (RoutePoint, RoutePoint)? {
        guard let target = trip.progress else { return nil }
        let at = simulatedProgress.map { $0 + (target - $0) * min(1, simulatedStep * 2.5) } ?? target
        simulatedProgress = at
        if simulatedStart == nil { simulatedStart = at }
        // The picture cannot turn, so the camera looks along the photographed street.
        if street.walk != nil, let photoAxis, let p = trip.route.point(at: at) { return (p, photoAxis) }
        guard let p = trip.route.point(at: at), let a = trip.route.point(at: at - 2), let b = trip.route.point(at: at + 4),
              a.distance(to: b) > 0.1 else { return nil }
        let length = a.distance(to: b)
        return (p, RoutePoint(x: (b.x - a.x) / length, y: (b.y - a.y) / length))
    }

    private func showStreet(_ trip: ARTrip, _ camera: Camera?) {
        guard let camera, alignment.isReady else { return }
        if !streetReady {
            streetReady = true
            if !trip.exploring, let p = simulatedProgress.flatMap({ trip.route.point(at: $0) }) { origin = p }
            streetOrigin = origin
            street.build(trip.route, origin: origin)
        }
        guard let target = alignment.world(streetOrigin) else { return }
        street.root.position = [Float(target.x), 0, Float(target.y)]
        street.root.orientation = simd_quatf(angle: Float(alignment.yaw), axis: [0, 1, 0])
        street.follow(camera.position, axis: simulatedAxis, walked: simulatedMeters(trip))
    }
    private var streetOrigin = RoutePoint(x: 0, y: 0)

    /// Faces the nearest place that can have a label, or north.
    private func simulatedView(_ trip: ARTrip, from user: RoutePoint) -> RoutePoint {
        if street.walk != nil, let text = ProcessInfo.processInfo.environment["GEOAR_SIM_FACE"], let landmark = Double(text) {
            let bearing = landmark * .pi / 180 - SimulatedStreet.Walk.bearing(0)
            return RoutePoint(x: sin(bearing), y: -cos(bearing))
        }
        let near = trip.places.map { ($0.point, $0.point.distance(to: user)) }.filter { $0.1 > 5 && $0.1 <= 150 }
        guard let (point, meters) = near.min(by: { $0.1 < $1.1 }) else { return RoutePoint(x: 0, y: -1) }
        return RoutePoint(x: (point.x - user.x) / meters, y: (point.y - user.y) / meters)
    }
    #endif

    private func align(_ trip: ARTrip, _ camera: Camera) {
        guard camera.trackingNormal, trip.guiding || trip.exploring, let fix = trip.fixTime, fix != lastFix,
              abs(fix.timeIntervalSinceNow) < 5, let accuracy = trip.accuracy,
              var matched = trip.exploring ? trip.position : trip.progress.flatMap({ trip.route.point(at: $0) }) else { return }
        #if targetEnvironment(simulator)
        if !trip.exploring, let walked = simulatedProgress.flatMap({ trip.route.point(at: $0) }) { matched = walked }
        #endif
        lastFix = fix
        // The fix was already matched to the route, so the path starts where the user walks.
        alignment.add(route: matched, world: camera.ground, accuracy: accuracy)
    }

    private func alignCourse(_ trip: ARTrip, _ camera: Camera) {
        guard let fix = trip.fixTime, fix != lastCourse, abs(fix.timeIntervalSinceNow) < 5,
              let course = trip.course, course >= 0, let speed = trip.speed, speed >= ARGuide.courseSpeed,
              hypot(camera.forward.x, camera.forward.z) > 0.25 else { return }
        lastCourse = fix
        let facing = ARGuide.bearing(RoutePoint(x: 0, y: 0), RoutePoint(x: Double(camera.forward.x), y: Double(camera.forward.z)))
        alignment.follow(course: course, camera: facing, first: !courseKnown)
        courseKnown = true
    }

    private func bearing(_ camera: Camera) -> Int? {
        guard hypot(camera.forward.x, camera.forward.z) > 0.25 else { return nil }
        let forward = ARAlignment.rotate(RoutePoint(x: Double(camera.forward.x), y: Double(camera.forward.z)), -alignment.yaw)
        let degrees = Int(ARGuide.bearing(RoutePoint(x: 0, y: 0), forward).rounded())
        return (degrees + 360) % 360
    }

    private func findGround(_ camera: Camera) {
        #if targetEnvironment(simulator)
        groundHeight = 0
        groundSeen = clock
        #else
        for part in [0.7, 0.82] {
            let point = CGPoint(x: view.bounds.midX, y: view.bounds.height * part)
            let hit = view.raycast(from: point, allowing: .existingPlaneGeometry, alignment: .horizontal).first
                ?? view.raycast(from: point, allowing: .estimatedPlane, alignment: .horizontal).first
            guard let y = hit?.worldTransform.columns.3.y else { continue }
            // Ignore tables, walls and floors of other levels.
            let below = camera.position.y - y
            guard below >= 0.8, below <= 2.2 else { continue }
            groundHeight = groundHeight.map { abs($0 - y) > 0.6 ? y : $0 + (y - $0) * 0.3 } ?? y
            groundSeen = clock
            return
        }
        #endif
    }

    private func check(_ trip: ARTrip, _ camera: Camera?) {
        let fresh = trip.fixTime.map { abs($0.timeIntervalSinceNow) < 15 } ?? false
        // Someone who looks up keeps the ground found while walking on it.
        let below = zip(camera, groundHeight).map { $0.position.y - $1 }
        let groundFound = below.map { $0 >= 0.6 && $0 <= 2.4 } ?? false && clock - groundSeen < 20
        let conditions = ARConditions(onRoute: trip.guiding || trip.arrived || trip.exploring, accuracy: fresh ? trip.accuracy : nil,
                                      headingAccuracy: trip.headingAccuracy, cameraReady: camera != nil,
                                      trackingNormal: camera?.trackingNormal ?? false, groundFound: groundFound || trip.exploring,
                                      tooHot: ProcessInfo.processInfo.thermalState == .critical,
                                      driving: driving, courseKnown: courseKnown)
        saveHeat()
        gate.update(conditions.mode, at: clock)
        if mode != gate.mode { mode = gate.mode }

        var angle: Double?
        if mode == .approximate, let camera, let position = trip.position, let accuracy = trip.accuracy,
           hypot(camera.forward.x, camera.forward.z) > 0.25,
           let target = ARGuide.approximateBearing(route: trip.route, from: position, progress: trip.progress ?? 0,
                                                   nextTurn: trip.nextTurn, accuracy: accuracy) {
            let forward = ARAlignment.rotate(RoutePoint(x: Double(camera.forward.x), y: Double(camera.forward.z)), -alignment.yaw)
            angle = ARGuide.wrap(target - ARGuide.bearing(RoutePoint(x: 0, y: 0), forward)).rounded()
        }
        if approximateAngle != angle { approximateAngle = angle }
    }

    /// On a long walk the phone warms up. Leaving out the outline of pedestrians keeps the rest running longer.
    private func saveHeat() {
        #if !targetEnvironment(simulator)
        guard ProcessInfo.processInfo.thermalState.rawValue >= ProcessInfo.ThermalState.serious.rawValue,
              let configuration = view.session.configuration as? ARWorldTrackingConfiguration,
              configuration.frameSemantics.contains(.personSegmentationWithDepth) else { return }
        configuration.frameSemantics.remove(.personSegmentationWithDepth)
        view.session.run(configuration)
        #endif
    }

    private func zip<A, B>(_ a: A?, _ b: B?) -> (A, B)? {
        guard let a, let b else { return nil }
        return (a, b)
    }

    /// Nearest places in view. Names that would overlap stack upward, and the rest are left out.
    private func placeLabels(_ trip: ARTrip, _ camera: Camera) -> [ARLabel] {
        var result: [ARLabel] = []
        // The turn comes first: next to its sign only the beam stays.
        let hasSign = (driving || content.isEnabled) && sign.root.isEnabled
        if !hasSign, let beaconPlace, let position = trip.position, let spot = view.project(beaconPlace),
           dot(beaconPlace - camera.position, camera.forward) > 1, view.bounds.insetBy(dx: 60, dy: 0).contains(CGPoint(x: spot.x, y: view.bounds.midY)) {
            let y = min(max(spot.y - 40, view.bounds.height * 0.3), view.bounds.height * (mode == .full || mode == .driving ? 0.5 : 0.3))
            result.append(ARLabel(id: ARLabel.destination, name: trip.destinationName,
                                  meters: position.distance(to: trip.destination).rounded(), x: labelX(spot.x), y: y.rounded(), isFar: true))
        }
        guard mode == .full, !trip.arrived, let user = alignment.route(camera.ground) else { return result }
        let limit = trip.exploring ? 6 : 3
        let bounds = view.bounds.insetBy(dx: 60, dy: 0)
        let band = (view.bounds.height * 0.26)...(view.bounds.height * (trip.exploring ? 0.58 : 0.7))
        var candidates: [(id: String, name: String, meters: Double, point: RoutePoint, height: Float)] = []
        for place in trip.places {
            let meters = place.point.distance(to: user)
            // The destination already has its own pin.
            let isDestination = !trip.exploring && place.point.distance(to: trip.destination) <= 18
            if meters > 5, meters <= 150, !isDestination {
                candidates.append((place.id, place.name, meters, place.point, camera.position.y + 0.5))
            }
        }
        candidates.sort { $0.meters < $1.meters }
        let away = trip.destination.distance(to: user)
        if !trip.exploring, away > 3, away < Self.destinationRange - 4 {
            let top = Float(ARPin.top(away: away, arrived: false) + 0.03 * away)
            candidates.insert((ARLabel.destination, trip.destinationName, away, trip.destination, (groundHeight ?? 0) + top), at: 0)
        }
        for item in candidates where result.count < limit {
            guard let world = alignment.world(item.point) else { continue }
            let position = SIMD3<Float>(Float(world.x), item.height, Float(world.y))
            guard dot(position - camera.position, camera.forward) > 1, let spot = view.project(position),
                  spot.x >= bounds.minX, spot.x <= bounds.maxX, spot.y > -0.2 * view.bounds.height, spot.y <= band.upperBound else { continue }
            // The name of the destination stands above its pin.
            let isPin = item.id == ARLabel.destination
            let lowest = isPin ? view.bounds.height * 0.19 : band.lowerBound
            let x = labelX(spot.x), wanted = spot.y - (isPin ? 26 : 0)
            // With the phone tilted down the horizon leaves the band, so names line up below the instruction.
            let clamped = wanted < lowest
            var y = max(wanted, lowest)
            func overlaps(_ label: ARLabel) -> Bool { abs(label.x - x) < 170 && abs(label.y - y) < 52 }
            while result.contains(where: overlaps) { y += clamped ? 54 : -54 }
            guard y >= lowest, y <= band.upperBound else { continue }
            result.append(ARLabel(id: item.id, name: item.name, meters: item.meters.rounded(), x: x, y: y.rounded()))
        }
        return result
    }

    private func seesSign(_ camera: Camera) -> Bool {
        guard driving || content.isEnabled, sign.root.isEnabled else { return false }
        let place = sign.root.position(relativeTo: nil)
        guard dot(place - camera.position, camera.forward) > 1, let spot = view.project(place) else { return false }
        return view.bounds.insetBy(dx: 40, dy: 40).contains(spot)
    }

    /// Keeps the whole name on the screen.
    private func labelX(_ x: CGFloat) -> CGFloat { min(max(x, 112), max(112, view.bounds.width - 112)).rounded() }

    /// Glides to the corrected position instead of jumping with every fix.
    private func place() {
        guard let target = alignment.world(origin) else { return }
        let position = SIMD3<Float>(Float(target.x), groundHeight ?? 0, Float(target.y))
        let rotation = simd_quatf(angle: Float(alignment.yaw), axis: [0, 1, 0])
        if distance(content.position, position) > 8 || lastRibbon == nil {
            content.position = position
            content.orientation = rotation
        } else {
            content.position += (position - content.position) * 0.06
            content.orientation = simd_slerp(content.orientation, rotation, 0.06)
        }
    }

    // MARK: Objects

    private func buildScene(_ look: ARLook) {
        content.isEnabled = false
        ribbon.model = ARMeshes.flat(width: 0.01, depth: 0.01).map {
            ModelComponent(mesh: $0, materials: [ARSprites.material(ARSprites.ribbon(look.core))])
        }
        ribbon.position.y = 0.02
        ARModels.setOrder(ribbon, 2)
        content.addChild(ribbon)
        let count = Int(((Self.arrowRange.upperBound - Self.arrowRange.lowerBound) / Self.arrowSpacing).rounded(.up)) + 1
        for _ in 0..<count {
            let arrow = ARArrow(look)
            arrows.append(arrow)
            content.addChild(arrow.root)
        }
        if driving {
            sign.root.isEnabled = false
            anchor.addChild(sign.root)
        } else {
            content.addChild(sign.root)
        }
        content.addChild(pin.root)
        feet.root.isEnabled = false
        anchor.addChild(feet.root)
        beacon.root.isEnabled = false
        anchor.addChild(beacon.root)
    }

    private func local(_ point: RoutePoint, _ height: Float) -> SIMD3<Float> {
        [Float(point.x - origin.x), height, Float(point.y - origin.y)]
    }

    private func draw(_ trip: ARTrip, _ camera: Camera, _ progress: Double) {
        let user = alignment.route(camera.ground) ?? RoutePoint(x: 0, y: 0)
        if lastRibbon.map({ abs($0 - progress) > 0.5 }) ?? true {
            // Keep vertices near zero so long routes stay precise.
            if let p = trip.route.point(at: progress) {
                if lastRibbon == nil {
                    origin = p
                    place()
                } else if p.distance(to: origin) > 30 {
                    // A compass correction turns the scene around its origin. Far from it, a small turn
                    // would swing the path by many meters, so the origin follows the user.
                    content.position += content.orientation.act(local(p, 0))
                    origin = p
                }
            }
            lastRibbon = progress
            let start = min(trip.route.total, progress + 0.8)
            let end = min(trip.route.total, start + Self.ribbonLength)
            let mesh = trip.arrived || end - start < 1 ? nil
                : ARMeshes.ribbon(route: trip.route, from: start, to: end, width: 0.95, origin: origin)
            hasRibbon = mesh != nil
            if let mesh { ribbon.model?.mesh = mesh }
        }
        // The lit path helps someone who stands still. While walking, the arrows are enough.
        ribbon.isEnabled = hasRibbon && !trip.walking && !trip.arrived
        drawArrows(trip, progress)
        drawSign(trip, user, progress)
        drawPin(trip, user)
    }

    /// Arrows that flow forward along the route, growing in near the user and shrinking out ahead.
    private func drawArrows(_ trip: ARTrip, _ progress: Double) {
        let near = Self.arrowRange.lowerBound, far = Self.arrowRange.upperBound, spacing = Self.arrowSpacing
        let phase = trip.reduceMotion ? 0 : (motion * 0.5).truncatingRemainder(dividingBy: 1) * spacing
        let first = ((progress + near - phase) / spacing).rounded(.up) * spacing + phase
        let end = trip.route.total - 0.8
        for (i, arrow) in arrows.enumerated() {
            let at = first + Double(i) * spacing, ahead = at - progress
            guard !trip.arrived, at < end, ahead < far, let p = trip.route.point(at: at),
                  let d = trip.route.tangent(at: at) else { arrow.root.isEnabled = false; continue }
            func ramp(_ value: Double) -> Double { max(0, min(1, value)) }
            let size = ramp((ahead - near) / 0.95) * ramp((far - ahead) / 1.3) * ramp((end - at) / 1.2)
            let lift = trip.reduceMotion ? 0.1 : 0.1 + 0.02 * sin(2 * .pi * (motion * 0.5 - ahead / 7))
            arrow.place(local(p, 0), yaw: Float(atan2(-d.x, -d.y)), size: Float(size), lift: Float(lift))
        }
    }

    private func drawSign(_ trip: ARTrip, _ user: RoutePoint, _ progress: Double) {
        guard !trip.arrived, let at = trip.nextTurn, at - progress > 2, at - progress < Self.turnRange,
              let corner = trip.route.point(at: at), let turn = trip.turnSide.map({ $0 * 90 }) ?? trip.route.turn(at: at) else {
            sign.root.isEnabled = false
            return
        }
        let away = user.distance(to: corner)
        guard away > 0.5 else { return }
        sign.root.isEnabled = true
        // Never closer than 4.5 m, so the sign does not fill the screen at the corner itself.
        let shown = max(4.5, away)
        let spot = RoutePoint(x: user.x + (corner.x - user.x) / away * shown, y: user.y + (corner.y - user.y) / away * shown)
        // Larger when far, so it stays readable.
        let scale = Float((0.65 + 0.0425 * shown) * ARGuide.ease((Self.turnRange - (at - progress)) / 4))
        sign.root.position = local(spot, Float(1.6 + 0.12 * shown))
        sign.root.scale = SIMD3(repeating: max(0.01, scale))
        sign.root.orientation = simd_quatf(angle: Float(atan2(user.x - spot.x, user.y - spot.y)), axis: [0, 1, 0])
        let pulse = trip.reduceMotion ? 0 : 0.5 + 0.5 * sin(2 * .pi * motion * 0.6)
        sign.show(abs(turn) < 30 ? .straight : turn < 0 ? .left : .right, TravelFormat.distance(at - progress), pulse: Float(pulse))
    }

    /// Stands in the direction of the turn, a little above the middle of the picture however the mount is tilted,
    /// because the road surface is not tracked and the instruction needs the space above.
    private func drawDrivingSign(_ trip: ARTrip, _ camera: Camera?) {
        sign.root.isEnabled = false
        guard mode == .driving, trip.guiding, let camera, let matched = trip.progress, let at = trip.nextTurn else { return }
        let age = trip.fixTime.map { -$0.timeIntervalSinceNow } ?? 0
        let progress = ARGuide.ahead(matched, speed: trip.speed ?? 0, age: age, total: trip.route.total)
        let left = at - progress
        // On a winding road the sign follows the road first and points at the corner on the last 120 m.
        guard left > 5, left < Self.drivingTurnRange, let user = trip.route.point(at: progress),
              let target = trip.route.point(at: min(at, progress + 120)),
              let turn = trip.turnSide.map({ $0 * 90 }) ?? trip.route.turn(at: at) else { return }
        let away = user.distance(to: target)
        guard away > 0.5 else { return }
        let direction = ARAlignment.rotate(RoutePoint(x: (target.x - user.x) / away, y: (target.y - user.y) / away), alignment.yaw)
        let shown = Float(ARGuide.signDistance(left, range: Self.drivingTurnRange))
        let ahead = SIMD3<Float>(Float(direction.x), 0, Float(direction.y))
        sign.root.isEnabled = true
        let tilt = camera.forward.y / max(0.25, hypot(camera.forward.x, camera.forward.z))
        sign.root.position = camera.position + ahead * shown + [0, (tilt + 0.1) * shown, 0]
        sign.root.scale = SIMD3(repeating: (0.65 + 0.0425 * shown) * Float(ARGuide.ease((Self.drivingTurnRange - left) / 20)))
        sign.root.orientation = simd_quatf(angle: atan2(-ahead.x, -ahead.z), axis: [0, 1, 0])
        let pulse = trip.reduceMotion ? 0 : 0.5 + 0.5 * sin(2 * .pi * motion * 0.6)
        sign.show(abs(turn) < 30 ? .straight : turn < 0 ? .left : .right, TravelFormat.distance(left), pulse: Float(pulse))
    }

    private func drawPin(_ trip: ARTrip, _ user: RoutePoint) {
        var spot = trip.destination
        if trip.arrived {
            if arrivalSpot == nil {
                arrivalSpot = Self.arrivalSpot(trip, user)
            }
            spot = arrivalSpot ?? spot
        } else {
            arrivalSpot = nil
        }
        let away = user.distance(to: spot)
        pin.place(local(spot, 0), yaw: Float(atan2(user.x - spot.x, user.y - spot.y)),
                  away: away, grow: trip.arrived ? 1 : ARGuide.ease((Self.destinationRange - away) / 8), arrived: trip.arrived,
                  bob: trip.reduceMotion ? 0 : sin(motion * .pi))
    }

    /// Trips end a few meters early or late, so the pin would often stand on the user. It keeps a small distance ahead.
    private static func arrivalSpot(_ trip: ARTrip, _ user: RoutePoint) -> RoutePoint {
        let away = user.distance(to: trip.destination), gap = 6.0
        guard away < gap, let last = trip.route.segments.last(where: { $0.length > 0 }) else { return trip.destination }
        return RoutePoint(x: user.x + (last.end.x - last.start.x) / last.length * gap,
                          y: user.y + (last.end.y - last.start.y) / last.length * gap)
    }

    /// Points toward a destination that is out of sight. It needs the compass but not an exact position,
    /// because GPS errors hardly change the direction of something far away.
    private func drawBeacon(_ trip: ARTrip, _ camera: Camera?) {
        beaconPlace = nil
        defer { beacon.root.isEnabled = beaconPlace != nil }
        guard let camera, camera.trackingNormal, trip.guiding, mode.isAvailable, let position = trip.position,
              courseKnown || trip.headingAccuracy.map({ $0 >= 0 && $0 <= 25 }) ?? false else { return }
        let away = position.distance(to: trip.destination)
        guard away >= (driving ? 15 : Self.destinationRange - 4), away <= Self.beaconRange else { return }
        let direction = ARAlignment.rotate(RoutePoint(x: (trip.destination.x - position.x) / away,
                                                      y: (trip.destination.y - position.y) / away), alignment.yaw)
        let ahead = SIMD3<Float>(Float(direction.x), 0, Float(direction.y))
        beacon.root.position = camera.position + ahead * 55 - [0, 1.5, 0]
        beacon.root.orientation = simd_quatf(angle: atan2(-ahead.x, -ahead.z), axis: [0, 1, 0])
        beaconPlace = camera.position + ahead * 55 + [0, 4, 0]
    }

    /// Follows the camera itself, not the route, so it also works while the position is uncertain.
    private func drawFeet(_ trip: ARTrip, _ camera: Camera?) {
        guard let camera, let groundHeight, trip.guiding, mode == .full || mode == .approximate else {
            feet.root.isEnabled = false
            return
        }
        feet.root.isEnabled = true
        feet.show(certain: mode == .full)
        feet.root.position = [camera.position.x, groundHeight, camera.position.z]
        if hypot(camera.forward.x, camera.forward.z) > 0.25 {
            feet.root.orientation = simd_quatf(angle: atan2(-camera.forward.x, -camera.forward.z), axis: [0, 1, 0])
        }
    }
}
