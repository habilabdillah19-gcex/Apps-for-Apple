import Combine
import CoreLocation
import MapKit
import Foundation

@MainActor
final class PlaceSearchCompleter: NSObject, ObservableObject, MKLocalSearchCompleterDelegate {
    @Published private(set) var results: [MKLocalSearchCompletion] = []
    @Published private(set) var errorMessage: String?
    private let completer = MKLocalSearchCompleter()
    /// Same query limited to the user's surroundings. Its results are listed first, because
    /// generic words such as "Bengkel" otherwise match places on other islands. iOS 18 or later.
    private let nearbyCompleter: MKLocalSearchCompleter? = {
        guard #available(iOS 18.0, *) else { return nil }
        let nearby = MKLocalSearchCompleter()
        nearby.regionPriority = .required
        return nearby
    }()
    private var nearbyResults: [MKLocalSearchCompletion] = []
    private var generalResults: [MKLocalSearchCompletion] = []
    private var lastRegionCenter: CLLocation?

    var query = "" {
        didSet {
            if query != oldValue {
                results = []
                nearbyResults = []
                generalResults = []
                errorMessage = nil
                if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    completer.cancel()
                    nearbyCompleter?.cancel()
                }
                completer.queryFragment = query
                // Without a known location there is no "nearby" to search.
                if lastRegionCenter != nil { nearbyCompleter?.queryFragment = query }
            }
        }
    }

    override init() {
        super.init()
        completer.delegate = self
        completer.resultTypes = [.address, .pointOfInterest]
        nearbyCompleter?.delegate = self
        nearbyCompleter?.resultTypes = [.address, .pointOfInterest]
    }

    func setRegion(around coordinate: CLLocationCoordinate2D) {
        let center = CLLocation(latitude: coordinate.latitude, longitude: coordinate.longitude)
        if let lastRegionCenter, center.distance(from: lastRegionCenter) < 500 { return }
        lastRegionCenter = center
        let region = MKCoordinateRegion(center: coordinate, latitudinalMeters: 30000, longitudinalMeters: 30000)
        completer.region = region
        nearbyCompleter?.region = region
    }

    func completerDidUpdateResults(_ completer: MKLocalSearchCompleter) {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        if completer === nearbyCompleter { nearbyResults = completer.results }
        else { generalResults = completer.results }
        var seen = Set<String>()
        results = (nearbyResults + generalResults).filter { seen.insert($0.title + "\n" + $0.subtitle).inserted }
        errorMessage = results.isEmpty ? "Tidak ada hasil pencarian." : nil
    }

    func completer(_ completer: MKLocalSearchCompleter, didFailWithError error: Error) {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        // Either search may fail alone; keep whatever the other one found.
        guard completer !== nearbyCompleter, results.isEmpty else { return }
        errorMessage = "Pencarian gagal. Periksa koneksi internet."
    }
}
