import MapKit
import SwiftUI

/// Sheet over the map with three heights: summary, options, and all instructions.
struct RoutePreviewCard: View {
    enum Level: Int { case small, medium, large }
    let routes: [MKRoute]
    let selectedIndex: Int
    let destination: SavedPlace
    @Binding var mode: TravelMode
    @Binding var book: PlaceBook
    @Binding var plan: TripPlan
    let select: (Int) -> Void
    let refresh: () -> Void
    let practice: () -> Void
    let start: () -> Void
    @Binding var toast: Toast?
    @State private var level = Level.medium
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if routes.indices.contains(selectedIndex) {
            let route = routes[selectedIndex]
            VStack(alignment: .leading, spacing: 14) {
                handle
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
                if level != .small {
                    HStack(spacing: 8) {
                        ModePicker(mode: $mode)
                        Spacer(minLength: 0)
                        saveMenu
                        iconButton("list.bullet", "Petunjuk rute") { change(to: level == .large ? .medium : .large) }
                        iconButton("arrow.clockwise", "Perbarui rute", refresh)
                    }
                }
                if gap > 60 {
                    Text("Rute berhenti sekitar \(TravelFormat.distance(gap)) dari tujuan.")
                        .font(Theme.body(14, relativeTo: .footnote))
                        .foregroundStyle(Theme.yellow)
                }
                if level != .small, routes.count > 1 { alternatives }
                if level == .large { steps(route) }
                Button(mode == .walking ? "Mulai jalan" : "Mulai navigasi", action: start)
                    .buttonStyle(PrimaryButtonStyle())
            }
            .foregroundStyle(Theme.text)
            .padding(.horizontal, 20)
            .padding(.bottom, 20)
            .glassCard()
            .contentShape(RoundedRectangle(cornerRadius: 28))
            .gesture(DragGesture(minimumDistance: 16).onEnded { value in
                guard abs(value.translation.height) > abs(value.translation.width) else { return }
                if value.translation.height < -30 { move(by: 1) } else if value.translation.height > 30 { move(by: -1) }
            })
            .padding(12)
        }
    }

    private var handle: some View {
        Button { level == .large ? change(to: .small) : move(by: 1) } label: {
            Capsule().fill(Theme.text.opacity(0.4)).frame(width: 40, height: 5)
                .frame(maxWidth: .infinity, minHeight: 28)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .padding(.bottom, -10)
        .accessibilityLabel(level == .large ? "Ringkas detail rute" : "Tampilkan lebih banyak detail rute")
    }

    private func move(by offset: Int) {
        if let next = Level(rawValue: level.rawValue + offset) { change(to: next) }
    }

    private func change(to next: Level) {
        withAnimation(reduceMotion ? nil : .snappy(duration: 0.3)) { level = next }
    }

    private func steps(_ route: MKRoute) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Button("Coba simulasi rute ini", systemImage: "play.circle", action: practice)
                .font(Theme.body(15, bold: true))
                .foregroundStyle(Theme.mint)
                .frame(minHeight: 44)
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    ForEach(Array(route.steps.enumerated()), id: \.offset) { _, step in
                        if !step.instructions.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(InstructionText.indonesian(step.instructions)).font(Theme.body())
                                Text([TravelFormat.distance(step.distance), step.notice].compactMap { $0 }.joined(separator: " · "))
                                    .font(Theme.body(13, relativeTo: .footnote)).foregroundStyle(Theme.text.opacity(0.8))
                            }
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(maxHeight: 220)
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
                let old = book, removed = book.contains(destination)
                book.toggleFavorite(destination)
                toast = Toast(text: removed ? "Dihapus dari favorit" : "Ditambahkan ke favorit") { book = old }
            }
            Button("Tambah ke rencana perjalanan") {
                let old = plan
                var updated = plan
                if updated.stops.isEmpty { updated.walking = mode == .walking }
                guard updated.append(destination) else {
                    toast = Toast(text: "Tujuan ini sudah menjadi titik terakhir")
                    return
                }
                plan = updated
                toast = Toast(text: "Ditambahkan ke rencana perjalanan") { plan = old }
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
