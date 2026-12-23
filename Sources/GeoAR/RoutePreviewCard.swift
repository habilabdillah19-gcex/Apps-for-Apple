import MapKit
import SwiftUI

struct RoutePreviewCard: View {
    let routes: [MKRoute]
    let selectedIndex: Int
    let destination: SavedPlace
    @Binding var mode: TravelMode
    @Binding var book: PlaceBook
    @Binding var plan: TripPlan
    let select: (Int) -> Void
    let refresh: () -> Void
    let showSteps: () -> Void
    let start: () -> Void

    var body: some View {
        if routes.indices.contains(selectedIndex) {
            let route = routes[selectedIndex]
            VStack(alignment: .leading, spacing: 14) {
                HStack(alignment: .top, spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(destination.name)
                            .font(Theme.title(24))
                            .lineLimit(2)
                            .minimumScaleFactor(0.75)
                            .accessibilityAddTraits(.isHeader)
                        Text("\(TravelFormat.duration(route.expectedTravelTime)) \(mode == .walking ? "jalan kaki" : "naik mobil")")
                            .font(Theme.body())
                    }
                    Spacer(minLength: 0)
                    Text(TravelFormat.distance(route.distance))
                        .font(Theme.title(24))
                        .foregroundStyle(Theme.mint)
                        .fixedSize()
                }
                HStack(spacing: 8) {
                    ModePicker(mode: $mode)
                    Spacer(minLength: 0)
                    saveMenu
                    iconButton("list.bullet", "Petunjuk rute", showSteps)
                    iconButton("arrow.clockwise", "Perbarui rute", refresh)
                }
                if gap > 60 {
                    Text("Rute berhenti sekitar \(TravelFormat.distance(gap)) dari tujuan.")
                        .font(Theme.body(14, relativeTo: .footnote))
                        .foregroundStyle(Theme.yellow)
                }
                if routes.count > 1 { alternatives }
                Button(mode == .walking ? "Mulai jalan" : "Mulai navigasi", action: start)
                    .buttonStyle(PrimaryButtonStyle())
            }
            .foregroundStyle(Theme.text)
            .padding(20)
            .glassCard()
            .padding(12)
        }
    }

    /// Meters between the end of the route and the destination itself.
    private var gap: Double {
        let line = routes[selectedIndex].polyline
        guard line.pointCount > 0 else { return 0 }
        let end = MKMapPoint(CLLocationCoordinate2D(latitude: destination.latitude, longitude: destination.longitude))
        return line.points()[line.pointCount - 1].distance(to: end)
    }

    private var alternatives: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(routes.indices, id: \.self) { index in
                    let time = TravelFormat.duration(routes[index].expectedTravelTime)
                    let selected = index == selectedIndex
                    Button { select(index) } label: {
                        Text(time)
                            .font(Theme.body(14, bold: selected, relativeTo: .subheadline))
                            .foregroundStyle(selected ? Theme.mint : Theme.text)
                            .padding(.horizontal, 16)
                            .frame(minHeight: 44)
                            .background(selected ? Theme.mint.opacity(0.16) : Theme.text.opacity(0.1), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Rute \(index + 1), \(time)")
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
        }
    }

    private var saveMenu: some View {
        Menu {
            Button(book.contains(destination) ? "Hapus dari favorit" : "Tambah ke favorit") {
                book.toggleFavorite(destination)
            }
            Button("Tambah ke rencana perjalanan") {
                if plan.stops.isEmpty { plan.walking = mode == .walking }
                plan.append(destination)
            }
            Button(book.home == nil ? "Jadikan Rumah" : "Ganti lokasi Rumah") { book.home = destination }
            Button(book.work == nil ? "Jadikan Kantor" : "Ganti lokasi Kantor") { book.work = destination }
        } label: {
            icon(book.contains(destination) ? "star.fill" : "star")
        }
        .accessibilityLabel("Kelola tujuan")
    }

    private func icon(_ symbol: String) -> some View {
        Image(systemName: symbol)
            .font(.system(size: 17, weight: .medium))
            .foregroundStyle(Theme.text)
            .frame(width: 44, height: 44)
            .background(Theme.text.opacity(0.12), in: Circle())
    }

    private func iconButton(_ symbol: String, _ label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) { icon(symbol) }
            .buttonStyle(.plain)
            .accessibilityLabel(label)
    }
}

struct ModePicker: View {
    @Binding var mode: TravelMode

    var body: some View {
        HStack(spacing: 4) {
            ForEach(TravelMode.allCases) { value in
                let selected = value == mode
                Button { mode = value } label: {
                    Image(systemName: value.icon)
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(selected ? Theme.onMint : Theme.text)
                        .frame(width: 56, height: 44)
                        .background(selected ? Theme.mint : .clear, in: Capsule())
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(value.rawValue)
                .accessibilityAddTraits(selected ? .isSelected : [])
            }
        }
        .background(Theme.text.opacity(0.12), in: Capsule())
    }
}
