import SwiftUI

/// Color of the AR path. Mint is the default in Map.AR as well.
enum PathColor: String, CaseIterable, Identifiable {
    case mint, magenta, blue
    static let key = "geoar.pathColor"
    var id: String { rawValue }

    var name: String {
        switch self {
        case .mint: "Mint"
        case .magenta: "Magenta"
        case .blue: "Biru"
        }
    }

    var color: Color {
        switch self {
        case .mint: Theme.mint
        case .magenta: Color(red: 1, green: 107 / 255, blue: 157 / 255)
        case .blue: Color(red: 90 / 255, green: 184 / 255, blue: 1)
        }
    }
}

@MainActor
final class Journal: ObservableObject {
    @Published private(set) var summary = JournalSummary()
    @Published private(set) var places: [JournalPlace] = []
    @Published private(set) var weeklyWalk = JournalStore.Target.weeklyWalk.initial
    @Published private(set) var monthlyPlaces = JournalStore.Target.monthlyPlaces.initial
    @Published private(set) var failed = false
    private let store = try? JournalStore.inApplicationSupport()

    init() { reload() }

    /// Text for the arrival card, or nil when the trip could not be saved.
    func record(_ place: SavedPlace, mode: TravelMode, meters: Double, seconds: Double) -> String? {
        var text: String?
        change {
            let number = try $0.record(name: place.name, latitude: place.latitude, longitude: place.longitude,
                                       walking: mode == .walking, meters: meters, seconds: seconds)
            text = number.map { "Tempat ke-\($0) yang ditemukan" } ?? "Anda pernah ke tempat ini"
        }
        return text
    }

    func setTarget(_ target: JournalStore.Target, to value: Double) { change { try $0.setTarget(target, to: value) } }
    func delete(_ place: JournalPlace) { change { try $0.delete(place) } }
    func deleteAll() { change { try $0.deleteAll() } }

    func reload() { change { _ in } }

    private func change(_ action: (JournalStore) throws -> Void) {
        do {
            guard let store else { throw JournalStore.Failure(message: "Journal unavailable") }
            try action(store)
            summary = try store.summary()
            places = try store.places()
            weeklyWalk = try store.target(.weeklyWalk)
            monthlyPlaces = try store.target(.monthlyPlaces)
            failed = false
        } catch { failed = true }
    }
}

struct JournalView: View {
    @ObservedObject var journal: Journal
    let open: (SavedPlace) -> Void
    @AppStorage(PathColor.key) private var pathColor = PathColor.mint
    @State private var confirmingDelete = false
    @State private var editingTargets = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    MapButton(symbol: "chevron.left", label: "Kembali ke peta") { dismiss() }
                    Text("Jurnal perjalanan")
                        .font(Theme.title(26, relativeTo: .title))
                        .accessibilityAddTraits(.isHeader)
                }
                if journal.failed {
                    Text("Jurnal tidak dapat dibuka atau disimpan.")
                        .font(Theme.body()).foregroundStyle(Theme.danger)
                }
                totals
                targets
                places
                colors
                if !journal.places.isEmpty {
                    Button("Hapus semua isi jurnal") { confirmingDelete = true }
                        .buttonStyle(SecondaryButtonStyle(color: Theme.danger))
                        .frame(maxWidth: .infinity)
                }
                Text("Jurnal hanya disimpan di iPhone ini.")
                    .font(Theme.body(13, relativeTo: .footnote))
                    .frame(maxWidth: .infinity)
            }
            .padding(12)
        }
        .foregroundStyle(Theme.text)
        .background(Theme.navy)
        .preferredColorScheme(.dark)
        .onAppear { journal.reload() }
        .confirmationDialog("Hapus semua tempat dan perjalanan?", isPresented: $confirmingDelete, titleVisibility: .visible) {
            Button("Hapus", role: .destructive) { journal.deleteAll() }
            Button("Batal", role: .cancel) {}
        }
    }

    private var totals: some View {
        HStack(alignment: .top, spacing: 12) {
            figure(TravelFormat.distance(journal.summary.walkedMeters), "jalan kaki")
            figure("\(journal.summary.places)", "tempat")
            figure("\(journal.summary.trips)", "perjalanan")
        }
        .card()
    }

    private func figure(_ value: String, _ caption: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value).font(Theme.title(23)).lineLimit(1).minimumScaleFactor(0.6)
            Text(caption).font(Theme.body(13, relativeTo: .footnote))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    private var targets: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                heading("Target pribadi")
                Spacer()
                Button(editingTargets ? "Selesai" : "Ubah") { editingTargets.toggle() }
                    .font(Theme.body(15, bold: true, relativeTo: .subheadline))
                    .foregroundStyle(Theme.mint)
                    .frame(minHeight: 44)
            }
            goal("Jalan kaki minggu ini", journal.summary.walkedThisWeek / 1000, journal.weeklyWalk / 1000, unit: " km")
            if editingTargets {
                Stepper("Target jalan kaki per minggu", value: Binding(
                    get: { journal.weeklyWalk / 1000 }, set: { journal.setTarget(.weeklyWalk, to: $0 * 1000) }), in: 1...100)
            }
            goal("Tempat baru bulan ini", Double(journal.summary.newPlacesThisMonth), journal.monthlyPlaces, unit: "")
            if editingTargets {
                Stepper("Target tempat baru per bulan", value: Binding(
                    get: { journal.monthlyPlaces }, set: { journal.setTarget(.monthlyPlaces, to: $0) }), in: 1...50)
            }
        }
        .font(Theme.body())
        .card()
    }

    private func goal(_ title: String, _ value: Double, _ target: Double, unit: String) -> some View {
        let style = FloatingPointFormatStyle<Double>(locale: Locale(identifier: "id_ID")).precision(.fractionLength(0...1))
        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Text(title)
                Spacer()
                Text("\(value.formatted(style)) / \(target.formatted(style))\(unit)")
                    .font(Theme.body(15, bold: true))
            }
            ProgressView(value: min(1, value / max(target, 0.1))).tint(Theme.mint)
        }
        .accessibilityElement(children: .combine)
    }

    private var places: some View {
        VStack(alignment: .leading, spacing: 14) {
            heading("Tempat ditemukan")
            if journal.places.isEmpty {
                Text("Tempat muncul di sini setelah Anda tiba di tujuan.").font(Theme.body())
            }
            ForEach(journal.places) { place in
                Menu {
                    Button("Rute ke sini", systemImage: "arrow.triangle.turn.up.right.diamond") {
                        dismiss()
                        open(SavedPlace(name: place.name, latitude: place.latitude, longitude: place.longitude))
                    }
                    Button("Hapus dari jurnal", systemImage: "trash", role: .destructive) { journal.delete(place) }
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "mappin.and.ellipse")
                            .foregroundStyle(Theme.mint)
                            .frame(width: 44, height: 44)
                            .background(Theme.mint.opacity(0.16), in: Circle())
                        VStack(alignment: .leading, spacing: 2) {
                            Text(place.name).font(Theme.body(15, bold: true))
                            Text(detail(place)).font(Theme.body(13, relativeTo: .footnote))
                        }
                        .multilineTextAlignment(.leading)
                        Spacer(minLength: 0)
                    }
                    .foregroundStyle(Theme.text)
                    .contentShape(Rectangle())
                }
            }
        }
        .card()
    }

    private func detail(_ place: JournalPlace) -> String {
        let date = place.firstVisit.formatted(.dateTime.day().month(.wide).year().locale(Locale(identifier: "id_ID")))
        return place.visits > 1 ? "\(date) · \(place.visits) kunjungan" : date
    }

    private var colors: some View {
        VStack(alignment: .leading, spacing: 14) {
            heading("Warna jalur AR")
            HStack {
                ForEach(PathColor.allCases) { option in
                    let selected = option == pathColor
                    Button { pathColor = option } label: {
                        VStack(spacing: 6) {
                            Circle().fill(option.color).frame(width: 40, height: 40)
                                .overlay {
                                    if selected {
                                        Image(systemName: "checkmark").font(.system(size: 18, weight: .bold))
                                            .foregroundStyle(Theme.navy)
                                    }
                                }
                                .padding(5)
                                .overlay(Circle().strokeBorder(option.color, lineWidth: selected ? 3 : 0))
                            Text(option.name).font(Theme.body(13, relativeTo: .footnote))
                        }
                        .frame(maxWidth: .infinity)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
        }
        .card()
    }

    private func heading(_ text: String) -> some View {
        Text(text).font(Theme.title(19, relativeTo: .title3)).accessibilityAddTraits(.isHeader)
    }
}

private extension View {
    func card() -> some View {
        frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 20)
            .padding(.vertical, 18)
            .glassCard()
    }
}
