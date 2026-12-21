import MapKit
import SwiftUI

struct ContentView: View {
    @StateObject private var locationManager = LocationManager()
    @StateObject private var placeSearch = PlaceSearchCompleter()
    @StateObject private var routeManager = RouteManager()
    @State private var cameraPosition: MapCameraPosition = .userLocation(fallback: .automatic)
    @State private var searchText = ""
    @State private var showingSearchResults = false

    var body: some View {
        NavigationStack {
            ZStack(alignment: .top) {
                Map(position: $cameraPosition) {
                    UserAnnotation()
                    if let route = routeManager.route {
                        MapPolyline(route.polyline)
                            .stroke(.blue, lineWidth: 6)
                        if let destination = routeManager.destination {
                            Marker(destination.name ?? "Tujuan", coordinate: destination.placemark.coordinate)
                                .tint(.red)
                        }
                    }
                }
                .mapStyle(.standard(elevation: .realistic))
                .mapControls {
                    MapUserLocationButton()
                    MapCompass()
                    MapScaleView()
                }
                .ignoresSafeArea(edges: .bottom)

                VStack(spacing: 10) {
                    searchPanel
                    if let error = routeManager.errorMessage {
                        Text(error)
                            .font(.footnote)
                            .foregroundStyle(.red)
                            .padding(10)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 12))
                    }
                    if let route = routeManager.route {
                        routeSummary(route)
                    }
                    Spacer()
                }
                .padding()
            }
            .navigationTitle("GeoAR")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Text("1.0.0")
                        .font(.caption.monospaced())
                        .foregroundStyle(.secondary)
                }
            }
            .onAppear { locationManager.requestAccess() }
            .onChange(of: searchText) { _, value in
                placeSearch.query = value
                showingSearchResults = !value.trimmingCharacters(in: .whitespaces).isEmpty
            }
        }
    }

    private var searchPanel: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(.secondary)
                TextField("Cari tempat atau alamat", text: $searchText)
                    .textInputAutocapitalization(.words)
                    .autocorrectionDisabled()
                if !searchText.isEmpty {
                    Button {
                        searchText = ""
                        placeSearch.query = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(14)

            if showingSearchResults && !placeSearch.results.isEmpty {
                Divider()
                ForEach(placeSearch.results, id: \.self) { completion in
                    Button {
                        showingSearchResults = false
                        Task {
                            await routeManager.searchAndRoute(
                                completion: completion,
                                currentLocation: locationManager.location
                            )
                            if let route = routeManager.route {
                                cameraPosition = .rect(route.polyline.boundingMapRect)
                            }
                        }
                    } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(completion.title)
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(.primary)
                            if !completion.subtitle.isEmpty {
                                Text(completion.subtitle)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
        .shadow(radius: 4)
    }

    private func routeSummary(_ route: MKRoute) -> some View {
        HStack(spacing: 14) {
            Image(systemName: "car.fill")
                .font(.title2)
                .foregroundStyle(.blue)
            VStack(alignment: .leading, spacing: 3) {
                Text(String(format: "%.1f km", route.distance / 1000))
                    .font(.headline)
                Text("Sekitar \(Int(route.expectedTravelTime / 60)) menit")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            Button("Hapus") {
                routeManager.clear()
                searchText = ""
                cameraPosition = .userLocation(fallback: .automatic)
            }
            .font(.subheadline.weight(.semibold))
        }
        .padding(14)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
        .shadow(radius: 4)
    }
}
