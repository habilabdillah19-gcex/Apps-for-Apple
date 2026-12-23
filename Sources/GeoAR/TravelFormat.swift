import Foundation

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
