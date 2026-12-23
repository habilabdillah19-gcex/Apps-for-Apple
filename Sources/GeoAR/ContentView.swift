import Combine
import CoreLocation
import MapKit
import SwiftUI

struct ContentView: View {
    @StateObject private var locationManager = LocationManager()
    @StateObject private var placeSearch = PlaceSearchCompleter()
    @StateObject private var routeManager = RouteManager()
    @StateObject private var navigation = NavigationSession()
    @Environment(\.scenePhase) private var scenePhase
    @State private var lastReroute = Date.distantPast
    @State private var navigationID = UUID()
    @State private var navigationError: String?
    private let gpsClock = Timer.publish(every: 3, on: .main, in: .common).autoconnect()
    @State private var cameraPosition: MapCameraPosition = .userLocation(fallback: .automatic)
    @State private var searchText = ""
    @State private var mode: TravelMode = .driving
    @State private var showingResults = false
    @State private var showingSteps = false
    @FocusState private var searchFocused: Bool

    @AppStorage("geoar.places.v1") private var placeData = Data()
    @State private var showingPlaces = false

    private var book: PlaceBook {
        get { (try? JSONDecoder().decode(PlaceBook.self, from: placeData)) ?? PlaceBook() }
        nonmutating set {
            if let data = try? JSONEncoder().encode(newValue) { placeData = data }
        }
    }

    var body: some View {
        NavigationStack {
            Map(position: $cameraPosition) {
                UserAnnotation()
                ForEach(routeManager.routes.indices, id: \.self) { index in
                    if index != routeManager.selectedIndex && !navigation.isActive {
                        MapPolyline(routeManager.routes[index].polyline)
                            .stroke(.gray.opacity(0.65), lineWidth: 4)
                    }
                }
                if let route = routeManager.route {
                    MapPolyline(route.polyline).stroke(.blue, lineWidth: 6)
                }
                if let destination = routeManager.destination {
                    Marker(destination.name ?? "Tujuan", coordinate: destination.placemark.coordinate)
                        .tint(.red)
                }
            }
            .mapStyle(.standard(elevation: .realistic))
            .mapControls {
                MapUserLocationButton()
                MapCompass()
                MapScaleView()
            }
            .safeAreaInset(edge: .top, spacing: 0) {
                VStack(spacing: 8) {
                    if !navigation.isActive { searchPanel }
                    if let navigationError {
                        Text(navigationError).font(.footnote).padding(10)
                            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 12))
                    }
                    if let error = routeManager.errorMessage {
                        Text(error).font(.footnote).foregroundStyle(.red)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(12).background(.regularMaterial, in: RoundedRectangle(cornerRadius: 12))
                    }
                    if locationManager.location == nil {
                        Text(locationManager.statusText).font(.footnote)
                            .padding(8).background(.regularMaterial, in: Capsule())
                    }
                }
                .padding(12)
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if navigation.isActive {
                    navigationPanel
                } else if routeManager.isCalculating {
                    HStack {
                        ProgressView()
                        Text("Menghitung rute…")
                        Spacer()
                        Button("Batal") { reset() }
                    }
                    .padding().background(.regularMaterial)
                } else if let route = routeManager.route {
                    routeSummary(route)
                } else if routeManager.destination != nil {
                    Button("Coba hitung ulang") { recalculate() }
                        .buttonStyle(.borderedProminent)
                        .padding().background(.regularMaterial)
                }
            }
            .navigationTitle("GeoAR")
            .navigationBarTitleDisplayMode(.inline)
            .onAppear { locationManager.requestAccess() }
            .onReceive(locationManager.$location) { location in
                if let location {
                    if !navigation.isActive { placeSearch.setRegion(around: location.coordinate) }
                }
                updateNavigation(location)
            }
            .onReceive(gpsClock) { _ in
                if navigation.isActive { updateNavigation(locationManager.location) }
            }
            .onChange(of: scenePhase) { _, phase in
                if phase == .background && navigation.isActive { endNavigation() }
            }
            .onChange(of: searchText) { _, value in
                placeSearch.query = searchFocused ? value : ""
                showingResults = !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && searchFocused
            }
            .onChange(of: mode) { _, _ in
                if routeManager.destination != nil { recalculate() }
                else if routeManager.isCalculating { reset() }
            }
            .sheet(isPresented: $showingPlaces) {
                SavedPlacesView(book: Binding(get: { book }, set: { book = $0 })) { place in
                    showingPlaces = false
                    navigationError = nil
                    searchText = place.name
                    Task {
                        await routeManager.routeToSaved(place, currentLocation: locationManager.location, mode: mode)
                        fitRoute()
                    }
                }
            }
            .sheet(isPresented: $showingSteps) {
                if let route = routeManager.route {
                    RouteStepsView(route: route, destination: routeManager.destination?.name ?? "Tujuan")
                }
            }
        }
    }

    private var searchPanel: some View {
        VStack(spacing: 8) {
            HStack(spacing: 10) {
                Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                TextField("Cari tempat atau alamat", text: $searchText)
                    .focused($searchFocused)
                    .autocorrectionDisabled()
                    .onTapGesture {
                        placeSearch.query = searchText
                        showingResults = !searchText.isEmpty
                    }
                Button {
                    searchFocused = false
                    showingResults = false
                    placeSearch.query = ""
                    showingPlaces = true
                } label: {
                    Image(systemName: "bookmark.circle.fill").font(.title2)
                }
                .accessibilityLabel("Tujuan saya")
                if !searchText.isEmpty || routeManager.destination != nil {
                    Button { reset() } label: {
                        Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                    }
                    .accessibilityLabel("Bersihkan tujuan")
                }
            }
            Picker("Moda perjalanan", selection: $mode) {
                ForEach(TravelMode.allCases) { value in
                    Label(value.rawValue, systemImage: value.icon).tag(value)
                }
            }
            .pickerStyle(.segmented)
            if showingResults {
                if let message = placeSearch.errorMessage {
                    Text(message).font(.caption).foregroundStyle(.secondary)
                }
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(placeSearch.results, id: \.self) { completion in
                            Button {
                                searchFocused = false
                                searchText = completion.title
                                showingResults = false
                                Task {
                                    await routeManager.searchAndRoute(completion: completion,
                                        currentLocation: locationManager.location, mode: mode)
                                    fitRoute()
                                }
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(completion.title).font(.subheadline.weight(.medium))
                                    if !completion.subtitle.isEmpty {
                                        Text(completion.subtitle).font(.caption).foregroundStyle(.secondary)
                                    }
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.vertical, 10)
                            }
                            .buttonStyle(.plain)
                            Divider()
                        }
                    }
                }
                .frame(maxHeight: 220)
                .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(14)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
    }

    private func routeSummary(_ route: MKRoute) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if let item = routeManager.destination {
                let place = SavedPlace(item)
                HStack {
                    Text(place.name).font(.subheadline.weight(.semibold)).lineLimit(2)
                    Spacer()
                    Menu {
                        Button(book.contains(place) ? "Hapus dari favorit" : "Tambah ke favorit") {
                            book.toggleFavorite(place)
                        }
                        Button(book.home == nil ? "Jadikan Rumah" : "Ganti lokasi Rumah") { book.home = place }
                        Button(book.work == nil ? "Jadikan Kantor" : "Ganti lokasi Kantor") { book.work = place }
                    } label: {
                        Image(systemName: book.contains(place) ? "bookmark.fill" : "bookmark")
                            .frame(width: 44, height: 44)
                    }
                    .accessibilityLabel("Kelola tujuan")
                }
            }
            HStack(alignment: .firstTextBaseline) {
                Label(TravelFormat.duration(route.expectedTravelTime), systemImage: mode.icon)
                    .font(.title2.bold())
                Text(TravelFormat.distance(route.distance)).foregroundStyle(.secondary)
                Spacer()
                Text("Estimasi").font(.caption).foregroundStyle(.secondary)
            }
            if routeManager.routes.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        ForEach(routeManager.routes.indices, id: \.self) { index in
                            Button {
                                routeManager.select(index)
                                fitRoute()
                            } label: {
                                Text(TravelFormat.duration(routeManager.routes[index].expectedTravelTime))
                                    .font(.subheadline.weight(.medium))
                                    .padding(8)
                                    .background(index == routeManager.selectedIndex ? Color.blue.opacity(0.16) : Color.clear,
                                                in: RoundedRectangle(cornerRadius: 8))
                            }
                            .buttonStyle(.bordered)
                            .accessibilityLabel("Rute \(index + 1), \(TravelFormat.duration(routeManager.routes[index].expectedTravelTime))")
                        }
                    }
                }
            }
            HStack {
                Button("Perbarui rute") { recalculate() }.buttonStyle(.bordered)
                Spacer()
                Button("Petunjuk rute") { showingSteps = true }.buttonStyle(.bordered)
            }
        }
        .padding(16)
        .background(.regularMaterial)
        .safeAreaInset(edge: .bottom) {
            Button {
                beginNavigation(route)
            } label: {
                Label("Mulai navigasi (beta)", systemImage: "location.north.line.fill")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .padding(.horizontal, 16)
            .padding(.bottom, 8)
            .background(.regularMaterial)
        }
    }

    private var navigationPanel: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Navigasi beta").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                Spacer()
                Button {
                    navigation.voiceEnabled.toggle()
                } label: {
                    Image(systemName: navigation.voiceEnabled ? "speaker.wave.2.fill" : "speaker.slash.fill")
                }
                .accessibilityLabel(navigation.voiceEnabled ? "Matikan suara" : "Aktifkan suara")
            }
            Text(navigation.instruction).font(.title3.bold())
            if let next = navigation.nextInstruction, let distance = navigation.distanceToNext {
                Text("Berikutnya · \(TravelFormat.distance(distance))").font(.caption.weight(.semibold))
                Text(next).font(.subheadline)
            }
            if let remaining = navigation.remaining {
                Text("Sisa sekitar \(TravelFormat.distance(remaining))").font(.subheadline).foregroundStyle(.secondary)
            }
            if navigation.phase == .rerouting {
                ProgressView("Mencari rute baru")
            }
            if navigation.phase == .uncertain || navigation.phase == .offRoute {
                Button("Hitung ulang rute") { reroute() }
                    .buttonStyle(.borderedProminent)
            }
            Text("Ikuti rambu dan kondisi jalan. Jangan gunakan sebagai satu-satunya panduan.")
                .font(.caption).foregroundStyle(.secondary)
            Button(navigation.phase == .arrived ? "Selesai" : "Akhiri navigasi", role: .destructive) {
                endNavigation()
            }
            .buttonStyle(.bordered)
        }
        .padding(16)
        .background(.regularMaterial)
    }

    private func beginNavigation(_ route: MKRoute) {
        navigationError = nil
        navigationID = UUID()
        lastReroute = .distantPast
        guard navigation.start(route: route) else {
            navigationError = "Geometri petunjuk tidak tersedia untuk navigasi GPS."
            return
        }
        if book.historyEnabled, let item = routeManager.destination {
            book.record(SavedPlace(item))
        }
        cameraPosition = .userLocation(followsHeading: true, fallback: .automatic)
        updateNavigation(locationManager.location)
    }

    private func updateNavigation(_ location: CLLocation?) {
        guard navigation.isActive else { return }
        navigation.update(location)
        if navigation.phase == .offRoute && !routeManager.isCalculating &&
            Date().timeIntervalSince(lastReroute) >= 45 {
            reroute()
        }
    }

    private func reroute() {
        guard navigation.isActive, !routeManager.isCalculating,
              navigation.phase != .rerouting, let location = locationManager.location,
              location.horizontalAccuracy >= 0, location.horizontalAccuracy <= 35,
              abs(location.timestamp.timeIntervalSinceNow) < 12 else { return }
        let id = navigationID
        lastReroute = Date()
        navigation.beginRerouting()
        Task {
            guard navigationID == id, navigation.isActive else { return }
            let updated = await routeManager.recalculate(currentLocation: location, mode: mode, keepingRoutes: true)
            guard navigationID == id, navigation.isActive else { return }
            guard updated, let route = routeManager.route else {
                navigation.rerouteFailed()
                return
            }
            if navigation.start(route: route) {
                updateNavigation(locationManager.location)
            } else {
                navigationError = "Geometri petunjuk tidak tersedia untuk navigasi GPS."
            }
        }
    }

    private func endNavigation() {
        navigationID = UUID()
        if navigation.phase == .rerouting { routeManager.clear() }
        navigation.stop()
        fitRoute()
    }

    private func fitRoute() {
        guard let route = routeManager.route else { return }
        cameraPosition = .rect(route.polyline.boundingMapRect)
    }

    private func recalculate() {
        navigationError = nil
        Task {
            await routeManager.recalculate(currentLocation: locationManager.location, mode: mode)
            fitRoute()
        }
    }

    private func reset() {
        endNavigation()
        navigationError = nil
        searchFocused = false
        searchText = ""
        showingResults = false
        routeManager.clear()
        cameraPosition = .userLocation(fallback: .automatic)
    }
}
