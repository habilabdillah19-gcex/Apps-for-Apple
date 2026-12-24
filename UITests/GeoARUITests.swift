import CoreLocation
import MapKit
import XCTest

/// Walks through the whole trip with real MapKit data and simulated GPS.
final class GeoARUITests: XCTestCase {
    private let start = CLLocationCoordinate2D(latitude: -0.5030, longitude: 117.1210)
    /// Across the river, so the road network ends well before it.
    private let farHome = CLLocationCoordinate2D(latitude: -0.5062, longitude: 117.1268)

    override func setUp() { continueAfterFailure = false }

    private func launch(home: CLLocationCoordinate2D, appearance: String = "Gelap") -> XCUIApplication {
        move(to: start)
        let app = XCUIApplication()
        let book = """
        {"home":{"name":"Rumah Uji","latitude":\(home.latitude),"longitude":\(home.longitude)},"favorites":[],"historyEnabled":false,"recent":[]}
        """
        let hex = Data(book.utf8).map { String(format: "%02x", $0) }.joined()
        app.launchArguments = ["-geoar.places.v1", "<\(hex)>", "-geoar.appearance", appearance]
        app.launch()
        return app
    }

    private func move(to coordinate: CLLocationCoordinate2D) {
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(
            coordinate: coordinate, altitude: 0, horizontalAccuracy: 5, verticalAccuracy: 5, timestamp: Date()))
    }

    private func snap(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }

    /// The simulated street has no grey, so grey near a short edge means that nothing is drawn there.
    private func hasBlankEdge() -> Bool {
        guard let image = XCUIScreen.main.screenshot().image.cgImage else { return true }
        return [0.03, 0.97].contains { part in
            let along = image.height > image.width
            let x = Double(image.width) * (along ? 0.5 : part), y = Double(image.height) * (along ? part : 0.5)
            guard let dot = image.cropping(to: CGRect(x: x.rounded(), y: y.rounded(), width: 1, height: 1)) else { return true }
            var pixel = [UInt8](repeating: 0, count: 4)
            let context = CGContext(data: &pixel, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
                                    space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
            context?.draw(dot, in: CGRect(x: 0, y: 0, width: 1, height: 1))
            let low = pixel[..<3].min()!, high = pixel[..<3].max()!
            return low > 60 && high - low < 20
        }
    }

    func testSearchAndPreview() {
        let app = launch(home: farHome)
        XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
        sleep(5)
        snap("1-awal")
        let field = app.textFields["Cari tempat atau alamat"]
        field.tap()
        field.typeText("Apotek")
        let result = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Apotek'")).firstMatch
        XCTAssertTrue(result.waitForExistence(timeout: 20))
        sleep(2)
        snap("2-hasil-pencarian")
        result.tap()
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
        sleep(4)
        snap("3-pratinjau-mobil")
        app.buttons["Jenis peta dan tema"].tap()
        app.buttons["Citra satelit"].tap()
        sleep(4)
        snap("4-satelit")
        app.buttons["Bersihkan tujuan"].tap()
        XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 5))
        app.buttons["Favorit"].tap()
        XCTAssertTrue(app.staticTexts["Rumah Uji"].waitForExistence(timeout: 5))
        snap("5-tujuan-saya")
    }

    func testWalkToHome() async throws {
        // A point on a real road, about 600 m away on foot.
        let far = try await walkingRoute(to: farHome)
        let home = far[min(far.count - 1, 26)]
        let points = try await walkingRoute(to: home)
        let app = await MainActor.run { launch(home: home) }
        try await MainActor.run {
            XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
            app.buttons["Rumah"].tap()
            XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
            app.buttons["Jalan kaki"].tap()
            XCTAssertTrue(app.buttons["Mulai jalan"].waitForExistence(timeout: 30))
            sleep(3)
            snap("6-pratinjau-jalan")
            app.buttons["Mulai jalan"].tap()
            XCTAssertTrue(app.buttons["Akhiri navigasi"].waitForExistence(timeout: 5))
            let remaining = app.staticTexts.matching(NSPredicate(format: "label ENDSWITH ' lagi'")).firstMatch
            for (index, point) in points.enumerated() {
                move(to: point)
                usleep(900_000)
                if index == 2 {
                    XCTAssertTrue(remaining.waitForExistence(timeout: 5))
                    snap("7-navigasi")
                    app.buttons["Buka kamera AR"].tap()
                    XCTAssertTrue(app.buttons["Kembali ke peta"].waitForExistence(timeout: 5))
                }
                if index > 2 && index % (index < points.count / 3 ? 2 : 6) == 0 { snap("7-ar-\(index)") }
                if index == points.count * 3 / 4 {
                    app.buttons["Lanjut jalan"].tap()
                }
            }
            let arrived = app.staticTexts["Anda sudah tiba"]
            // Alternate by about 3 m so the app keeps receiving fresh fixes at the end.
            for index in 0..<15 where !arrived.exists {
                var end = points[points.count - 1]
                if index % 2 == 0 { end.latitude += 0.00003 }
                move(to: end)
                usleep(900_000)
            }
            XCTAssertTrue(arrived.waitForExistence(timeout: 5))
            sleep(1)
            snap("8-tiba")
            XCTAssertTrue(app.staticTexts["Tersimpan di jurnal"].exists || app.buttons.matching(NSPredicate(format: "label CONTAINS 'Tersimpan di jurnal'")).firstMatch.exists)
            app.buttons["Selesai"].tap()
            XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 5))
            app.buttons["Jurnal"].tap()
            sleep(1)
            XCTAssertTrue(app.staticTexts["Jurnal perjalanan"].waitForExistence(timeout: 5))
            sleep(1)
            snap("9-jurnal")
        }
    }

    /// Guidance must go on while the screen is locked or another app is open.
    func testBackground() async throws {
        let far = try await walkingRoute(to: farHome)
        let home = far[min(far.count - 1, 26)]
        let points = try await walkingRoute(to: home)
        let app = await MainActor.run { launch(home: home) }
        await MainActor.run {
            XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
            app.buttons["Rumah"].tap()
            XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
            app.buttons["Jalan kaki"].tap()
            XCTAssertTrue(app.buttons["Mulai jalan"].waitForExistence(timeout: 30))
            app.buttons["Mulai jalan"].tap()
            for point in points.prefix(4) { move(to: point); usleep(900_000) }
            let remaining = app.staticTexts.matching(NSPredicate(format: "label ENDSWITH ' lagi'")).firstMatch
            XCTAssertTrue(remaining.waitForExistence(timeout: 5))
            let before = remaining.label
            XCUIDevice.shared.press(.home)
            for point in points.prefix(14).dropFirst(4) { move(to: point); usleep(900_000) }
            app.activate()
            XCTAssertTrue(remaining.waitForExistence(timeout: 3))
            snap("11-kembali-dari-latar")
            XCTAssertNotEqual(remaining.label, before)
            // A trip cut short is offered again at the next launch.
            app.terminate()
            app.launch()
            let resume = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Lanjutkan ke'")).firstMatch
            XCTAssertTrue(resume.waitForExistence(timeout: 10))
            snap("12-lanjutkan")
            app.buttons["Hapus perjalanan terakhir"].tap()
        }
    }

    func testPickPlanPracticeAndExplore() {
        let app = launch(home: farHome)
        XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
        sleep(3)
        app.buttons["Pilih titik di peta"].tap()
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.35, dy: 0.6)).tap()
        sleep(1)
        snap("13-pilih-titik")
        app.buttons["Gunakan titik ini"].tap()
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
        app.buttons["Kelola tujuan"].tap()
        app.buttons["Tambah ke rencana perjalanan"].tap()
        XCTAssertTrue(app.buttons["Urungkan"].waitForExistence(timeout: 3))
        snap("13-pilih-titik-2")
        app.buttons["Petunjuk rute"].tap()
        XCTAssertTrue(app.buttons["Coba simulasi rute ini"].waitForExistence(timeout: 3))
        snap("13-pilih-titik-3")
        app.buttons["Coba simulasi rute ini"].tap()
        XCTAssertTrue(app.staticTexts["Simulasi. Posisi ini bukan lokasi Anda."].waitForExistence(timeout: 5))
        sleep(4)
        snap("14-simulasi")
        app.buttons["Akhiri navigasi"].tap()
        app.buttons["Bersihkan tujuan"].tap()
        app.buttons["Perjalanan"].tap()
        XCTAssertTrue(app.buttons["Ekspor rencana"].waitForExistence(timeout: 5))
        snap("15-rencana")
        app.buttons["Hapus rencana"].tap()
        app.buttons["Urungkan"].tap()
        XCTAssertTrue(app.buttons["Ekspor rencana"].waitForExistence(timeout: 3))
        app.buttons["Jelajah"].tap()
        XCTAssertTrue(app.buttons["Tutup Jelajah AR"].waitForExistence(timeout: 5))
        for index in 0..<12 {
            move(to: CLLocationCoordinate2D(latitude: start.latitude + Double(index) * 0.00003, longitude: start.longitude))
            usleep(900_000)
        }
        snap("16-jelajah")
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label MATCHES '.+, [0-9]+ m'")).firstMatch.exists, "Label tempat tidak tampil")
        let near = app.buttons.matching(NSPredicate(format: "label CONTAINS ', jarak '")).firstMatch
        XCTAssertTrue(near.exists, "Carousel tempat tidak tampil")
        XCUIDevice.shared.orientation = .landscapeLeft
        sleep(3)
        snap("16-jelajah-mendatar")
        XCTAssertFalse(hasBlankEdge(), "Gambar AR tidak mengisi layar mendatar")
        XCUIDevice.shared.orientation = .portrait
        sleep(2)
        snap("16-jelajah-tegak")
        XCTAssertFalse(hasBlankEdge(), "Gambar AR tidak mengisi layar tegak")
        near.tap()
        XCTAssertTrue(app.buttons["Mulai jalan"].waitForExistence(timeout: 30), "Tempat dari carousel tidak menjadi tujuan")
        app.buttons["Bersihkan tujuan"].tap()
        XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 5))
    }

    func testPlanSteps() {
        let app = XCUIApplication()
        let names = ["Tugu Kujang", "Kebun Raya Bogor", "Museum Zoologi", "Stasiun Bogor"]
        let stops = names.enumerated().map { "{\"name\":\"\($1)\",\"latitude\":-6.6\($0),\"longitude\":106.8}" }.joined(separator: ",")
        let hex = Data("{\"stops\":[\(stops)],\"completed\":2,\"walking\":true}".utf8).map { String(format: "%02x", $0) }.joined()
        app.launchArguments = ["-geoar.plan.v1", "<\(hex)>", "-geoar.appearance", "Gelap"]
        app.launch()
        XCTAssertTrue(app.buttons["Perjalanan"].waitForExistence(timeout: 20))
        app.buttons["Perjalanan"].tap()
        let step = app.descendants(matching: .any)["Langkah 3 dari 4, Museum Zoologi, Berikutnya"].firstMatch
        XCTAssertTrue(step.waitForExistence(timeout: 5))
        XCTAssertEqual(app.buttons.matching(identifier: "Buka rute").count, 1)
        snap("25-langkah")
    }

    /// The camera also guides toward a destination that is kilometers away.
    func testFarDestination() async throws {
        let home = CLLocationCoordinate2D(latitude: -0.4740, longitude: 117.1660)
        let points = try await walkingRoute(to: home)
        let app = await MainActor.run { launch(home: home) }
        await MainActor.run {
            XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
            app.buttons["Rumah"].tap()
            XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
            app.buttons["Jalan kaki"].tap()
            XCTAssertTrue(app.buttons["Mulai jalan"].waitForExistence(timeout: 30))
            app.buttons["Mulai jalan"].tap()
            app.buttons["Buka kamera AR"].tap()
            let compass = app.descendants(matching: .any).matching(NSPredicate(format: "label == 'Kompas' AND value CONTAINS 'tujuan'")).firstMatch
            for (index, point) in points.prefix(24).enumerated() {
                move(to: point)
                usleep(900_000)
                if index % 6 == 5 { snap("23-jauh-\(index)") }
            }
            XCTAssertTrue(compass.waitForExistence(timeout: 5), "Arah tujuan jauh tidak tampil")
        }
    }

    /// In a vehicle the camera shows turns early, and touching the screen is not needed on the way.
    func testDrivingCamera() async throws {
        let home = CLLocationCoordinate2D(latitude: -0.4740, longitude: 117.1660)
        let points = try await route(to: home, by: .automobile)
        let app = await MainActor.run { launch(home: home) }
        await MainActor.run {
            XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
            app.buttons["Rumah"].tap()
            XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
            app.buttons["Mulai navigasi"].tap()
            app.buttons["Buka kamera AR"].tap()
            for (index, point) in points.prefix(24).enumerated() {
                move(to: point)
                usleep(900_000)
                if index % 4 == 3 { snap("24-kendaraan-\(index)") }
            }
            let caution = app.staticTexts["Pasang HP di dudukan. Jangan sentuh layar saat berkendara."]
            XCTAssertTrue(caution.waitForExistence(timeout: 5))
            XCTAssertTrue(app.buttons["Kembali ke peta"].isHittable)
        }
    }

    /// Every card must stay reachable on a phone held sideways, in the light theme too.
    func testLightAndLandscape() {
        defer { XCUIDevice.shared.orientation = .portrait }
        let app = launch(home: farHome, appearance: "Terang")
        XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
        sleep(4)
        snap("17-terang")
        app.buttons["Jurnal"].tap()
        XCTAssertTrue(app.staticTexts["Jurnal perjalanan"].waitForExistence(timeout: 5))
        snap("18-terang-jurnal")
        app.buttons["Peta"].tap()
        XCUIDevice.shared.orientation = .landscapeLeft
        sleep(3)
        XCTAssertTrue(app.buttons["Rumah"].isHittable && app.buttons["Jurnal"].isHittable)
        snap("19-mendatar")
        app.buttons["Rumah"].tap()
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
        app.buttons["Jalan kaki"].tap()
        XCTAssertTrue(app.buttons["Mulai jalan"].waitForExistence(timeout: 30))
        sleep(3)
        snap("20-mendatar-pratinjau")
        app.buttons["Mulai jalan"].tap()
        XCTAssertTrue(app.buttons["Buka kamera AR"].waitForExistence(timeout: 5))
        for index in 0..<4 {
            move(to: CLLocationCoordinate2D(latitude: start.latitude + Double(index % 2) * 0.00002, longitude: start.longitude))
            usleep(900_000)
        }
        snap("21-mendatar-navigasi")
        app.buttons["Buka kamera AR"].tap()
        XCTAssertTrue(app.buttons["Kembali ke peta"].waitForExistence(timeout: 5))
        for index in 0..<4 {
            move(to: CLLocationCoordinate2D(latitude: start.latitude + Double(index % 2) * 0.00002, longitude: start.longitude))
            usleep(900_000)
        }
        XCTAssertTrue(app.buttons["Kembali ke peta"].isHittable && app.buttons["Akhiri navigasi"].isHittable)
        snap("22-mendatar-ar")
    }

    /// Guidance relies on MapKit giving the maneuver at the end of each step, not at its start.
    func testInstructionsApplyAtStepEnd() async throws {
        var text = ""
        var atEnd = 0, atStart = 0
        for (kind, type) in [("walking", MKDirectionsTransportType.walking), ("driving", .automobile)] {
            let request = MKDirections.Request()
            request.source = MKMapItem(placemark: MKPlacemark(coordinate: start))
            request.destination = MKMapItem(placemark: MKPlacemark(coordinate: CLLocationCoordinate2D(latitude: -0.4950, longitude: 117.1480)))
            request.transportType = type
            let routes = try await MKDirections(request: request).calculate().routes
            let steps = try XCTUnwrap(routes.first).steps.filter { $0.polyline.pointCount > 1 }
            for (index, step) in steps.enumerated() where index > 0 && index < steps.count - 1 {
                let words = step.instructions.lowercased()
                let left = words.contains("left"), right = words.contains("right")
                guard left != right else { continue }
                func turnsLeft(_ a: MKRoute.Step, _ b: MKRoute.Step) -> Bool? {
                    let p = a.polyline.points(), q = b.polyline.points(), n = a.polyline.pointCount
                    let cross = (p[n - 1].x - p[n - 2].x) * (q[1].y - q[0].y) - (p[n - 1].y - p[n - 2].y) * (q[1].x - q[0].x)
                    return cross == 0 ? nil : cross < 0
                }
                if turnsLeft(step, steps[index + 1]) == left { atEnd += 1 }
                if turnsLeft(steps[index - 1], step) == left { atStart += 1 }
            }
            for step in steps {
                let n = step.polyline.pointCount
                let p = step.polyline.points()
                func heading(_ a: Int, _ b: Int) -> Int {
                    n > 1 ? Int(atan2(p[b].x - p[a].x, p[a].y - p[b].y) * 180 / .pi) : 999
                }
                text += "\(kind) \(Int(step.distance)) m, in \(heading(0, min(1, n - 1))), out \(heading(max(0, n - 2), n - 1)): \(step.instructions)\n"
            }
        }
        text += "Cocok di akhir langkah: \(atEnd), di awal langkah: \(atStart)"
        let attachment = XCTAttachment(string: text)
        attachment.name = "langkah"
        attachment.lifetime = .keepAlways
        add(attachment)
        XCTAssertGreaterThan(atEnd, atStart, text)
    }

    func testOffRoute() {
        let app = launch(home: farHome)
        XCTAssertTrue(app.buttons["Rumah"].waitForExistence(timeout: 20))
        app.buttons["Rumah"].tap()
        XCTAssertTrue(app.buttons["Mulai navigasi"].waitForExistence(timeout: 30))
        app.buttons["Mulai navigasi"].tap()
        // In the Mahakam river: no route starts here, so the app must keep the old one.
        for index in 0..<8 {
            move(to: CLLocationCoordinate2D(latitude: -0.5120 + Double(index) * 0.00005, longitude: 117.1230))
            usleep(900_000)
        }
        XCTAssertTrue(app.buttons["Akhiri navigasi"].exists)
        snap("10-keluar-rute")
    }

    /// The same request the app makes, resampled to about 25 m between fixes.
    private func walkingRoute(to home: CLLocationCoordinate2D) async throws -> [CLLocationCoordinate2D] {
        try await route(to: home, by: .walking)
    }

    private func route(to home: CLLocationCoordinate2D, by transport: MKDirectionsTransportType) async throws -> [CLLocationCoordinate2D] {
        let request = MKDirections.Request()
        request.source = MKMapItem(placemark: MKPlacemark(coordinate: start))
        request.destination = MKMapItem(placemark: MKPlacemark(coordinate: home))
        request.transportType = transport
        request.requestsAlternateRoutes = true
        let routes = try await MKDirections(request: request).calculate().routes
        let route = try XCTUnwrap(routes.min { $0.expectedTravelTime < $1.expectedTravelTime })
        let vertices = UnsafeBufferPointer(start: route.polyline.points(), count: route.polyline.pointCount)
        var result = [vertices[0].coordinate]
        for (a, b) in zip(vertices, vertices.dropFirst()) {
            let steps = max(1, Int((a.distance(to: b) / 25).rounded(.up)))
            for step in 1...steps {
                let t = Double(step) / Double(steps)
                result.append(MKMapPoint(x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t).coordinate)
            }
        }
        return result
    }
}
