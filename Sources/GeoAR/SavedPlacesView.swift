import SwiftUI
import MapKit

extension SavedPlace {
    init(_ item: MKMapItem) {
        let point = item.placemark.coordinate
        self.init(name: item.name ?? "Tujuan", latitude: point.latitude, longitude: point.longitude)
    }

    var mapItem: MKMapItem {
        let point = CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
        let item = MKMapItem(placemark: MKPlacemark(coordinate: point))
        item.name = name
        return item
    }
}

struct SavedPlacesView: View {
    @Binding var book: PlaceBook
    @Binding var plan: TripPlan
    let startPlan: (SavedPlace) -> Void
    let select: (SavedPlace) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section("Akses cepat") {
                    if let home = book.home {
                        row(home, "Rumah", "house.fill")
                            .swipeActions { Button("Hapus", role: .destructive) { book.home = nil } }
                    }
                    if let work = book.work {
                        row(work, "Kantor", "briefcase.fill")
                            .swipeActions { Button("Hapus", role: .destructive) { book.work = nil } }
                    }
                    if book.home == nil || book.work == nil {
                        Text("Cari tujuan, lalu ketuk ikon bintang di ringkasan rute untuk mengatur Rumah atau Kantor.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                }
                Section {
                    NavigationLink {
                        PlanView(plan: $plan, start: startPlan)
                    } label: {
                        Label(plan.stops.isEmpty ? "Rencana perjalanan"
                              : "Rencana perjalanan · \(plan.completed) dari \(plan.stops.count) selesai", systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                    }
                }
                Section("Favorit") {
                    if book.favorites.isEmpty { Text("Belum ada favorit").foregroundStyle(.secondary) }
                    ForEach(book.favorites) { place in row(place, place.name, "star.fill") }
                        .onDelete { book.favorites.remove(atOffsets: $0) }
                }
                Section {
                    Toggle("Simpan riwayat tujuan", isOn: $book.historyEnabled)
                    ForEach(book.recent) { place in row(place, place.name, "clock") }
                        .onDelete { book.recent.remove(atOffsets: $0) }
                    if !book.recent.isEmpty {
                        Button("Hapus semua riwayat", role: .destructive) { book.recent.removeAll() }
                    }
                } footer: {
                    Text("Hingga 10 tujuan terakhir disimpan di perangkat saat navigasi dimulai. Menonaktifkan riwayat akan menghapus daftar ini.")
                }
            }
            .sheetStyle()
            .navigationTitle("Tujuan saya")
            .toolbar { Button("Tutup") { dismiss() } }
        }
        .tint(Theme.mint)
    }

    private func row(_ place: SavedPlace, _ title: String, _ symbol: String) -> some View {
        Button {
            select(place)
        } label: {
            Label {
                VStack(alignment: .leading) {
                    Text(title)
                    if title != place.name { Text(place.name).font(.subheadline) }
                    Text(String(format: "%.5f, %.5f", place.latitude, place.longitude))
                        .font(.caption).foregroundStyle(.secondary)
                }
            } icon: { Image(systemName: symbol) }
        }
    }
}
