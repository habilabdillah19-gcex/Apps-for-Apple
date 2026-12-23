import AVFoundation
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
    @State private var satellite = false
    @State private var followedFix: Date?
    @State private var showingAR = false
    @State private var chosenText: String?
    @StateObject private var journal = Journal()
    @State private var showingJournal = false
    @State private var journalNote: String?
    @AppStorage(PathColor.key) private var pathColor = PathColor.mint
    @State private var walking = false
    @State private var lastStep = Date.distantPast
    /// "Lanjut jalan" keeps the AR card small until the user walks and stops again.
    @State private var compactUntilWalking = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var tripStart = Date()
    @State private var tripEnd: Date?
    /// Distance covered on routes that were replaced by a reroute.
    @State private var travelled = 0.0

    private var book: PlaceBook {
        get { (try? JSONDecoder().decode(PlaceBook.self, from: placeData)) ?? PlaceBook() }
        nonmutating set {
            if let data = try? JSONEncoder().encode(newValue) { placeData = data }
        }
    }

    var body: some View {
        background
            .safeAreaInset(edge: .top, spacing: 0) { topPanel }
            .safeAreaInset(edge: .bottom, spacing: 0) { bottomPanel }
            .overlay(alignment: .trailing) {
                if !showingResults && !showingAR { mapButtons }
            }
            .tint(Theme.mint)
            .preferredColorScheme(.dark)
            .onAppear { locationManager.requestAccess() }
            .onReceive(locationManager.$location) { location in
                if let location {
                    if !navigation.isActive { placeSearch.setRegion(around: location.coordinate) }
                }
                updateNavigation(location)
                updateWalking(location)
            }
            .onReceive(gpsClock) { _ in
                if navigation.isActive { updateNavigation(locationManager.location) }
            }
            .onChange(of: scenePhase) { _, phase in
                if phase == .background && navigation.isActive { endNavigation() }
            }
            .onChange(of: navigation.isActive) { _, active in
                // Auto-lock would send the app to the background and end navigation.
                UIApplication.shared.isIdleTimerDisabled = active
                locationManager.isNavigating = active
                if !active { showingAR = false }
            }
            .onChange(of: searchText) { _, value in
                // Focus can still be on for a moment after a result was tapped.
                if value == chosenText {
                    placeSearch.query = ""
                    showingResults = false
                    return
                }
                chosenText = nil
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
                    open(place)
                }
            }
            .fullScreenCover(isPresented: $showingJournal) {
                JournalView(journal: journal) { place in
                    if navigation.isActive { reset() }
                    open(place)
                }
            }
            .sheet(isPresented: $showingSteps) {
                if let route = routeManager.route {
                    RouteStepsView(route: route, destination: routeManager.destination?.name ?? "Tujuan")
                }
            }
    }

    @ViewBuilder private var background: some View {
        if showingAR, let destination = routeManager.destination {
            ARRouteView(trip: trip(to: destination), color: pathColor)
        } else {
            map
        }
    }

    private func trip(to destination: MKMapItem) -> ARTrip {
        let location = locationManager.location
        let progress = navigation.progress
        return ARTrip(routeID: navigation.routeID, route: navigation.geometry, progress: progress,
                      position: location.map { navigation.local($0.coordinate) }, fixTime: location?.timestamp,
                      accuracy: location?.horizontalAccuracy, headingAccuracy: headingAccuracy,
                      nextTurn: navigation.distanceToNext.map { $0 + (progress ?? 0) },
                      destination: navigation.local(destination.placemark.coordinate),
                      guiding: navigation.phase == .guiding, arrived: navigation.phase == .arrived,
                      walking: walking, reduceMotion: reduceMotion)
    }

    private var headingAccuracy: Double? {
        #if targetEnvironment(simulator)
        5
        #else
        locationManager.heading?.headingAccuracy
        #endif
    }

    private func openAR() {
        navigationError = nil
        #if targetEnvironment(simulator)
        showingAR = true
        #else
        Task {
            if await AVCaptureDevice.requestAccess(for: .video) {
                compactUntilWalking = false
                showingAR = navigation.isActive
            } else {
                navigationError = "Izin kamera ditolak. Aktifkan di Pengaturan > GeoAR untuk memakai AR."
            }
        }
        #endif
    }

    /// Short stops, such as at a crossing, do not bring the larger card back.
    private func updateWalking(_ location: CLLocation?) {
        guard let location, location.speed >= 0 else { return }
        if location.speed > 0.7 {
            lastStep = location.timestamp
            walking = true
            compactUntilWalking = false
        } else if location.timestamp.timeIntervalSince(lastStep) > 4 {
            walking = false
        }
    }

    private var map: some View {
        Map(position: $cameraPosition) {
            UserAnnotation()
            ForEach(routeManager.routes.indices, id: \.self) { index in
                if index != routeManager.selectedIndex && !navigation.isActive {
                    MapPolyline(routeManager.routes[index].polyline)
                        .stroke(Theme.text.opacity(0.45), lineWidth: 4)
                }
            }
            if let route = routeManager.route {
                MapPolyline(route.polyline).stroke(Theme.mint.opacity(0.25), lineWidth: 16)
                MapPolyline(route.polyline).stroke(Theme.mint, lineWidth: 6)
            }
            if let destination = routeManager.destination {
                Marker(destination.name ?? "Tujuan", coordinate: destination.placemark.coordinate)
                    .tint(Theme.magenta)
            }
        }
        .mapStyle(satellite ? .hybrid(elevation: .realistic) : .standard(elevation: .realistic))
        .mapControls { MapCompass() }
    }

    private var mapButtons: some View {
        VStack(spacing: 8) {
            MapButton(symbol: satellite ? "map" : "square.3.layers.3d",
                      label: satellite ? "Tampilkan peta jalan" : "Tampilkan citra satelit") { satellite.toggle() }
            MapButton(symbol: "location", label: "Ke lokasi saya") {
                cameraPosition = .userLocation(fallback: .automatic)
                followRoute(locationManager.location)
            }
        }
        .padding(.trailing, 16)
    }

    private var topPanel: some View {
        VStack(spacing: 8) {
            if !navigation.isActive {
                searchPanel
            } else if navigation.phase != .arrived {
                ManeuverCard(navigation: navigation, accuracy: locationManager.location?.horizontalAccuracy)
            }
            if let navigationError { message(navigationError, Theme.yellow) }
            if let error = routeManager.errorMessage { message(error, Theme.danger) }
            if locationManager.location == nil { message(locationManager.statusText, Theme.yellow) }
        }
        .padding(12)
    }

    private func message(_ text: String, _ color: Color) -> some View {
        Text(text)
            .font(Theme.body(14, relativeTo: .footnote))
            .foregroundStyle(color)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 18)
            .padding(.vertical, 12)
            .glassCard(radius: 22)
    }

    @ViewBuilder private var bottomPanel: some View {
        let name = routeManager.destination?.name ?? "Tujuan"
        if navigation.phase == .arrived {
            ArrivalCard(destination: name, gap: gapToDestination, distance: travelled + navigation.total,
                        duration: (tripEnd ?? Date()).timeIntervalSince(tripStart), mode: mode,
                        journalNote: journalNote, openJournal: { showingJournal = true }, done: reset)
        } else if showingAR {
            ARNavigationCard(navigation: navigation, destination: name, route: routeManager.route,
                             compact: walking || compactUntilWalking,
                             showMap: { showingAR = false }, keepWalking: { compactUntilWalking = true })
        } else if navigation.isActive {
            NavigationCard(navigation: navigation, destination: name,
                           openAR: mode == .walking && ARRouteController.isSupported ? openAR : nil,
                           reroute: reroute, end: endNavigation)
        } else if showingResults {
            EmptyView()
        } else if routeManager.isCalculating {
            HStack(spacing: 12) {
                ProgressView().tint(Theme.mint)
                Text("Menghitung rute…").font(Theme.body())
                Spacer()
                Button("Batal") { reset() }.buttonStyle(SecondaryButtonStyle())
            }
            .foregroundStyle(Theme.text)
            .padding(16).glassCard().padding(12)
        } else if routeManager.route != nil, let item = routeManager.destination {
            RoutePreviewCard(routes: routeManager.routes, selectedIndex: routeManager.selectedIndex,
                             destination: SavedPlace(item), mode: $mode,
                             book: Binding(get: { book }, set: { book = $0 }),
                             select: { routeManager.select($0); fitRoute() },
                             refresh: recalculate, showSteps: { showingSteps = true },
                             start: { if let route = routeManager.route { beginNavigation(route) } })
        } else if routeManager.destination != nil {
            // Changing the mode here can find a route where the other mode had none.
            HStack(spacing: 12) {
                ModePicker(mode: $mode)
                Button("Coba lagi") { recalculate() }.buttonStyle(PrimaryButtonStyle())
            }
            .padding(16).glassCard().padding(12)
        } else {
            HomePanel(book: book, open: open, showPlaces: { showingPlaces = true },
                      showJournal: { showingJournal = true })
        }
    }

    private var searchPanel: some View {
        VStack(spacing: 8) {
            HStack(spacing: 12) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 19, weight: .medium)).foregroundStyle(Theme.mint)
                TextField("", text: $searchText,
                          prompt: Text("Mau ke mana?").foregroundStyle(Theme.text))
                    .font(Theme.title(18, relativeTo: .headline))
                    .foregroundStyle(Theme.text)
                    .focused($searchFocused)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .accessibilityLabel("Cari tempat atau alamat")
                    .onTapGesture {
                        placeSearch.query = searchText
                        showingResults = !searchText.isEmpty
                    }
                if !searchText.isEmpty || routeManager.destination != nil {
                    Button { reset() } label: {
                        Image(systemName: "xmark").font(.system(size: 16, weight: .bold))
                            .foregroundStyle(Theme.text).frame(width: 44, height: 44)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Bersihkan tujuan")
                }
            }
            .padding(.leading, 20).padding(.trailing, 6)
            .frame(minHeight: 56)
            .glassCard()
            if showingResults { results }
        }
    }

    private var results: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                if let message = placeSearch.errorMessage {
                    Text(message).font(Theme.body(14, relativeTo: .footnote)).padding(.vertical, 14)
                }
                ForEach(placeSearch.results, id: \.self) { completion in
                    Button { choose(completion) } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(completion.title).font(Theme.body(16, bold: true))
                            if !completion.subtitle.isEmpty {
                                Text(completion.subtitle)
                                    .font(Theme.body(13, relativeTo: .footnote))
                                    .foregroundStyle(Theme.text.opacity(0.8))
                            }
                        }
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                        .padding(.vertical, 6)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    Divider().overlay(Theme.text.opacity(0.12))
                }
            }
            .padding(.horizontal, 20)
        }
        .scrollDismissesKeyboard(.interactively)
        .foregroundStyle(Theme.text)
        .frame(maxHeight: 300)
        .fixedSize(horizontal: false, vertical: true)
        .padding(.vertical, 8)
        .glassCard()
    }

    private func choose(_ completion: MKLocalSearchCompletion) {
        searchFocused = false
        chosenText = completion.title
        searchText = completion.title
        showingResults = false
        navigationError = nil
        Task {
            await routeManager.searchAndRoute(completion: completion,
                currentLocation: locationManager.location, mode: mode)
            fitRoute()
        }
    }

    private func open(_ place: SavedPlace) {
        searchFocused = false
        showingResults = false
        navigationError = nil
        chosenText = place.name
        searchText = place.name
        Task {
            await routeManager.routeToSaved(place, currentLocation: locationManager.location, mode: mode)
            fitRoute()
        }
    }

    private func beginNavigation(_ route: MKRoute) {
        navigationError = nil
        navigationID = UUID()
        lastReroute = .distantPast
        guard navigation.start(route: route) else {
            navigationError = "Geometri petunjuk tidak tersedia untuk navigasi GPS."
            return
        }
        tripStart = Date()
        tripEnd = nil
        travelled = 0
        if book.historyEnabled, let item = routeManager.destination {
            book.record(SavedPlace(item))
        }
        cameraPosition = .userLocation(fallback: .automatic)
        updateNavigation(locationManager.location)
    }

    private func updateNavigation(_ location: CLLocation?) {
        guard navigation.isActive else { return }
        navigation.update(location)
        if navigation.phase == .arrived && tripEnd == nil { finishTrip() }
        if !cameraPosition.positionedByUser { followRoute(location) }
        if navigation.phase == .offRoute && !routeManager.isCalculating &&
            Date().timeIntervalSince(lastReroute) >= 45 {
            reroute()
        }
    }

    /// Keeps the road ahead in view, until the user moves the map.
    private func followRoute(_ location: CLLocation?) {
        guard navigation.phase == .guiding, let location, location.timestamp != followedFix,
              let direction = navigation.progress.flatMap({ navigation.geometry.tangent(at: $0) }) else { return }
        followedFix = location.timestamp
        let camera = MapCamera(centerCoordinate: location.coordinate, distance: mode == .walking ? 500 : 1100,
                               heading: ARGuide.bearing(RoutePoint(x: 0, y: 0), direction), pitch: 45)
        withAnimation(reduceMotion ? nil : .linear(duration: 0.9)) { cameraPosition = .camera(camera) }
    }

    /// Straight-line distance left when the road network ends before the destination.
    private var gapToDestination: Double {
        guard let destination = routeManager.destination, let end = navigation.geometry.segments.last?.end else { return 0 }
        return end.distance(to: navigation.local(destination.placemark.coordinate))
    }

    private func finishTrip() {
        let end = Date()
        tripEnd = end
        journalNote = gapToDestination > 60 ? nil : routeManager.destination.flatMap {
            journal.record(SavedPlace($0), mode: mode, meters: travelled + navigation.total,
                           seconds: end.timeIntervalSince(tripStart))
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
            let covered = navigation.covered
            if navigation.start(route: route) {
                travelled += covered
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
        chosenText = nil
        searchText = ""
        showingResults = false
        routeManager.clear()
        cameraPosition = .userLocation(fallback: .automatic)
    }
}
