import CoreLocation
import MapKit
import XCTest

/// Drives the app for the showcase video. It only runs in the Showcase workflow.
/// Every tap and scene is printed with its time, so the video can show a pointer there.
final class ShowcaseTests: XCTestCase {
    private let start = CLLocationCoordinate2D(latitude: -0.5030, longitude: 117.1210)
    private var app: XCUIApplication!

    override func setUp() { continueAfterFailure = false }

    private func log(_ text: String) {
        print("SHOWCASE \(String(format: "%.3f", Date().timeIntervalSince1970)) \(text)")
    }

    private func pause(_ seconds: Double) { usleep(UInt32(seconds * 1_000_000)) }

    private func tap(_ element: XCUIElement, timeout: Double = 30) {
        XCTAssertTrue(element.waitForExistence(timeout: timeout), "\(element)")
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

    private func walk(to home: CLLocationCoordinate2D, spacing: Double) async throws -> [CLLocationCoordinate2D] {
        let request = MKDirections.Request()
        request.source = MKMapItem(placemark: MKPlacemark(coordinate: start))
        request.destination = MKMapItem(placemark: MKPlacemark(coordinate: home))
        request.transportType = .walking
        request.requestsAlternateRoutes = true
        let routes = try await MKDirections(request: request).calculate().routes
        let route = try XCTUnwrap(routes.min { $0.expectedTravelTime < $1.expectedTravelTime })
        let vertices = UnsafeBufferPointer(start: route.polyline.points(), count: route.polyline.pointCount)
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

    @MainActor
    func testShowcase() async throws {
        try XCTSkipUnless(ProcessInfo.processInfo.environment["SHOWCASE"] == "1", "Only for the showcase video")
        // About 330 m along a longer walk, so that there are two street turns on the way.
        let far = try await walk(to: CLLocationCoordinate2D(latitude: -0.4950, longitude: 117.1480), spacing: 2)
        let home = far[min(far.count - 1, 170)]
        let points = try await walk(to: home, spacing: 2)
        move(to: start)
        app = XCUIApplication()
        let book = """
        {"home":{"name":"Rumah","latitude":\(home.latitude),"longitude":\(home.longitude)},"favorites":[],"historyEnabled":false,"recent":[]}
        """
        app.launchArguments = ["-geoar.places.v1", "<" + Data(book.utf8).map { String(format: "%02x", $0) }.joined() + ">"]
        app.launch()
        XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
        pause(8)
        log("scene beranda")
        pause(3)

        let field = app.textFields["Cari tempat atau alamat"]
        tap(field)
        for letter in "Islamic Center" { field.typeText(String(letter)) }
        let result = app.buttons.matching(NSPredicate(format: "label BEGINSWITH[c] 'Islamic Center'")).firstMatch
        XCTAssertTrue(result.waitForExistence(timeout: 20))
        pause(2)
        tap(result)
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
        log("scene pratinjau")
        pause(5)
        tap(app.buttons["Bersihkan tujuan"])
        pause(2)

        tap(app.buttons["Rumah"])
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
        pause(1)
        tap(app.buttons["Jalan kaki"])
        XCTAssertTrue(app.buttons["Mulai jalan"].waitForExistence(timeout: 30))
        pause(3)
        log("scene jalan")
        tap(app.buttons["Mulai jalan"])
        var opened = false
        for (index, point) in points.enumerated() {
            move(to: point)
            pause(0.3)
            if !opened, index >= 12 {
                opened = true
                log("scene ar")
                tap(app.buttons["Buka kamera AR"], timeout: 5)
            }
            if index == points.count / 2 {
                let button = app.buttons["Lanjut jalan"]
                if button.exists { tap(button) }
            }
        }
        let arrived = app.staticTexts["Anda sudah tiba"]
        for index in 0..<30 where !arrived.exists {
            var end = points[points.count - 1]
            if index % 2 == 0 { end.latitude += 0.00002 }
            move(to: end)
            pause(0.5)
        }
        XCTAssertTrue(arrived.waitForExistence(timeout: 5))
        log("scene tiba")
        pause(5)
        tap(app.buttons["Selesai"])
        pause(1.5)
        tap(app.buttons["Jurnal"])
        XCTAssertTrue(app.staticTexts["Jurnal perjalanan"].waitForExistence(timeout: 5))
        log("scene jurnal")
        pause(4)
        app.swipeUp(velocity: .slow)
        pause(2)
        let color = app.buttons["Magenta"]
        if color.exists && color.isHittable { tap(color); pause(2) }
        log("scene akhir-jurnal")

        // A fresh start is simpler than leaving every sheet.
        app.terminate()
        move(to: start)
        app.launch()
        XCTAssertTrue(app.buttons["Jelajah"].waitForExistence(timeout: 20))
        pause(5)
        log("scene jelajah")
        tap(app.buttons["Jelajah"])
        XCTAssertTrue(app.buttons["Tutup Jelajah AR"].waitForExistence(timeout: 5))
        for index in 0..<40 {
            move(to: CLLocationCoordinate2D(latitude: start.latitude + Double(index) * 0.000004, longitude: start.longitude))
            pause(0.3)
        }
        tap(app.buttons["Tutup Jelajah AR"])
        pause(2)

        log("scene pilih")
        tap(app.buttons["Pilih titik di peta"])
        pause(1.5)
        tap(at: CGVector(dx: 0.35, dy: 0.6), named: "peta")
        pause(1.5)
        tap(app.buttons["Gunakan titik ini"])
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
        pause(3)
        tap(app.buttons["Petunjuk rute"])
        pause(2.5)
        log("scene simulasi")
        tap(app.buttons["Coba simulasi rute ini"])
        pause(12)
        log("scene selesai")
    }
}
