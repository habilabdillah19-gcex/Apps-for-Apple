import Combine
import CoreLocation
import MapKit
import Foundation
import Network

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
    private let network = NWPathMonitor()

    init() { network.start(queue: .global(qos: .utility)) }
    deinit { network.cancel() }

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
            _ = try await calculate(from: origin, to: item, mode: mode, id: id)
        } catch {
            if id == requestID { errorMessage = message(for: error, mode: mode) }
        }
    }

    func routeToSaved(_ place: SavedPlace, currentLocation: CLLocation?, mode: TravelMode) async {
        destination = place.mapItem
        await recalculate(currentLocation: currentLocation, mode: mode)
    }

    /// With `keepingRoutes`, the current routes stay until a new result replaces them,
    /// so a failed reroute does not discard the route being followed.
    /// Returns true only when new routes were loaded.
    @discardableResult
    func recalculate(currentLocation: CLLocation?, mode: TravelMode, keepingRoutes: Bool = false) async -> Bool {
        guard let item = destination else { return false }
        let previousRoutes = keepingRoutes ? routes : []
        let previousIndex = keepingRoutes ? selectedIndex : 0
        clear()
        destination = item
        routes = previousRoutes
        selectedIndex = previousIndex
        let id = requestID
        guard let origin = usableLocation(currentLocation) else { return false }
        isCalculating = true
        defer { finish(id) }
        do {
            return try await calculate(from: origin, to: item, mode: mode, id: id)
        } catch {
            if id == requestID { errorMessage = message(for: error, mode: mode) }
            return false
        }
    }

    private func message(for error: Error, mode: TravelMode) -> String {
        if network.currentPath.status != .satisfied || (error as? URLError)?.code == .notConnectedToInternet {
            return "Tidak ada koneksi internet. Periksa jaringan dan coba lagi."
        }
        switch (error as? MKError)?.code {
        case .directionsNotFound:
            return "Tidak ada rute \(mode.rawValue.lowercased()) ke tujuan ini."
        case .placemarkNotFound:
            return "Lokasi tujuan tidak ditemukan."
        case .loadingThrottled:
            return "Terlalu banyak permintaan rute. Tunggu sebentar, lalu coba lagi."
        default:
            // MapKit also reports an unreachable destination as serverFailure.
            return "Rute \(mode.rawValue.lowercased()) ke tujuan ini tidak tersedia, atau layanan rute sedang bermasalah."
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

    private func calculate(from origin: CLLocation, to item: MKMapItem, mode: TravelMode, id: UUID) async throws -> Bool {
        let request = MKDirections.Request()
        request.source = MKMapItem(placemark: MKPlacemark(coordinate: origin.coordinate))
        request.destination = item
        request.transportType = mode.transportType
        request.requestsAlternateRoutes = true
        let directions = MKDirections(request: request)
        activeDirections = directions
        let response = try await directions.calculate()
        guard id == requestID else { return false }
        guard !response.routes.isEmpty else {
            errorMessage = "Tidak ada rute \(mode.rawValue.lowercased()) ke tujuan ini."
            return false
        }
        routes = response.routes.sorted { $0.expectedTravelTime < $1.expectedTravelTime }
        selectedIndex = 0
        return true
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
