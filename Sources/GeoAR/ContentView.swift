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
    @FocusState private var searchFocused: Bool

    @AppStorage("geoar.places.v1") private var placeData = Data()
    @State private var showingPlaces = false
    @State private var satellite = false
    @State private var followedFix: Date?
    @State private var showingAR = false
    @State private var chosenText: String?
    @StateObject private var journal = Journal()
    @State private var tab = AppTab.map
    @State private var toast: Toast?
    @State private var previewLevel = RoutePreviewCard.Level.medium
    @Environment(\.colorScheme) private var scheme
    @AppStorage(Appearance.key) private var appearance = Appearance.system
    @Environment(\.verticalSizeClass) private var verticalSize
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

    @AppStorage("geoar.plan.v1") private var planData = Data()
    @AppStorage("geoar.active.v1") private var activeData = Data()
    @State private var showingExplore = false
    @StateObject private var nearby = NearbyPlaces()
    /// Distance along the route of the simulated position, or nil outside a simulation.
    @State private var practiceMeters: Double?
    private let practiceClock = Timer.publish(every: 1, on: .main, in: .common).autoconnect()
    @State private var isPicking = false
    @State private var picked: CLLocationCoordinate2D?

    private struct ActiveTrip: Codable { let place: SavedPlace; let walking: Bool; let started: Date }

    private var plan: TripPlan {
        get { (try? JSONDecoder().decode(TripPlan.self, from: planData)) ?? TripPlan() }
        nonmutating set {
            if let data = try? JSONEncoder().encode(newValue) { planData = data }
        }
    }

    private var unfinished: ActiveTrip? {
        guard let trip = try? JSONDecoder().decode(ActiveTrip.self, from: activeData),
              Date().timeIntervalSince(trip.started) < 12 * 3600 else { return nil }
        return trip
    }

    private var book: PlaceBook {
        get { (try? JSONDecoder().decode(PlaceBook.self, from: placeData)) ?? PlaceBook() }
        nonmutating set {
            if let data = try? JSONEncoder().encode(newValue) { placeData = data }
        }
    }

    var body: some View {
        sheets(events(screen))
    }

    private var screen: some View {
        background
            .overlay(alignment: .trailing) {
                if !hidesCards && (isWide || !showingResults && !coversMap) { mapButtons }
            }
            .toast($toast)
            .safeAreaInset(edge: .top, spacing: 0) { if !hidesCards && !isWide { topPanel } }
            .safeAreaInset(edge: .bottom, spacing: 0) { if !hidesCards && !isWide { bottomPanel } }
            .safeAreaInset(edge: .leading, spacing: 0) { if !hidesCards && isWide { sidePanel } }
            .accessibilityHidden(showsPage)
            .overlay { page }
            .tint(Theme.mint)
            .sensoryFeedback(.impact, trigger: navigation.nextInstruction)
            .sensoryFeedback(.success, trigger: navigation.phase) { _, new in new == .arrived }
    }

    /// Only one tab bar may exist at a time, so the map cards go away while a page covers them.
    private var showsPage: Bool { tab == .journal || tab == .trips }

    /// The camera has its own text and controls, without cards.
    private var hidesCards: Bool { showsPage || showingAR }

    /// An iPhone on its side: the cards move to the left and the map or street keeps the rest.
    private var isWide: Bool { verticalSize == .compact }

    /// The open instruction list leaves no room for the map buttons.
    private var coversMap: Bool { previewLevel == .large && !navigation.isActive && routeManager.route != nil }

    /// Map content does not follow the theme of the view around it, so the color is chosen here.
    private var routeColor: Color { scheme == .dark || satellite ? Theme.arMint : Theme.deepMint }

    private var sidePanel: some View {
        ViewThatFits(in: .vertical) {
            VStack(spacing: 0) { topPanel; Spacer(minLength: 0); bottomPanel }
            ScrollView { VStack(spacing: 0) { topPanel; bottomPanel } }
        }
        .frame(width: 390)
        .frame(maxHeight: .infinity)
    }

    /// Trips and journal cover the map, which stays loaded underneath.
    @ViewBuilder private var page: some View {
        if showsPage {
            VStack(spacing: 0) {
                if tab == .journal {
                    JournalView(journal: journal) { place in
                        tab = .map
                        if navigation.isActive { reset() }
                        open(place)
                    }
                } else {
                    NavigationStack {
                        PlanView(plan: Binding(get: { plan }, set: { plan = $0 })) { place in
                            tab = .map
                            openPlanned(place)
                        }
                    }
                }
                AppTabBar(selected: tab, select: choose)
            }
            .background(Theme.navy)
        }
    }

    private func choose(_ next: AppTab) {
        searchFocused = false
        if next == .explore {
            tab = .map
            withCamera { showingExplore = true }
        } else { tab = next }
    }

    private func events(_ content: some View) -> some View {
        content
            .onAppear {
                locationManager.requestAccess()
                appearance.apply(overCamera: showingAR)
            }
            .onChange(of: appearance) { _, new in new.apply(overCamera: showingAR) }
            .onChange(of: showingAR) { _, new in appearance.apply(overCamera: new) }
            .onReceive(locationManager.$location) { location in
                if let location {
                    if !navigation.isActive { placeSearch.setRegion(around: location.coordinate) }
                }
                guard practiceMeters == nil else { return }
                updateNavigation(location)
                updateWalking(location)
                if showingAR { nearby.refresh(location) }
            }
            .onReceive(gpsClock) { _ in
                if navigation.isActive && practiceMeters == nil { updateNavigation(locationManager.location) }
            }
            .onReceive(practiceClock) { _ in advancePractice() }
            .onChange(of: scenePhase) { _, phase in
                guard phase == .background else { return }
                // The camera stops in the background; map guidance and voice continue.
                showingAR = false
                showingExplore = false
            }
            .onChange(of: navigation.isActive) { _, active in
                UIApplication.shared.isIdleTimerDisabled = active
                locationManager.isContinuous = active
                locationManager.worksInBackground = active && practiceMeters == nil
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
    }

    private func sheets(_ content: some View) -> some View {
        content
            .onChange(of: showingExplore) { _, exploring in
                locationManager.isContinuous = exploring || navigation.isActive
            }
            .fullScreenCover(isPresented: $showingExplore) {
                ExploreView(locationManager: locationManager, headingAccuracy: headingAccuracy,
                            close: { showingExplore = false }) { place in
                    showingExplore = false
                    mode = .walking
                    open(place)
                }
            }
            .sheet(isPresented: $showingPlaces) {
                SavedPlacesView(book: Binding(get: { book }, set: { book = $0 })) { place in
                    showingPlaces = false
                    open(place)
                }
            }
    }

    @ViewBuilder private var background: some View {
        if showingAR, let destination = routeManager.destination {
            ARRouteView(trip: trip(to: destination), color: pathColor, navigation: navigation, content: arContent(destination))
        } else {
            map
        }
    }

    private func arContent(_ destination: MKMapItem) -> ARHudContent {
        var messages = [navigationError, routeManager.errorMessage].compactMap { $0 }
        if locationManager.location == nil { messages.append(locationManager.statusText) }
        return ARHudContent(
            destination: destination.name ?? "Tujuan", route: routeManager.route,
            accuracy: locationManager.location?.horizontalAccuracy, compact: walking || compactUntilWalking,
            messages: messages, distance: travelled + navigation.total,
            duration: (tripEnd ?? Date()).timeIntervalSince(tripStart), gap: gapToDestination, inJournal: journalNote != nil, mode: mode,
            pace: routeManager.route.map { $0.distance / max(1, $0.expectedTravelTime) },
            showMap: { showingAR = false }, keepWalking: { compactUntilWalking = true }, end: endNavigation,
            done: reset, next: journalNote == nil ? nil : plan.next.map { stop in { openPlanned(stop) } })
    }

    private func trip(to destination: MKMapItem) -> ARTrip {
        let location = locationManager.location
        let progress = navigation.progress
        return ARTrip(routeID: navigation.routeID, route: navigation.geometry, progress: progress,
                      position: location.map { navigation.local($0.coordinate) }, fixTime: location?.timestamp,
                      accuracy: location?.horizontalAccuracy, headingAccuracy: headingAccuracy,
                      nextTurn: navigation.distanceToNext.map { $0 + (progress ?? 0) },
                      turnSide: InstructionText.turn(navigation.nextInstruction),
                      destination: navigation.local(destination.placemark.coordinate),
                      guiding: navigation.phase == .guiding, arrived: navigation.phase == .arrived,
                      walking: walking, reduceMotion: reduceMotion,
                      destinationName: destination.name ?? "Tujuan", driving: mode == .driving,
                      course: location?.course, speed: location?.speed,
                      places: nearby.places.map { ARPlace($0.place, navigation.frame) })
    }

    private var headingAccuracy: Double? {
        #if targetEnvironment(simulator)
        5
        #else
        locationManager.heading?.headingAccuracy
        #endif
    }

    private var offersAR: Bool {
        practiceMeters == nil && (mode == .walking ? ARRouteController.isSupported : ARRouteController.isDrivingSupported)
    }

    private func openAR() {
        withCamera {
            compactUntilWalking = false
            showingAR = navigation.isActive
            nearby.refresh(locationManager.location)
        }
    }

    private func withCamera(_ action: @escaping () -> Void) {
        navigationError = nil
        #if targetEnvironment(simulator)
        action()
        #else
        Task {
            if await AVCaptureDevice.requestAccess(for: .video) {
                action()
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
        MapReader { proxy in
            routeMap.onTapGesture { point in
                if isPicking { picked = proxy.convert(point, from: .local) }
            }
        }
    }

    private var routeMap: some View {
        Map(position: $cameraPosition) {
            UserAnnotation()
            if let practiceLocation {
                Marker("Simulasi", systemImage: "figure.walk", coordinate: practiceLocation.coordinate).tint(Theme.yellow)
            }
            if isPicking, let picked {
                Marker("Titik pilihan", coordinate: picked).tint(Theme.magenta)
            }
            ForEach(routeManager.routes.indices, id: \.self) { index in
                if index != routeManager.selectedIndex && !navigation.isActive {
                    MapPolyline(routeManager.routes[index].polyline)
                        .stroke(Theme.text.opacity(0.45), lineWidth: 4)
                }
            }
            if let route = routeManager.route {
                MapPolyline(route.polyline).stroke(routeColor.opacity(0.25), lineWidth: 16)
                MapPolyline(route.polyline).stroke(routeColor, lineWidth: 6)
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
            Menu {
                Picker("Peta", selection: $satellite) {
                    Text("Peta jalan").tag(false)
                    Text("Citra satelit").tag(true)
                }
                .pickerStyle(.inline)
                Picker("Tema", selection: $appearance) {
                    ForEach(Appearance.allCases) { Text($0.rawValue).tag($0) }
                }
                .pickerStyle(.inline)
            } label: { MapButton.icon("square.3.layers.3d") }
                .accessibilityLabel("Jenis peta dan tema")
            MapButton(symbol: "location", label: "Ke lokasi saya") {
                cameraPosition = .userLocation(fallback: .automatic)
                followedFix = nil
                followRoute(practiceLocation ?? locationManager.location)
            }
            if navigation.isActive && navigation.phase != .arrived {
                MapButton(symbol: navigation.voiceEnabled ? "speaker.wave.2.fill" : "speaker.slash.fill",
                          label: navigation.voiceEnabled ? "Matikan suara" : "Aktifkan suara") {
                    navigation.voiceEnabled.toggle()
                }
            }
            if !navigation.isActive && !isPicking {
                MapButton(symbol: "mappin", label: "Pilih titik di peta") {
                    reset()
                    isPicking = true
                }
            }
        }
        .padding(.trailing, 16)
    }

    private var topPanel: some View {
        VStack(spacing: 8) {
            if isPicking {
                message("Ketuk peta untuk memilih tujuan.", Theme.text)
            } else if !navigation.isActive {
                searchPanel
            } else if navigation.phase != .arrived {
                ManeuverCard(navigation: navigation, accuracy: practiceMeters == nil ? locationManager.location?.horizontalAccuracy : nil)
            }
            if practiceMeters != nil { message("Simulasi. Posisi ini bukan lokasi Anda.", Theme.yellow) }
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
                        journalNote: journalNote, openJournal: { tab = .journal },
                        next: practiceMeters == nil && journalNote != nil ? plan.next : nil, openNext: openPlanned,
                        isPractice: practiceMeters != nil, done: reset)
        } else if navigation.isActive {
            NavigationCard(navigation: navigation, destination: name,
                           openAR: offersAR ? openAR : nil,
                           reroute: reroute, end: endNavigation)
        } else if isPicking {
            HStack(spacing: 12) {
                Button("Batal") { isPicking = false; picked = nil }.buttonStyle(SecondaryButtonStyle())
                Button("Gunakan titik ini") { usePicked() }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(picked == nil)
                    .opacity(picked == nil ? 0.5 : 1)
            }
            .padding(16).glassCard().padding(12)
        } else if showingResults {
            EmptyView()
        } else if routeManager.isCalculating {
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 12) {
                    Text("Menghitung rute…").font(Theme.title(20, relativeTo: .title3))
                    Spacer()
                    Button("Batal") { reset() }.buttonStyle(SecondaryButtonStyle())
                }
                Skeleton(rows: 2)
            }
            .foregroundStyle(Theme.text)
            .padding(16).glassCard().padding(12)
        } else if routeManager.route != nil, let item = routeManager.destination {
            RoutePreviewCard(routes: routeManager.routes, selectedIndex: routeManager.selectedIndex,
                             destination: SavedPlace(item), mode: $mode,
                             book: Binding(get: { book }, set: { book = $0 }),
                             plan: Binding(get: { plan }, set: { plan = $0 }),
                             select: { routeManager.select($0); fitRoute() },
                             refresh: recalculate, practice: {
                                 guard let route = routeManager.route else { return }
                                 practiceMeters = 0
                                 beginNavigation(route)
                             },
                             start: { if let route = routeManager.route { beginNavigation(route) } }, toast: $toast, level: $previewLevel)
        } else if routeManager.destination != nil {
            // Changing the mode here can find a route where the other mode had none.
            HStack(spacing: 12) {
                ModePicker(mode: $mode)
                Button("Coba lagi") { recalculate() }.buttonStyle(PrimaryButtonStyle())
            }
            .padding(16).glassCard().padding(12)
        } else {
            VStack(spacing: 0) {
                HomePanel(book: book, unfinished: unfinished?.place, resume: resumeTrip, discard: { activeData = Data() },
                          open: open, showPlaces: { showingPlaces = true })
                AppTabBar(selected: .map, select: choose)
            }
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
                if placeSearch.results.isEmpty && placeSearch.errorMessage == nil {
                    Skeleton().padding(.vertical, 12)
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
        previewLevel = .medium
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
        previewLevel = .medium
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

    private func openPlanned(_ place: SavedPlace) {
        reset()
        mode = plan.walking ? .walking : .driving
        open(place)
    }

    private func resumeTrip() {
        guard let trip = unfinished else { return }
        mode = trip.walking ? .walking : .driving
        open(trip.place)
    }

    private func usePicked() {
        guard let picked else { return }
        isPicking = false
        self.picked = nil
        let format = FloatingPointFormatStyle<Double>(locale: Locale(identifier: "en_US")).precision(.fractionLength(5))
        open(SavedPlace(name: "Titik \(picked.latitude.formatted(format)), \(picked.longitude.formatted(format))",
                        latitude: picked.latitude, longitude: picked.longitude))
    }

    private var practiceLocation: CLLocation? {
        guard let practiceMeters, let point = navigation.geometry.point(at: practiceMeters) else { return nil }
        return CLLocation(coordinate: navigation.frame.coordinate(point), altitude: 0, horizontalAccuracy: 5,
                          verticalAccuracy: 5, timestamp: Date())
    }

    /// Moves faster than real life so a rehearsal stays short.
    private func advancePractice() {
        guard let meters = practiceMeters, navigation.isActive, navigation.phase != .arrived else { return }
        practiceMeters = min(navigation.total, meters + (mode == .walking ? 15 : 40))
        updateNavigation(practiceLocation)
    }

    private func beginNavigation(_ route: MKRoute) {
        navigationError = nil
        navigationID = UUID()
        lastReroute = .distantPast
        guard navigation.start(route: route) else {
            navigationError = "Geometri petunjuk tidak tersedia untuk navigasi GPS."
            practiceMeters = nil
            return
        }
        if practiceMeters == nil { locationManager.onFix = { [navigation] in navigation.update($0) } }
        tripStart = Date()
        tripEnd = nil
        travelled = 0
        if practiceMeters == nil, let item = routeManager.destination {
            if book.historyEnabled { book.record(SavedPlace(item)) }
            activeData = (try? JSONEncoder().encode(ActiveTrip(place: SavedPlace(item), walking: mode == .walking, started: Date()))) ?? Data()
        }
        cameraPosition = .userLocation(fallback: .automatic)
        updateNavigation(practiceLocation ?? locationManager.location)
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
        guard practiceMeters == nil else {
            tripEnd = tripStart.addingTimeInterval(routeManager.route?.expectedTravelTime ?? 0)
            journalNote = nil
            return
        }
        tripEnd = end
        activeData = Data()
        if gapToDestination <= 60, let item = routeManager.destination {
            var updated = plan
            updated.arrive(at: SavedPlace(item))
            plan = updated
        }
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
        if navigation.isActive && practiceMeters == nil { activeData = Data() }
        locationManager.onFix = nil
        navigation.stop()
        practiceMeters = nil
        fitRoute()
    }

    private func fitRoute() {
        guard let route = routeManager.route else { return }
        let rect = route.polyline.boundingMapRect
        cameraPosition = .rect(rect.insetBy(dx: -0.15 * rect.width, dy: -0.15 * rect.height))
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
