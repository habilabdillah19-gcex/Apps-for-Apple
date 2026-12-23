import CoreLocation
import MapKit
import XCTest

/// Drives the app for the showcase video. It only runs in the Showcase workflow.
/// Every tap and scene is printed with its time, so the video can show a pointer there.
final class ShowcaseTests: XCTestCase {
    private var start = CLLocationCoordinate2D(latitude: -6.6015, longitude: 106.8052)
    private var app: XCUIApplication!

    override func setUp() { continueAfterFailure = false }

    private func log(_ text: String) {
        print("SHOWCASE \(String(format: "%.3f", Date().timeIntervalSince1970)) \(text)")
    }

    private struct Missing: Error { let element: String }

    private func pause(_ seconds: Double) { usleep(UInt32(seconds * 1_000_000)) }

    private func tap(_ element: XCUIElement, timeout: Double = 30) throws {
        // An async test goes on after a failed assertion, so a missing control has to end the recording itself.
        guard element.waitForExistence(timeout: timeout) else { throw Missing(element: "\(element)") }
        let frame = element.frame, size = app.frame.size
        tap(at: CGVector(dx: frame.midX / size.width, dy: frame.midY / size.height), named: element.label)
    }

    private func tap(at offset: CGVector, named name: String) {
        let target = app.coordinate(withNormalizedOffset: offset)
        log(String(format: "tap %.4f %.4f ", offset.dx, offset.dy) + name)
        target.tap()
        log("tapped")
    }

    private func move(to coordinate: CLLocationCoordinate2D) {
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(
            coordinate: coordinate, altitude: 0, horizontalAccuracy: 5, verticalAccuracy: 5, timestamp: Date()))
    }

    private struct Walk { let start: CLLocationCoordinate2D; let route: MKRoute; let gap: Double; let bend: Double; let turns: Int }

    /// A short walk to the monument that is as straight as possible, because the photo cannot turn.
    private func bestWalk(to place: MKMapItem) async throws -> Walk {
        let center = place.placemark.coordinate, end = MKMapPoint(center)
        var found: [Walk] = []
        for bearing in stride(from: 0.0, to: 360, by: 30) {
            for meters in [150.0, 210] {
                let start = CLLocationCoordinate2D(
                    latitude: center.latitude + meters * cos(bearing * .pi / 180) / 111_000,
                    longitude: center.longitude + meters * sin(bearing * .pi / 180) / (111_000 * cos(center.latitude * .pi / 180)))
                let request = MKDirections.Request()
                request.source = MKMapItem(placemark: MKPlacemark(coordinate: start))
                request.destination = place
                request.transportType = .walking
                guard let route = try? await MKDirections(request: request).calculate().routes.first else { continue }
                let points = Array(UnsafeBufferPointer(start: route.polyline.points(), count: route.polyline.pointCount))
                guard points.count > 1 else { continue }
                var bend = 0.0
                for i in points.indices.dropFirst().dropLast() {
                    let a = atan2(points[i].y - points[i - 1].y, points[i].x - points[i - 1].x)
                    let b = atan2(points[i + 1].y - points[i].y, points[i + 1].x - points[i].x)
                    bend += abs(atan2(sin(b - a), cos(b - a))) * 180 / .pi
                }
                let turns = route.steps.filter { $0.instructions.contains("left") || $0.instructions.contains("right") }.count
                let walk = Walk(start: points[0].coordinate, route: route, gap: points[points.count - 1].distance(to: end), bend: bend, turns: turns)
                log(String(format: "candidate %.0f %.0f m %.0f gap %.0f bend %.0f turns %d ", bearing, meters, route.distance, walk.gap, bend, turns)
                    + route.steps.map(\.instructions).joined(separator: " | "))
                found.append(walk)
            }
        }
        let good = found.filter { $0.gap < 50 && $0.route.distance > 90 && $0.route.distance < 330 }
        return try XCTUnwrap((good.isEmpty ? found : good).min { $0.bend - Double(min($0.turns, 2)) * 40 < $1.bend - Double(min($1.turns, 2)) * 40 })
    }

    private func points(along route: MKRoute, spacing: Double) -> [CLLocationCoordinate2D] {
        let vertices = Array(UnsafeBufferPointer(start: route.polyline.points(), count: route.polyline.pointCount))
        var result = [vertices[0].coordinate]
        for (a, b) in zip(vertices, vertices.dropFirst()) {
            let steps = max(1, Int((a.distance(to: b) / spacing).rounded(.up)))
            for step in 1...steps {
                let t = Double(step) / Double(steps)
                result.append(MKMapPoint(x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t).coordinate)
            }
        }
        return result
    }

    private func choose(theme: String) throws {
        try tap(app.buttons["Jenis peta dan tema"])
        pause(1.2)
        try tap(app.buttons[theme])
        pause(3)
    }

    @MainActor
    func testShowcase() async throws {
        let environment = ProcessInfo.processInfo.environment
        try XCTSkipUnless(environment["SHOWCASE"] == "1", "Only for the showcase video")
        let request = MKLocalSearch.Request()
        request.naturalLanguageQuery = "Tugu Kujang"
        request.region = MKCoordinateRegion(center: start, latitudinalMeters: 2000, longitudinalMeters: 2000)
        let items = try await MKLocalSearch(request: request).start().mapItems
        for item in items { log("found \(item.name ?? "-") \(item.placemark.coordinate.latitude) \(item.placemark.coordinate.longitude)") }
        let monument = try XCTUnwrap(items.first { $0.name?.localizedCaseInsensitiveContains("Tugu Kujang") == true } ?? items.first)
        let walk = try await bestWalk(to: monument)
        log(String(format: "chosen %.6f %.6f gap %.0f bend %.0f", walk.start.latitude, walk.start.longitude, walk.gap, walk.bend))
        start = walk.start
        let path = points(along: walk.route, spacing: 1.2)
        move(to: start)

        app = XCUIApplication()
        app.launchEnvironment = ["GEOAR_SIM_PHOTO": environment["PHOTO"] ?? "", "GEOAR_SIM_FACE": "Kujang"]
        app.launch()
        XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20) || app.buttons["Atur Rumah"].exists)
        // Sent again, because a slow simulator can lose a position set before the launch.
        move(to: start)
        pause(8)
        log("scene beranda")
        pause(3)
        try tap(app.textFields["Cari tempat atau alamat"])
        for letter in "Tugu Kujang" { app.textFields["Cari tempat atau alamat"].typeText(String(letter)) }
        let result = app.buttons.matching(NSPredicate(format: "label BEGINSWITH[c] 'Tugu Kujang'")).firstMatch
        XCTAssertTrue(result.waitForExistence(timeout: 20))
        pause(2)
        try tap(result)
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
        log("scene pratinjau")
        pause(3)
        // The simulator sends a position only once, and the app does not trust one older than a minute.
        move(to: start)
        pause(0.5)
        try tap(app.buttons["Jalan kaki"])
        XCTAssertTrue(app.buttons["Mulai jalan"].waitForExistence(timeout: 30))
        pause(2.5)
        try tap(app.buttons["Petunjuk rute"])
        pause(2.5)
        try tap(app.buttons["Kelola tujuan"])
        pause(1)
        try tap(app.buttons["Tambah ke favorit"])
        pause(2)
        log("scene jalan")
        try tap(app.buttons["Mulai jalan"])
        var opened = false
        for (index, point) in path.enumerated() {
            move(to: point)
            pause(0.3)
            if !opened, index >= 12 {
                opened = true
                log("scene ar")
                try tap(app.buttons["Buka kamera AR"], timeout: 5)
            }
            if index == path.count / 2, app.buttons["Lanjut jalan"].exists { try tap(app.buttons["Lanjut jalan"]) }
            if index % 10 == 0 { log("walk \(index) of \(path.count)") }
        }
        let arrived = app.buttons["Selesai"]
        for index in 0..<30 where !arrived.exists {
            var end = path[path.count - 1]
            if index % 2 == 0 { end.latitude += 0.00002 }
            move(to: end)
            pause(0.5)
        }
        XCTAssertTrue(arrived.waitForExistence(timeout: 5))
        log("scene tiba")
        pause(5)
        try tap(arrived)
        pause(2)
        try tap(app.buttons["Jurnal"])
        log("scene jurnal")
        pause(4)
        try tap(app.buttons["Peta"])
        pause(1.5)

        move(to: start)
        pause(1)
        log("scene jelajah")
        try tap(app.buttons["Jelajah"])
        XCTAssertTrue(app.buttons["Tutup Jelajah AR"].waitForExistence(timeout: 5))
        func stand(_ count: Int) {
            for index in 0..<count {
                move(to: CLLocationCoordinate2D(latitude: start.latitude + Double(index % 2) * 0.000004, longitude: start.longitude))
                pause(0.3)
            }
        }
        stand(24)
        try tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Filter tempat'")).firstMatch)
        pause(1.2)
        try tap(app.buttons["Landmark"].firstMatch)
        stand(12)
        try tap(app.buttons["Tutup Jelajah AR"])
        pause(2)

        move(to: start)
        log("scene terang")
        try choose(theme: "Terang")
        try tap(app.buttons["Favorit"])
        pause(2.5)
        try tap(app.buttons.matching(NSPredicate(format: "label CONTAINS 'Tugu Kujang'")).firstMatch)
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30) || app.buttons["Mulai jalan"].exists)
        pause(3)
        try tap(app.buttons["Petunjuk rute"])
        pause(2)
        try tap(app.buttons["Coba simulasi rute ini"])
        pause(5)
        log("scene mendatar")
        XCUIDevice.shared.orientation = .landscapeLeft
        pause(9)
        log("scene selesai")
        XCUIDevice.shared.orientation = .portrait
    }
}
