import CoreLocation
import simd

/// Converts geographic coordinates into a local east/north/up coordinate frame.
/// The result is suitable for a local AR scene after the origin and heading are calibrated.
enum GeoCoordinateProjector {
    static func localPosition(
        target: CLLocationCoordinate2D,
        origin: CLLocationCoordinate2D,
        altitudeOffset: Double = 0
    ) -> SIMD3<Float> {
        let originLocation = CLLocation(latitude: origin.latitude, longitude: origin.longitude)
        let targetLocation = CLLocation(latitude: target.latitude, longitude: target.longitude)
        let distance = targetLocation.distance(from: originLocation)
        let bearing = bearingRadians(from: origin, to: target)

        let east = distance * sin(bearing)
        let north = distance * cos(bearing)
        return SIMD3<Float>(Float(east), Float(altitudeOffset), Float(-north))
    }

    private static func bearingRadians(
        from origin: CLLocationCoordinate2D,
        to target: CLLocationCoordinate2D
    ) -> Double {
        let lat1 = origin.latitude * .pi / 180
        let lat2 = target.latitude * .pi / 180
        let deltaLongitude = (target.longitude - origin.longitude) * .pi / 180
        let y = sin(deltaLongitude) * cos(lat2)
        let x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(deltaLongitude)
        return atan2(y, x)
    }
}
