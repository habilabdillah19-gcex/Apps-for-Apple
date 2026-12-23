import MapKit
import SwiftUI

enum TravelFormat {
    static func distance(_ meters: Double) -> String {
        meters < 1000 ? "\(Int(meters.rounded())) m" : String(format: "%.1f km", locale: Locale(identifier: "id_ID"), meters / 1000)
    }
    /// Rounded for speech, such as "80 meter" or "1,2 kilometer".
    static func spoken(_ meters: Double) -> String {
        meters < 1000 ? "\(Int((meters / 10).rounded()) * 10) meter"
            : String(format: "%.1f kilometer", locale: Locale(identifier: "id_ID"), meters / 1000)
    }
    static func duration(_ seconds: Double) -> String {
        let minutes = max(1, Int(ceil(seconds / 60)))
        return minutes >= 60 ? "\(minutes / 60) jam \(minutes % 60) menit" : "\(minutes) menit"
    }
}

struct RouteStepsView: View {
    let route: MKRoute
    let destination: String
    let practice: () -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section(destination) {
                    Text("\(TravelFormat.distance(route.distance)) · \(TravelFormat.duration(route.expectedTravelTime))")
                    Text("Pratinjau perjalanan, bukan panduan GPS langsung. Tinjau sebelum berangkat.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Button("Coba simulasi rute ini", systemImage: "play.circle", action: practice)
                }
                Section("Petunjuk dari penyedia peta") {
                    ForEach(Array(route.steps.enumerated()), id: \.offset) { _, step in
                        if !step.instructions.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            VStack(alignment: .leading, spacing: 6) {
                                Text(InstructionText.indonesian(step.instructions))
                                Text(TravelFormat.distance(step.distance)).font(.caption).foregroundStyle(.secondary)
                                if let notice = step.notice, !notice.isEmpty {
                                    Text(notice).font(.caption).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
            .sheetStyle()
            .navigationTitle("Petunjuk rute")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Selesai") { dismiss() }
                }
            }
        }
        .tint(Theme.mint)
    }
}
