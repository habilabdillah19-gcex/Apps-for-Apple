import Combine
import CoreLocation
import MapKit
import Foundation

enum TravelMode: String, CaseIterable, Identifiable {
    case driving = "Mobil"
    case walking = "Jalan kaki"
    var id: String { rawValue }
    var transportType: MKDirectionsTransportType {
        self == .driving ? .automobile : .walking
    }
    var icon: String { self == .driving ? "car.fill" : "figure.walk" }
}

@MainActor
final class RouteManager: ObservableObject {
    @Published private(set) var routes: [MKRoute] = []
    @Published private(set) var selectedIndex = 0
    @Published private(set) var destination: MKMapItem?
    @Published private(set) var isCalculating = false
    @Published private(set) var errorMessage: String?
    private var requestID = UUID()
    private var activeSearch: MKLocalSearch?
    private var activeDirections: MKDirections?

    var route: MKRoute? {
        routes.indices.contains(selectedIndex) ? routes[selectedIndex] : nil
    }

    func select(_ index: Int) {
        guard routes.indices.contains(index), !isCalculating else { return }
        selectedIndex = index
    }

    func searchAndRoute(completion: MKLocalSearchCompletion, currentLocation: CLLocation?, mode: TravelMode) async {
        clear()
        let id = requestID
        guard let origin = usableLocation(currentLocation) else { return }
        isCalculating = true
        defer { finish(id) }
        do {
            let search = MKLocalSearch(request: .init(completion: completion))
            activeSearch = search
            let response = try await search.start()
            guard id == requestID else { return }
            guard let item = response.mapItems.first else {
                errorMessage = "Lokasi tujuan tidak ditemukan."
                return
            }
            destination = item
            try await calculate(from: origin, to: item, mode: mode, id: id)
        } catch {
            if id == requestID { errorMessage = "Rute tidak tersedia. Periksa jaringan dan coba lagi." }
        }
    }

    func routeToSaved(_ place: SavedPlace, currentLocation: CLLocation?, mode: TravelMode) async {
        destination = place.mapItem
        await recalculate(currentLocation: currentLocation, mode: mode)
    }

    func recalculate(currentLocation: CLLocation?, mode: TravelMode) async {
        guard let item = destination else { return }
        clear()
        destination = item
        let id = requestID
        guard let origin = usableLocation(currentLocation) else { return }
        isCalculating = true
        defer { finish(id) }
        do {
            try await calculate(from: origin, to: item, mode: mode, id: id)
        } catch {
            if id == requestID { errorMessage = "Rute tidak tersedia untuk moda ini. Coba lagi." }
        }
    }

    private func usableLocation(_ location: CLLocation?) -> CLLocation? {
        guard let location, location.horizontalAccuracy >= 0,
              abs(location.timestamp.timeIntervalSinceNow) < 60 else {
            errorMessage = "Lokasi GPS belum tersedia. Aktifkan izin lokasi dan coba lagi."
            return nil
        }
        return location
    }

    private func calculate(from origin: CLLocation, to item: MKMapItem, mode: TravelMode, id: UUID) async throws {
        let request = MKDirections.Request()
        request.source = MKMapItem(placemark: MKPlacemark(coordinate: origin.coordinate))
        request.destination = item
        request.transportType = mode.transportType
        request.requestsAlternateRoutes = true
        let directions = MKDirections(request: request)
        activeDirections = directions
        let response = try await directions.calculate()
        guard id == requestID else { return }
        routes = response.routes.sorted { $0.expectedTravelTime < $1.expectedTravelTime }
        selectedIndex = 0
        if routes.isEmpty { errorMessage = "Tidak ada rute yang tersedia untuk moda ini." }
    }

    private func finish(_ id: UUID) {
        guard id == requestID else { return }
        activeSearch = nil
        activeDirections = nil
        isCalculating = false
    }

    func clear() {
        requestID = UUID()
        activeSearch?.cancel()
        activeDirections?.cancel()
        activeSearch = nil
        activeDirections = nil
        routes = []
        selectedIndex = 0
        destination = nil
        errorMessage = nil
        isCalculating = false
    }
}
