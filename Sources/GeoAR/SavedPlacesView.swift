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
    let select: (SavedPlace) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var toast: Toast?

    var body: some View {
        NavigationStack {
            List {
                Section("Akses cepat") {
                    if let home = book.home {
                        row(home, "Rumah", "house.fill")
                            .swipeActions { Button("Hapus", role: .destructive) { change("Rumah dihapus") { $0.home = nil } } }
                    }
                    if let work = book.work {
                        row(work, "Kantor", "briefcase.fill")
                            .swipeActions { Button("Hapus", role: .destructive) { change("Kantor dihapus") { $0.work = nil } } }
                    }
                    if book.home == nil || book.work == nil {
                        Text("Cari tujuan, lalu ketuk ikon bintang di ringkasan rute untuk mengatur Rumah atau Kantor.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                }
                Section("Favorit") {
                    if book.favorites.isEmpty { Text("Belum ada favorit").foregroundStyle(.secondary) }
                    ForEach(book.favorites) { place in row(place, place.name, "star.fill") }
                        .onDelete { offsets in change("Favorit dihapus") { $0.favorites.remove(atOffsets: offsets) } }
                }
                Section {
                    Toggle("Simpan riwayat tujuan", isOn: $book.historyEnabled)
                    ForEach(book.recent) { place in
                        row(place, place.name, "clock")
                            .swipeActions(edge: .leading) {
                                Button(book.contains(place) ? "Hapus favorit" : "Favorit", systemImage: "star") {
                                    change(book.contains(place) ? "Favorit dihapus" : "Ditambahkan ke favorit") { $0.toggleFavorite(place) }
                                }
                                .tint(Theme.mint)
                            }
                    }
                    .onDelete { offsets in change("Riwayat dihapus") { $0.recent.remove(atOffsets: offsets) } }
                    if !book.recent.isEmpty {
                        Button("Hapus semua riwayat", role: .destructive) { change("Riwayat dihapus") { $0.recent.removeAll() } }
                    }
                } footer: {
                    Text("Hingga 10 tujuan terakhir disimpan di perangkat saat navigasi dimulai. Menonaktifkan riwayat akan menghapus daftar ini.")
                }
            }
            .sheetStyle()
            .toast($toast)
            .navigationTitle("Tujuan saya")
            .toolbar { Button("Tutup") { dismiss() } }
        }
        .tint(Theme.mint)
    }

    private func change(_ text: String, _ edit: (inout PlaceBook) -> Void) {
        let old = book
        edit(&book)
        toast = Toast(text: text) { book = old }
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
