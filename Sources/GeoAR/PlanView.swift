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
                    PlanStep(name: stop.name, index: index, count: plan.stops.count, completed: plan.completed) { start(stop) }
                }
                .onDelete { offsets in
                    let old = plan
                    plan.remove(at: offsets)
                    toast = Toast(text: "Titik dihapus dari rencana") { plan = old }
                }
            } header: {
                if !plan.stops.isEmpty { PlanProgress(count: plan.stops.count, completed: plan.completed) }
            } footer: {
                if !plan.stops.isEmpty { Text("Rute tiap titik dihitung dari posisi Anda saat bagian itu dimulai.") }
            }
            if !plan.stops.isEmpty {
                Section {
                    Picker("Moda", selection: $plan.walking) {
                        Text("Mobil").tag(false)
                        Text("Jalan kaki").tag(true)
                    }
                    if plan.next == nil { Button("Ulangi dari awal") { plan.restart() } }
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

/// How far the trip is, one segment per stop.
private struct PlanProgress: View {
    let count: Int
    let completed: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(completed == count ? "Semua tujuan selesai" : "\(completed) dari \(count) tujuan selesai")
                .font(Theme.title(17, relativeTo: .headline))
                .foregroundStyle(Theme.text)
            // Many stops would make segments too narrow to see.
            if count <= 20 {
                HStack(spacing: 4) {
                    ForEach(0..<count, id: \.self) { index in
                        Capsule().fill(index < completed ? Theme.mint : Theme.text.opacity(0.2)).frame(height: 6)
                    }
                }
            } else {
                ProgressView(value: Double(completed), total: Double(count)).tint(Theme.mint)
            }
        }
        .textCase(nil)
        .padding(.bottom, 8)
        .accessibilityElement(children: .combine)
    }
}

/// One stop on the line through the trip: done, next or waiting. The next one has the button for its route.
private struct PlanStep: View {
    let name: String
    let index: Int
    let count: Int
    let completed: Int
    let start: () -> Void

    private var isDone: Bool { index < completed }
    private var isNext: Bool { index == completed }
    private var state: String { isDone ? "Selesai" : isNext ? "Berikutnya" : "Menunggu" }

    var body: some View {
        HStack(spacing: 14) {
            VStack(spacing: 0) {
                line(shown: index > 0, done: index <= completed)
                badge
                line(shown: index < count - 1, done: isDone)
            }
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(name).font(Theme.body(16, bold: isNext)).lineLimit(2)
                    Text(state).font(Theme.body(13, relativeTo: .footnote)).foregroundStyle(isNext ? Theme.mint : .secondary)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Langkah \(index + 1) dari \(count), \(name), \(state)")
                Spacer(minLength: 0)
                if isNext {
                    Button("Buka rute", action: start)
                        .buttonStyle(.borderless)
                        .font(Theme.body(15, bold: true))
                        .foregroundStyle(Theme.onMint)
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .background(Theme.mint, in: Capsule())
                        .fixedSize()
                }
            }
            .padding(.vertical, 12)
        }
        .frame(minHeight: 72)
        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
        .listRowSeparator(.hidden)
    }

    private func line(shown: Bool, done: Bool) -> some View {
        Rectangle()
            .fill(done ? Theme.mint : Theme.text.opacity(0.2))
            .frame(width: 3)
            .frame(maxHeight: .infinity)
            .opacity(shown ? 1 : 0)
    }

    private var badge: some View {
        ZStack {
            Circle().fill(isDone ? Theme.mint : .clear)
            Circle().strokeBorder(isDone || isNext ? Theme.mint : Theme.text.opacity(0.35), lineWidth: 2.5)
            if isDone {
                Image(systemName: "checkmark").font(.system(size: 14, weight: .heavy)).foregroundStyle(Theme.onMint)
            } else {
                Text("\(index + 1)").font(.custom("Quicksand-Bold", fixedSize: 15)).foregroundStyle(isNext ? Theme.mint : Theme.text)
            }
        }
        .frame(width: 34, height: 34)
        .accessibilityHidden(true)
    }
}
