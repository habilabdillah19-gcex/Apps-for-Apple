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
    /// No route: only the places around the user are shown.
    var exploring = false
    var places: [ARPlace] = []
}

struct ARPlace {
    let id: String
    let name: String
    let point: RoutePoint

    init(_ place: SavedPlace, _ frame: LocalFrame) {
        id = place.id
        name = place.name.count > 32 ? "\(place.name.prefix(29))…" : place.name
        point = frame.point(MKMapPoint(CLLocationCoordinate2D(latitude: place.latitude, longitude: place.longitude)))
    }
}

/// A place name at its position on the screen.
struct ARLabel: Identifiable, Equatable {
    let id: String
    let name: String
    let meters: Double
    let x: CGFloat
    let y: CGFloat
}

/// Owns the camera session and the 3D objects. In the simulator, which has no camera,
/// a virtual camera stands on the route so the scene can still be checked.
@MainActor
final class ARRouteController: ObservableObject {
    @Published private(set) var mode: ARMode = .unavailable("Menyiapkan kamera…")
    /// Degrees from straight ahead to the route, for the approximate mode.
    @Published private(set) var approximateAngle: Double?
    @Published private(set) var labels: [ARLabel] = []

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
    private var clock = 0.0
    private var lastCheck = -Double.infinity
    private var lastStyle = -Double.infinity
    private var lastLabels = -Double.infinity
    private var signTurn: Double?
    private var updates: Cancellable?

    private let ribbon = ModelEntity()
    private let sign = ModelEntity()
    private let pin = ModelEntity()
    private let pillar = ModelEntity()
    private let ring = ModelEntity()
    private var chevrons: [ModelEntity] = []
    private var chevronTexture: TextureResource?
    private var signTextures: [String: TextureResource] = [:]

    private static let ribbonLength = 25.0
    private static let chevronSpacing = 2.5
    private static let chevronRange = 1.5...14.0
    private static let destinationRange = 60.0

    init(color: UIColor) {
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
        buildScene(color)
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
        #if !targetEnvironment(simulator)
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
        #endif
        alignment = ARAlignment()
        groundHeight = nil
        updates = view.scene.subscribe(to: SceneEvents.Update.self) { [weak self] event in
            MainActor.assumeIsolated { self?.frame(event.deltaTime) }
        }
    }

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
        #endif
        guard let trip else { return }
        let camera = readCamera(trip)
        if let camera { align(trip, camera) }
        if clock - lastCheck >= 0.25 {
            lastCheck = clock
            if let camera { findGround(camera) }
            check(trip, camera)
        }
        if clock - lastLabels >= 0.1 {
            lastLabels = clock
            let new = camera.map { placeLabels(trip, $0) } ?? []
            if labels != new { labels = new }
        }
        let visible = mode == .full && alignment.isReady && (trip.guiding || trip.arrived)
        content.isEnabled = visible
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
        var forward = SIMD3<Float>(Float(d.x), trip.exploring ? -0.1 : -0.25, Float(d.y))
        if street.photo != nil {
            typealias Photo = SimulatedStreet.Photo
            let yaw = Photo.yaw + 0.006 * sin(Float(clock) * 1.3), pitch = Photo.pitch + 0.004 * sin(Float(clock) * 2.1)
            forward = [simulatedAxis.x * cos(yaw) - simulatedAxis.y * sin(yaw), -pitch, simulatedAxis.y * cos(yaw) + simulatedAxis.x * sin(yaw)]
            simulatedCamera.camera.fieldOfViewInDegrees = Photo.fieldOfView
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

    private func simulatedWalk(_ trip: ARTrip) -> (RoutePoint, RoutePoint)? {
        guard let target = trip.progress else { return nil }
        let at = simulatedProgress.map { $0 + (target - $0) * min(1, simulatedStep * 2.5) } ?? target
        simulatedProgress = at
        if simulatedStart == nil { simulatedStart = at }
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
        let walked = max(0, (simulatedProgress ?? 0) - (simulatedStart ?? 0))
        street.follow(camera.position, axis: simulatedAxis, zoom: Float(1 + 0.3 * min(1, walked / 150)))
    }
    private var streetOrigin = RoutePoint(x: 0, y: 0)

    /// Faces the nearest place that can have a label, or north.
    private func simulatedView(_ trip: ARTrip, from user: RoutePoint) -> RoutePoint {
        if street.photo != nil, let name = ProcessInfo.processInfo.environment["GEOAR_SIM_FACE"],
           let place = trip.places.first(where: { $0.name.localizedCaseInsensitiveContains(name) }) {
            let meters = max(1, place.point.distance(to: user))
            let d = RoutePoint(x: (place.point.x - user.x) / meters, y: (place.point.y - user.y) / meters)
            let c = cos(SimulatedStreet.Photo.landmark), s = sin(SimulatedStreet.Photo.landmark)
            return RoutePoint(x: d.x * c + d.y * s, y: d.y * c - d.x * s)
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
                                      trackingNormal: camera?.trackingNormal ?? false, groundFound: groundFound || trip.exploring)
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

    private func zip<A, B>(_ a: A?, _ b: B?) -> (A, B)? {
        guard let a, let b else { return nil }
        return (a, b)
    }

    /// Nearest places in view. Names that would overlap stack upward, and the rest are left out.
    private func placeLabels(_ trip: ARTrip, _ camera: Camera) -> [ARLabel] {
        guard mode == .full, !trip.arrived, let user = alignment.route(camera.ground) else { return [] }
        let limit = trip.exploring ? 6 : 2
        var bounds = view.bounds.insetBy(dx: 60, dy: 0)
        // On a wide screen the route cards cover the left side.
        if !trip.exploring, bounds.width > bounds.height {
            bounds = CGRect(x: 480, y: 0, width: max(0, view.bounds.width - 540), height: bounds.height)
        }
        let band = (view.bounds.height * 0.26)...(view.bounds.height * 0.7)
        var result: [ARLabel] = []
        var nearby: [(place: ARPlace, meters: Double)] = []
        for place in trip.places {
            let meters = place.point.distance(to: user)
            // The destination already has its own pin.
            let isDestination = !trip.exploring && place.point.distance(to: trip.destination) <= 18
            if meters > 5, meters <= 150, !isDestination { nearby.append((place, meters)) }
        }
        nearby.sort { $0.meters < $1.meters }
        for (place, meters) in nearby where result.count < limit {
            guard let world = alignment.world(place.point) else { continue }
            let position = SIMD3<Float>(Float(world.x), camera.position.y + 0.5, Float(world.y))
            guard dot(position - camera.position, camera.forward) > 1, let spot = view.project(position),
                  spot.x >= bounds.minX, spot.x <= bounds.maxX, spot.y > -0.2 * view.bounds.height, spot.y <= band.upperBound else { continue }
            // With the phone tilted down the horizon leaves the band, so names line up below the top card.
            let clamped = spot.y < band.lowerBound
            var y = max(spot.y, band.lowerBound)
            func overlaps(_ label: ARLabel) -> Bool { abs(label.x - spot.x) < 170 && abs(label.y - y) < 52 }
            while result.contains(where: overlaps) { y += clamped ? 54 : -54 }
            guard band.contains(y) else { continue }
            result.append(ARLabel(id: place.id, name: place.name, meters: meters.rounded(), x: spot.x.rounded(), y: y.rounded()))
        }
        return result
    }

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

    private func buildScene(_ color: UIColor) {
        content.isEnabled = false
        chevronTexture = ARSprites.chevron(color)
        signTextures["left"] = ARSprites.sign(turn: -90, color)
        signTextures["right"] = ARSprites.sign(turn: 90, color)
        signTextures["straight"] = ARSprites.sign(turn: nil, color)
        // Draw order for the transparent layers. iOS 17 sorts them by distance instead.
        var setOrder: (Entity, Int32) -> Void = { _, _ in }
        if #available(iOS 18.0, *) {
            let group = ModelSortGroup(depthPass: nil)
            setOrder = { $0.components.set(ModelSortGroupComponent(group: group, order: $1)) }
        }
        func add(_ entity: ModelEntity, _ mesh: MeshResource?, _ texture: TextureResource?, order: Int32) {
            if let mesh { entity.model = ModelComponent(mesh: mesh, materials: [material(texture, 1)]) }
            setOrder(entity, order)
            content.addChild(entity)
        }
        add(ribbon, ARMeshes.flat(width: 0.01, depth: 0.01), ARSprites.ribbon(color), order: 0)
        add(ring, ARMeshes.flat(width: 1.6, depth: 1.6), ARSprites.ring(), order: 1)
        for _ in 0..<6 {
            let chevron = ModelEntity()
            add(chevron, ARMeshes.flat(width: 1, depth: 1), chevronTexture, order: 2)
            chevrons.append(chevron)
        }
        add(pillar, ARMeshes.upright(width: 0.7, height: 12), ARSprites.pillar(), order: 3)
        add(pin, ARMeshes.upright(width: 0.8, height: 1.2), ARSprites.pin(), order: 4)
        add(sign, ARMeshes.upright(width: 1, height: 1), signTextures["straight"], order: 5)
        ribbon.position.y = 0.02
        ring.position.y = 0.03
    }

    private func material(_ texture: TextureResource?, _ opacity: Double) -> UnlitMaterial {
        var material = UnlitMaterial()
        material.color = .init(tint: .white, texture: texture.map { .init($0) })
        material.blending = .transparent(opacity: .init(floatLiteral: Float(max(0, min(1, opacity)))))
        return material
    }

    private func setOpacity(_ entity: ModelEntity, _ opacity: Double) {
        entity.isEnabled = opacity > 0.01
        guard entity.isEnabled, var material = entity.model?.materials.first as? UnlitMaterial else { return }
        material.blending = .transparent(opacity: .init(floatLiteral: Float(min(1, opacity))))
        entity.model?.materials = [material]
    }

    private func local(_ point: RoutePoint, _ height: Float) -> SIMD3<Float> {
        [Float(point.x - origin.x), height, Float(point.y - origin.y)]
    }

    private func draw(_ trip: ARTrip, _ camera: Camera, _ progress: Double) {
        let user = alignment.route(camera.ground) ?? RoutePoint(x: 0, y: 0)
        if lastRibbon.map({ abs($0 - progress) > 0.5 }) ?? true {
            // Keep vertices near zero so long routes stay precise.
            if lastRibbon == nil, let p = trip.route.point(at: progress) { origin = p; place() }
            lastRibbon = progress
            let start = min(trip.route.total, progress + 0.8)
            let end = min(trip.route.total, start + Self.ribbonLength)
            let mesh = trip.arrived || end - start < 1 ? nil
                : ARMeshes.ribbon(route: trip.route, from: start, to: end, width: 0.95, origin: origin)
            ribbon.isEnabled = mesh != nil
            if let mesh { ribbon.model?.mesh = mesh }
        }
        guard clock - lastStyle >= 1.0 / 15 else { return }
        lastStyle = clock
        // Effects step back while walking so the street stays easy to see.
        let calm = trip.walking ? 0.55 : 1.0
        if trip.arrived { ribbon.isEnabled = false }
        drawChevrons(trip, progress)
        drawSign(trip, camera, user, progress, calm)
        drawDestination(trip, user, calm)
    }

    private func drawChevrons(_ trip: ARTrip, _ progress: Double) {
        let near = Self.chevronRange.lowerBound, far = Self.chevronRange.upperBound
        let first = ((progress + near) / Self.chevronSpacing).rounded(.up) * Self.chevronSpacing
        for (i, chevron) in chevrons.enumerated() {
            let at = first + Double(i) * Self.chevronSpacing
            guard !trip.arrived, at < trip.route.total - 1, let p = trip.route.point(at: at),
                  let d = trip.route.tangent(at: at) else { chevron.isEnabled = false; continue }
            chevron.position = local(p, 0.05)
            chevron.orientation = simd_quatf(angle: Float(atan2(-d.x, -d.y)), axis: [0, 1, 0])
            let pulse = trip.reduceMotion ? 0.85 : 0.82 + 0.16 * sin(clock * 2.3 - at / Self.chevronSpacing * 0.84)
            setOpacity(chevron, ARGuide.opacity(ahead: at - progress, near: near, far: far) * pulse)
        }
    }

    private func drawSign(_ trip: ARTrip, _ camera: Camera, _ user: RoutePoint, _ progress: Double, _ calm: Double) {
        guard !trip.arrived, let at = trip.nextTurn, at - progress > 2, at - progress < 30,
              let p = trip.route.point(at: at), let turn = trip.turnSide.map({ $0 * 90 }) ?? trip.route.turn(at: at) else {
            sign.isEnabled = false
            return
        }
        let name = abs(turn) < 30 ? "straight" : turn < 0 ? "left" : "right"
        if signTurn != turn {
            signTurn = turn
            sign.model?.materials = [material(signTextures[name], 1)]
        }
        // Grows with distance, so the turn stays readable from 30 m.
        let scale = Float(max(0.8, min(2.4, user.distance(to: p) / 9)))
        sign.scale = [scale, scale, scale]
        sign.position = local(p, 1.1)
        face(sign, user)
        setOpacity(sign, calm * ARGuide.ease((30 - (at - progress)) / 4))
    }

    private func drawDestination(_ trip: ARTrip, _ user: RoutePoint, _ calm: Double) {
        let away = user.distance(to: trip.destination)
        let opacity = calm * ARGuide.ease((Self.destinationRange - away) / 8)
        let bob = trip.reduceMotion ? 0 : Float(0.08 * sin(clock * 2))
        let scale = Float(max(1, min(3, away / 12)))
        ring.position = local(trip.destination, 0.03)
        pillar.position = local(trip.destination, 0)
        // Slightly in front of the pillar, so the two flat images never intersect.
        let toward = away > 1 ? 0.3 / away : 0
        pin.position = local(RoutePoint(x: trip.destination.x + (user.x - trip.destination.x) * toward,
                                        y: trip.destination.y + (user.y - trip.destination.y) * toward), 1.2 + bob)
        pin.scale = [scale, scale, scale]
        face(pillar, user)
        face(pin, user)
        setOpacity(ring, opacity)
        setOpacity(pillar, opacity * 0.8)
        setOpacity(pin, opacity)
    }

    private func face(_ entity: Entity, _ user: RoutePoint) {
        let dx = user.x - origin.x - Double(entity.position.x)
        let dz = user.y - origin.y - Double(entity.position.z)
        guard hypot(dx, dz) > 0.3 else { return }
        entity.orientation = simd_quatf(angle: Float(atan2(dx, dz)), axis: [0, 1, 0])
    }
}
