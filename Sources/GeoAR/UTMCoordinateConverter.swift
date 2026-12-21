import Foundation
import CoreLocation

/// User-selected UTM reference system. The current converter uses the WGS 84 ellipsoid.
struct UTMSettings: Equatable {
    var zone: Int = 50
    var hemisphere: Hemisphere = .south

    enum Hemisphere: String, CaseIterable, Identifiable {
        case north = "Utara"
        case south = "Selatan"
        var id: String { rawValue }
        var latitudeBand: String { self == .north ? "N" : "S" }
    }

    var displayName: String { "UTM Zona \(zone)\(hemisphere.latitudeBand) · WGS 84" }
}

/// Converts WGS 84 UTM easting/northing coordinates to geographic coordinates.
/// Input units are metres. This supports standard UTM zones 1...60.
enum UTMCoordinateConverter {
    private static let a = 6_378_137.0
    private static let eccentricitySquared = 0.00669437999014
    private static let scale = 0.9996

    static func toGeographic(
        easting: Double,
        northing: Double,
        settings: UTMSettings
    ) -> CLLocationCoordinate2D? {
        guard (1...60).contains(settings.zone),
              easting.isFinite, northing.isFinite,
              (100_000...900_000).contains(easting),
              (0...10_000_000).contains(northing) else { return nil }

        let e1 = (1 - sqrt(1 - eccentricitySquared)) / (1 + sqrt(1 - eccentricitySquared))
        let x = easting - 500_000
        let y = settings.hemisphere == .south ? northing - 10_000_000 : northing
        let m = y / scale
        let mu = m / (a * (1 - eccentricitySquared / 4
                           - 3 * pow(eccentricitySquared, 2) / 64
                           - 5 * pow(eccentricitySquared, 3) / 256))

        let phi1 = mu
            + (3 * e1 / 2 - 27 * pow(e1, 3) / 32) * sin(2 * mu)
            + (21 * pow(e1, 2) / 16 - 55 * pow(e1, 4) / 32) * sin(4 * mu)
            + (151 * pow(e1, 3) / 96) * sin(6 * mu)
            + (1097 * pow(e1, 4) / 512) * sin(8 * mu)

        let ePrimeSquared = eccentricitySquared / (1 - eccentricitySquared)
        let sinPhi = sin(phi1)
        let cosPhi = cos(phi1)
        let tanPhi = tan(phi1)
        let n1 = a / sqrt(1 - eccentricitySquared * sinPhi * sinPhi)
        let t1 = tanPhi * tanPhi
        let c1 = ePrimeSquared * cosPhi * cosPhi
        let r1 = a * (1 - eccentricitySquared) / pow(1 - eccentricitySquared * sinPhi * sinPhi, 1.5)
        let d = x / (n1 * scale)

        let latitude = phi1 - (n1 * tanPhi / r1) * (
            d * d / 2
            - (5 + 3 * t1 + 10 * c1 - 4 * c1 * c1 - 9 * ePrimeSquared) * pow(d, 4) / 24
            + (61 + 90 * t1 + 298 * c1 + 45 * t1 * t1 - 252 * ePrimeSquared - 3 * c1 * c1) * pow(d, 6) / 720
        )

        let longitudeOrigin = Double(settings.zone * 6 - 183) * .pi / 180
        let longitude = longitudeOrigin + (
            d
            - (1 + 2 * t1 + c1) * pow(d, 3) / 6
            + (5 - 2 * c1 + 28 * t1 - 3 * c1 * c1 + 8 * ePrimeSquared + 24 * t1 * t1) * pow(d, 5) / 120
        ) / cosPhi

        let latDegrees = latitude * 180 / .pi
        let lonDegrees = longitude * 180 / .pi
        guard (-80...84).contains(latDegrees), (-180...180).contains(lonDegrees) else { return nil }
        return CLLocationCoordinate2D(latitude: latDegrees, longitude: lonDegrees)
    }
}
