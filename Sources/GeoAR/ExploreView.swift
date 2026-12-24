import MapKit
import RealityKit
import SwiftUI

/// Local plane in meters, x east and y south, for distances of a few kilometers.
struct LocalFrame {
    let origin: MKMapPoint
    let scale: Double

    init(_ origin: MKMapPoint) {
        self.origin = origin
        scale = MKMetersPerMapPointAtLatitude(origin.coordinate.latitude)
    }

    func point(_ point: MKMapPoint) -> RoutePoint {
        RoutePoint(x: (point.x - origin.x) * scale, y: (point.y - origin.y) * scale)
    }

    func coordinate(_ point: RoutePoint) -> CLLocationCoordinate2D {
        MKMapPoint(x: origin.x + point.x / scale, y: origin.y + point.y / scale).coordinate
    }
}

enum PlaceCategory: String, CaseIterable, Identifiable {
    case all = "Semua", landmark = "Landmark", food = "Kuliner", transport = "Transportasi"
    case facility = "Fasilitas", other = "Lainnya"
    var id: String { rawValue }

    var symbol: String {
        switch self {
        case .landmark: "building.columns.fill"
        case .food: "fork.knife"
        case .transport: "bus.fill"
        case .facility: "cross.case.fill"
        case .all, .other: "mappin"
        }
    }

    init(_ category: MKPointOfInterestCategory?) {
        switch category {
        case .park?, .museum?, .nationalPark?, .zoo?, .aquarium?, .beach?, .amusementPark?, .stadium?, .theater?: self = .landmark
        case .restaurant?, .cafe?, .bakery?, .brewery?, .foodMarket?, .winery?: self = .food
        case .publicTransport?, .airport?, .parking?, .gasStation?, .evCharger?, .carRental?, .marina?: self = .transport
        case .hospital?, .pharmacy?, .school?, .university?, .bank?, .atm?, .library?, .police?, .postOffice?,
             .fireStation?, .restroom?, .store?, .hotel?: self = .facility
        default: self = .other
        }
    }
}

struct NearbyPlace: Identifiable, Equatable {
    let place: SavedPlace
    let category: PlaceCategory
    /// Places in one building can share their coordinates, so the name belongs to it.
    var id: String { Self.id(place) }

    static func id(_ place: SavedPlace) -> String { "\(place.name) \(place.id)" }
}

/// Map places around the user. They come from Apple's map data, not from the camera.
@MainActor
final class NearbyPlaces: ObservableObject {
    @Published private(set) var places: [NearbyPlace] = []
    @Published private(set) var message: String?
    private var last: (location: CLLocation, time: Date)?
    private var search: MKLocalSearch?

    func refresh(_ location: CLLocation?) {
        guard let location, location.horizontalAccuracy >= 0, location.horizontalAccuracy <= 80 else { return }
        if let last, last.location.distance(from: location) < 40 || Date().timeIntervalSince(last.time) < 20 { return }
        last = (location, Date())
        search?.cancel()
        let search = MKLocalSearch(request: MKLocalPointsOfInterestRequest(center: location.coordinate, radius: 150))
        self.search = search
        Task {
            do {
                let items = try await search.start().mapItems
                var result: [NearbyPlace] = []
                for item in items.sorted(by: { distance($0, location) < distance($1, location) }) {
                    guard let name = item.name, !name.isEmpty,
                          !result.contains(where: { $0.place.name == name }) else { continue }
                    result.append(NearbyPlace(place: SavedPlace(item), category: PlaceCategory(item.pointOfInterestCategory)))
                }
                places = Array(result.prefix(12))
                message = places.isEmpty ? "Belum ada tempat di peta sekitar sini." : nil
            } catch {
                guard self.search === search else { return }
                message = "Tempat sekitar belum dapat dimuat. Periksa internet."
            }
        }
    }

    private func distance(_ item: MKMapItem, _ location: CLLocation) -> Double {
        location.distance(from: CLLocation(latitude: item.placemark.coordinate.latitude, longitude: item.placemark.coordinate.longitude))
    }
}

/// Camera view without a route: nearby map places float in their direction.
struct ExploreView: View {
    @ObservedObject var locationManager: LocationManager
    let headingAccuracy: Double?
    let close: () -> Void
    let open: (SavedPlace) -> Void
    @StateObject private var controller = ARRouteController(color: UIColor(Theme.arMint))
    @StateObject private var nearby = NearbyPlaces()
    @State private var frame: LocalFrame?
    @State private var frameID = UUID()
    @State private var category = PlaceCategory.all
    @State private var selected: ARLabel?
    @Environment(\.verticalSizeClass) private var height

    var body: some View {
        ZStack {
            ARContainer(controller: controller, trip: trip).ignoresSafeArea()
            ARFades()
            if controller.mode == .full { ARLabels(controller: controller) { selected = $0 }.ignoresSafeArea() }
            VStack(spacing: 0) {
                header
                Spacer(minLength: 0)
                // Reaches the edges of the screen, so the next place looks cut off and invites a swipe.
                if height != .compact { places.padding(.horizontal, -16) }
                footer.padding(.top, 8)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .foregroundStyle(.white)
            .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        }
        .background(Theme.navy)
        .preferredColorScheme(.dark)
        .onAppear { controller.start(); update(locationManager.location) }
        .onDisappear { controller.stop() }
        .onReceive(locationManager.$location) { update($0) }
        .confirmationDialog(selected?.name ?? "", isPresented: Binding(
            get: { selected != nil }, set: { if !$0 { selected = nil } }), titleVisibility: .visible, presenting: selected) { label in
            Button("Jadikan tujuan") {
                if let place = nearby.places.first(where: { $0.id == label.id })?.place { open(place) }
            }
            Button("Tutup", role: .cancel) {}
        } message: { label in
            Text("Sekitar \(TravelFormat.distance(label.meters)) garis lurus dari Anda.")
        }
    }

    private var header: some View {
        VStack(spacing: 6) {
            if let heading = controller.heading {
                CompassTape(heading: heading, color: controller.mode == .full ? Theme.arMint : Theme.yellow)
            }
            Text("Jelajah AR").font(Theme.title(22)).accessibilityAddTraits(.isHeader)
            Text(nearby.message ?? hint).font(Theme.body(14, bold: true, relativeTo: .footnote))
            if controller.mode != .full {
                Text(reason).font(Theme.body(15, bold: true)).foregroundStyle(Theme.yellow)
            }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .overStreet()
    }

    @ViewBuilder private var places: some View {
        if !carousel.isEmpty { PlaceCarousel(items: carousel, heading: controller.heading, open: open) }
    }

    private var caution: some View {
        Text("Posisi tempat berasal dari peta dan hanya perkiraan. Perhatikan sekitar.")
            .font(Theme.body(12, bold: true, relativeTo: .caption))
            .overStreet()
    }

    private var footer: some View {
        HStack(alignment: .bottom, spacing: 16) {
            // A phone on its side has no height for a second row.
            if height == .compact {
                VStack(alignment: .leading, spacing: 4) {
                    places
                    caution
                }
            } else {
                caution
            }
            Spacer(minLength: 0)
            Menu {
                Picker("Kategori", selection: $category) {
                    ForEach(PlaceCategory.allCases) { Text($0.rawValue).tag($0) }
                }
            } label: { AROrb(symbol: "line.3.horizontal.decrease", title: category.rawValue) }
                .accessibilityLabel("Filter tempat, \(category.rawValue)")
            Button(action: close) { AROrb(symbol: "xmark", title: "Tutup") }
                .buttonStyle(.plain)
                .accessibilityLabel("Tutup Jelajah AR")
        }
    }

    private var carousel: [PlaceCarousel.Item] {
        guard let location = locationManager.location else { return [] }
        let user = MKMapPoint(location.coordinate)
        return shown.map { item in
            let point = MKMapPoint(CLLocationCoordinate2D(latitude: item.place.latitude, longitude: item.place.longitude))
            let bearing = ARGuide.bearing(RoutePoint(x: user.x, y: user.y), RoutePoint(x: point.x, y: point.y))
            return .init(place: item, meters: user.distance(to: point), bearing: bearing)
        }
    }

    private var shown: [NearbyPlace] { nearby.places.filter { category == .all || $0.category == category } }

    /// Says that there are places when none is in the camera's direction.
    private var hint: String {
        let count = shown.count
        if nearby.places.isEmpty { return "Mencari tempat di sekitar Anda…" }
        if count == 0 { return "Tidak ada \(category.rawValue.lowercased()) di sekitar sini." }
        guard controller.mode == .full, controller.labels.isEmpty else { return "\(count) tempat di sekitar Anda" }
        return "\(count) tempat di sekitar. Putar badan perlahan."
    }

    private var reason: String {
        if case .unavailable(let text) = controller.mode { return text.replacingOccurrences(of: " Gunakan peta.", with: "") }
        return "Lokasi atau kompas belum cukup akurat untuk menampilkan tempat."
    }

    private func update(_ location: CLLocation?) {
        guard let location else { return }
        if frame == nil { frame = LocalFrame(MKMapPoint(location.coordinate)) }
        nearby.refresh(location)
    }

    private var trip: ARTrip {
        let location = locationManager.location
        return ARTrip(routeID: frameID, route: RouteProgress(segments: []), progress: nil,
                      position: location.flatMap { fix in frame.map { $0.point(MKMapPoint(fix.coordinate)) } },
                      fixTime: location?.timestamp, accuracy: location?.horizontalAccuracy,
                      headingAccuracy: headingAccuracy, nextTurn: nil, destination: RoutePoint(x: 0, y: 0),
                      guiding: false, arrived: false, walking: false, reduceMotion: true, exploring: true,
                      places: shown.compactMap { item in
                          frame.map { ARPlace(item.place, $0) }
                      })
    }
}

/// The nearest places side by side, without cards. A swipe moves on by one place, and a tap makes it the destination.
struct PlaceCarousel: View {
    struct Item: Identifiable {
        let place: NearbyPlace
        let meters: Double
        /// Degrees clockwise from north.
        let bearing: Double
        var id: String { place.id }
    }

    let items: [Item]
    let heading: Int?
    let open: (SavedPlace) -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .top, spacing: 8) {
                ForEach(items) { item in
                    Button { open(item.place.place) } label: { label(item) }
                        .buttonStyle(.plain)
                        .accessibilityLabel(description(item))
                        .accessibilityHint("Jadikan tujuan")
                        .scrollTransition { content, phase in
                            content.scaleEffect(reduceMotion || phase.isIdentity ? 1 : 0.86).opacity(phase.isIdentity ? 1 : 0.5)
                        }
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.viewAligned)
        .contentMargins(.horizontal, 16, for: .scrollContent)
        .frame(height: 118)
    }

    private func label(_ item: Item) -> some View {
        VStack(spacing: 4) {
            Image(systemName: item.place.category.symbol)
                .font(.system(size: 20, weight: .bold))
                .frame(width: 52, height: 52)
                .background(Theme.ink.opacity(0.5), in: Circle())
                .overlay(Circle().strokeBorder(Theme.arMint.opacity(0.7), lineWidth: 2.4))
            Text(item.place.place.name)
                .font(Theme.body(13, bold: true, relativeTo: .footnote))
                .lineLimit(1)
            HStack(spacing: 4) {
                if let turn = turn(item) {
                    Image(systemName: "arrow.up").font(.system(size: 12, weight: .heavy)).rotationEffect(.degrees(turn))
                }
                Text(TravelFormat.distance(item.meters)).font(Theme.title(15, relativeTo: .footnote))
            }
            .foregroundStyle(Theme.arMint)
        }
        .foregroundStyle(.white)
        .frame(width: 112)
        .overStreet()
        .contentShape(Rectangle())
    }

    /// Degrees from the camera to the place, positive to the right.
    private func turn(_ item: Item) -> Double? { heading.map { ARGuide.wrap(item.bearing - Double($0)) } }

    private func description(_ item: Item) -> String {
        let side = turn(item).map { abs($0) < 20 ? ", di depan" : abs($0) > 150 ? ", di belakang" : $0 < 0 ? ", di kiri" : ", di kanan" } ?? ""
        return "\(item.place.place.name), jarak \(TravelFormat.distance(item.meters))\(side)"
    }
}

/// Place names projected from the 3D scene onto the screen.
struct ARLabels: View {
    @ObservedObject var controller: ARRouteController
    var select: ((ARLabel) -> Void)?

    var body: some View {
        ZStack {
            ForEach(controller.labels) { label in
                Button { select?(label) } label: {
                    VStack(spacing: 0) {
                        Text(label.name)
                            .font(Theme.title(label.isDestination ? 18 : 15, relativeTo: .subheadline))
                            .lineLimit(1)
                        Text(TravelFormat.distance(label.meters) + (label.isFar ? " garis lurus" : "")).font(Theme.body(13, bold: true, relativeTo: .caption))
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .frame(minHeight: 44)
                    .frame(maxWidth: 200)
                    .fixedSize()
                    .overStreet()
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityRemoveTraits(select == nil ? .isButton : [])
                .position(x: label.x, y: label.y)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
