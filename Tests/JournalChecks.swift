import Foundation

@main
struct JournalChecks {
    static func check(_ condition: @autoclosure () throws -> Bool) throws {
        let passed = try condition()
        precondition(passed)
    }

    static func main() throws {
        let path = NSTemporaryDirectory() + "journal-\(UUID().uuidString).sqlite"
        defer { try? FileManager.default.removeItem(atPath: path) }
        let now = ISO8601DateFormatter().date(from: "2026-12-23T05:00:00Z")!
        let day = 86_400.0
        do {
            let store = try JournalStore(path: path)
            try check(try store.summary(now: now) == JournalSummary())
            let first = try store.record(name: "Tugu 'Kujang'", latitude: -6.6012, longitude: 106.8050, walking: true,
                                         meters: 1200, seconds: 1000, at: now.addingTimeInterval(-40 * day))
            precondition(first == 1)
            // About 20 m away: the same place.
            let again = try store.record(name: "Tugu", latitude: -6.6012, longitude: 106.8052, walking: true,
                                         meters: 800, seconds: 700, at: now)
            precondition(again == nil)
            let drive = try store.record(name: "Stasiun", latitude: -6.5956, longitude: 106.7904, walking: false,
                                         meters: 3000, seconds: 600, at: now)
            precondition(drive == 2)
            try store.setTarget(.weeklyWalk, to: 7000)
        }
        // Everything survives reopening the file.
        let store = try JournalStore(path: path)
        let summary = try store.summary(now: now)
        precondition(summary == JournalSummary(walkedMeters: 2000, places: 2, trips: 3, walkedThisWeek: 800, newPlacesThisMonth: 1), "\(summary)")
        try check(try store.target(.weeklyWalk) == 7000 && store.target(.monthlyPlaces) == 3)
        let places = try store.places()
        precondition(places.map(\.name) == ["Stasiun", "Tugu 'Kujang'"] && places[1].visits == 2)
        try store.delete(places[1])
        try check(try store.summary(now: now).trips == 1)
        try store.deleteAll()
        try check(try store.summary(now: now) == JournalSummary())
        do {
            try store.record(name: "x", latitude: .nan, longitude: 0, walking: true, meters: 1, seconds: 1)
            preconditionFailure("NaN was accepted")
        } catch {}
        print("Journal checks passed")
    }
}
