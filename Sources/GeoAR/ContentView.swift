import SwiftUI

struct ContentView: View {
    @StateObject private var locationManager = LocationManager()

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
                    Image(systemName: "scope")
                        .font(.title2)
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
            }
            .padding()
        }
        .preferredColorScheme(.dark)
        .onAppear {
            locationManager.requestAccess()
        }
    }
}
