import Combine
import CoreLocation
import Foundation

@MainActor
final class LocationManager: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published private(set) var location: CLLocation?
    @Published private(set) var heading: CLHeading?
    @Published private(set) var authorizationStatus: CLAuthorizationStatus = .notDetermined

    private let manager = CLLocationManager()

    /// Called for every fix, also in the background where views may not update.
    var onFix: ((CLLocation) -> Void)?

    /// Fresh fixes even while the user stands still, or a stop looks like lost GPS.
    var isContinuous = false {
        didSet { manager.distanceFilter = isContinuous ? kCLDistanceFilterNone : 2 }
    }

    /// Keeps guiding with the screen locked. iOS shows its location indicator meanwhile.
    var worksInBackground = false {
        didSet {
            let modes = Bundle.main.object(forInfoDictionaryKey: "UIBackgroundModes") as? [String] ?? []
            guard modes.contains("location") else { return }
            manager.allowsBackgroundLocationUpdates = worksInBackground
            manager.showsBackgroundLocationIndicator = worksInBackground
            manager.pausesLocationUpdatesAutomatically = !worksInBackground
        }
    }

    var statusText: String {
        switch authorizationStatus {
        case .authorizedAlways, .authorizedWhenInUse:
            return location == nil ? "Mencari lokasi…" : "Lokasi aktif"
        case .denied, .restricted:
            return "Akses lokasi ditolak"
        case .notDetermined:
            return "Izin lokasi diperlukan"
        @unknown default:
            return "Status lokasi tidak diketahui"
        }
    }

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.distanceFilter = 2
    }

    func requestAccess() {
        if manager.authorizationStatus == .notDetermined { manager.requestWhenInUseAuthorization() }
        else { locationManagerDidChangeAuthorization(manager) }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        authorizationStatus = manager.authorizationStatus
        if authorizationStatus == .authorizedAlways || authorizationStatus == .authorizedWhenInUse {
            manager.startUpdatingLocation()
            if CLLocationManager.headingAvailable() {
                manager.startUpdatingHeading()
            }
        } else {
            manager.stopUpdatingLocation()
            manager.stopUpdatingHeading()
            location = nil
            heading = nil
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let latest = locations.last, latest.horizontalAccuracy >= 0 else { return }
        location = latest
        onFix?(latest)
    }

    func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        heading = newHeading
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        location = nil
    }
}
