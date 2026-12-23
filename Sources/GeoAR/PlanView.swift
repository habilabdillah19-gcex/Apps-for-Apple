import SwiftUI
import UniformTypeIdentifiers

/// Edits the multi-stop plan and starts its next leg.
struct PlanView: View {
    @Binding var plan: TripPlan
    let start: (SavedPlace) -> Void
    @State private var importing = false
    @State private var importFailed = false
    @State private var toast: Toast?

    var body: some View {
        List {
            Section {
                if plan.stops.isEmpty {
                    Text("Cari tujuan, lalu ketuk ikon bintang di ringkasan rute dan pilih “Tambah ke rencana perjalanan”.")
                        .foregroundStyle(.secondary)
                }
                ForEach(Array(plan.stops.enumerated()), id: \.offset) { index, stop in
                    HStack(spacing: 12) {
                        Image(systemName: index < plan.completed ? "checkmark.circle.fill" : "\(min(index + 1, 50)).circle")
                            .foregroundStyle(index == plan.completed ? Theme.mint : Theme.text)
                        VStack(alignment: .leading) {
                            Text(stop.name)
                            Text(index < plan.completed ? "Selesai" : index == plan.completed ? "Berikutnya" : "Menunggu")
                                .font(Theme.body(13, relativeTo: .footnote)).foregroundStyle(.secondary)
                        }
                    }
                    .accessibilityElement(children: .combine)
                }
                .onDelete { offsets in
                    let old = plan
                    plan.remove(at: offsets)
                    toast = Toast(text: "Titik dihapus dari rencana") { plan = old }
                }
            } footer: {
                if !plan.stops.isEmpty { Text("Rute tiap titik dihitung dari posisi Anda saat bagian itu dimulai.") }
            }
            if !plan.stops.isEmpty {
                Section {
                    Picker("Moda", selection: $plan.walking) {
                        Text("Mobil").tag(false)
                        Text("Jalan kaki").tag(true)
                    }
                    if let next = plan.next {
                        Button("Rute ke \(next.name)") { start(next) }
                    } else {
                        Button("Ulangi dari awal") { plan.restart() }
                    }
                }
            }
            Section {
                Button("Impor rencana") { importing = true }
                if !plan.stops.isEmpty, let file = exportFile {
                    ShareLink("Ekspor rencana", item: file)
                    Button("Hapus rencana", role: .destructive) {
                        let old = plan
                        plan.clear()
                        toast = Toast(text: "Rencana dihapus") { plan = old }
                    }
                }
            } footer: {
                Text("File rencana bisa dipakai bersama Map.AR di Android.")
            }
        }
        .sheetStyle()
        .toast($toast)
        .navigationTitle("Rencana perjalanan")
        .fileImporter(isPresented: $importing, allowedContentTypes: [.json]) { result in
            guard case .success(let url) = result else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            if let data = try? Data(contentsOf: url), let imported = try? TripPlan(imported: data) {
                plan = imported
            } else { importFailed = true }
        }
        .alert("File ini bukan rencana perjalanan yang valid.", isPresented: $importFailed) { Button("Tutup") {} }
    }

    private var exportFile: URL? {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("MapAR-journey.json")
        guard let data = try? plan.exported(), (try? data.write(to: url, options: .atomic)) != nil else { return nil }
        return url
    }
}
