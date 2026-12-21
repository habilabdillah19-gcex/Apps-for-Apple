import SwiftUI

struct ContentView: View {
    @StateObject private var locationManager = LocationManager()
    @AppStorage("utmZone") private var utmZone = 0
    @AppStorage("utmHemisphere") private var utmHemisphere = "S"
    @State private var showingCoordinateSettings = false

    private var utmSummary: String {
        guard (1...60).contains(utmZone) else { return "Zona UTM belum dipilih" }
        return "UTM Zona \(utmZone)\(utmHemisphere) · WGS 84"
    }

    var body: some View {
        ZStack(alignment: .top) {
            ARSceneView()
                .ignoresSafeArea()

            VStack(spacing: 12) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("GeoAR")
                            .font(.title2.bold())
                        Text("Geospatial Augmented Reality")
                            .font(.caption)
                    }
                    Spacer()
                    Button {
                        showingCoordinateSettings = true
                    } label: {
                        Image(systemName: "slider.horizontal.3")
                            .font(.title2)
                    }
                    .accessibilityLabel("Pengaturan sistem koordinat")
                }
                .padding()
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))

                HStack(spacing: 8) {
                    Image(systemName: locationManager.location == nil ? "location.slash" : "location.fill")
                    VStack(alignment: .leading, spacing: 3) {
                        Text(locationManager.statusText)
                            .font(.subheadline.weight(.semibold))
                        if let coordinate = locationManager.location?.coordinate {
                            Text(String(format: "%.6f, %.6f", coordinate.latitude, coordinate.longitude))
                                .font(.caption.monospacedDigit())
                        } else {
                            Text("Menunggu izin dan sinyal lokasi")
                                .font(.caption)
                        }
                    }
                    Spacer()
                    if let accuracy = locationManager.location?.horizontalAccuracy, accuracy >= 0 {
                        Text("±\(Int(accuracy)) m")
                            .font(.caption.monospacedDigit())
                    }
                }
                .padding()
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))

                HStack {
                    Image(systemName: "globe.americas")
                    Text(utmSummary)
                        .font(.caption.weight(.medium))
                    Spacer()
                    if utmZone == 0 {
                        Text("Atur")
                            .font(.caption.bold())
                    }
                }
                .padding()
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))
                .contentShape(Rectangle())
                .onTapGesture { showingCoordinateSettings = true }
            }
            .padding()
        }
        .sheet(isPresented: $showingCoordinateSettings) {
            CoordinateSettingsView(zone: $utmZone, hemisphere: $utmHemisphere)
        }
        .preferredColorScheme(.dark)
        .onAppear {
            locationManager.requestAccess()
        }
    }
}

private struct CoordinateSettingsView: View {
    @Binding var zone: Int
    @Binding var hemisphere: String
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                Section("Sistem koordinat proyek") {
                    Picker("Zona UTM", selection: $zone) {
                        Text("Belum dipilih").tag(0)
                        ForEach(1...60, id: \.self) { value in
                            Text("Zona \(value)").tag(value)
                        }
                    }

                    Picker("Belahan bumi", selection: $hemisphere) {
                        Text("Utara (N)").tag("N")
                        Text("Selatan (S)").tag("S")
                    }

                    LabeledContent("Datum", value: "WGS 84")
                }

                Section {
                    Text("Pilih zona sesuai informasi pada gambar desain atau data survey. Jangan menentukan zona hanya berdasarkan perkiraan lokasi. Pengaturan ini disimpan di perangkat.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Pengaturan UTM")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Selesai") { dismiss() }
                }
            }
        }
    }
}
