import Combine
import CoreLocation
import MapKit
import Foundation

@MainActor
final class RouteManager: ObservableObject {
    @Published private(set) var route: MKRoute?
    @Published private(set) var destination: MKMapItem?
    @Published private(set) var isCalculating = false
    @Published private(set) var errorMessage: String?

    func searchAndRoute(completion: MKLocalSearchCompletion, currentLocation: CLLocation?) async {
        guard let currentLocation else {
            errorMessage = "Menunggu lokasi GPS. Pastikan izin lokasi telah diberikan."
            return
        }

        isCalculating = true
        errorMessage = nil
        defer { isCalculating = false }

        do {
            let searchRequest = MKLocalSearch.Request(completion: completion)
            let search = MKLocalSearch(request: searchRequest)
            let searchResponse = try await search.start()
            guard let destinationItem = searchResponse.mapItems.first else {
                errorMessage = "Lokasi tujuan tidak ditemukan."
                return
            }

            let sourceItem = MKMapItem(placemark: MKPlacemark(coordinate: currentLocation.coordinate))
            let directionsRequest = MKDirections.Request()
            directionsRequest.source = sourceItem
            directionsRequest.destination = destinationItem
            directionsRequest.transportType = .automobile
            directionsRequest.requestsAlternateRoutes = true

            let directions = MKDirections(request: directionsRequest)
            let response = try await directions.calculate()
            guard let bestRoute = response.routes.first else {
                errorMessage = "Rute jalan umum tidak tersedia untuk tujuan ini."
                return
            }

            destination = destinationItem
            route = bestRoute
        } catch {
            errorMessage = "Gagal menghitung rute. Periksa koneksi internet dan coba lagi."
        }
    }

    func clear() {
        route = nil
        destination = nil
        errorMessage = nil
    }
}
