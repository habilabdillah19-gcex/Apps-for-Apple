import Combine
import CoreLocation
import MapKit
import Foundation

@MainActor
final class PlaceSearchCompleter: NSObject, ObservableObject, MKLocalSearchCompleterDelegate {
    @Published private(set) var results: [MKLocalSearchCompletion] = []
    @Published private(set) var errorMessage: String?
    private let completer = MKLocalSearchCompleter()
    private var lastRegionCenter: CLLocation?

    var query = "" {
        didSet {
            if query != oldValue {
                results = []
                errorMessage = nil
                if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    completer.cancel()
                }
                completer.queryFragment = query
            }
        }
    }

    override init() {
        super.init()
        completer.delegate = self
        completer.resultTypes = [.address, .pointOfInterest]
    }

    func setRegion(around coordinate: CLLocationCoordinate2D) {
        let center = CLLocation(latitude: coordinate.latitude, longitude: coordinate.longitude)
        if let lastRegionCenter, center.distance(from: lastRegionCenter) < 500 { return }
        lastRegionCenter = center
        completer.region = MKCoordinateRegion(center: coordinate, latitudinalMeters: 30000, longitudinalMeters: 30000)
    }

    func completerDidUpdateResults(_ completer: MKLocalSearchCompleter) {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        results = completer.results
        errorMessage = results.isEmpty ? "Tidak ada hasil pencarian." : nil
    }

    func completer(_ completer: MKLocalSearchCompleter, didFailWithError error: Error) {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        results = []
        errorMessage = "Pencarian gagal. Periksa koneksi internet."
    }
}
