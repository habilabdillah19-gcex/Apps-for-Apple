import Foundation

/// Several stops in order. Each leg is routed when it starts, from where the user is then.
struct TripPlan: Codable, Equatable {
    static let maxStops = 100
    struct Invalid: Error {}

    private(set) var stops: [SavedPlace] = []
    private(set) var completed = 0
    var walking = false

    var next: SavedPlace? { stops.indices.contains(completed) ? stops[completed] : nil }

    /// Returns false when the plan is full or already ends with this place.
    @discardableResult
    mutating func append(_ place: SavedPlace) -> Bool {
        guard stops.count < Self.maxStops, stops.last?.id != place.id else { return false }
        stops.append(place)
        return true
    }

    /// Marks the next stop as reached if it is this place.
    mutating func arrive(at place: SavedPlace) {
        if next?.id == place.id { completed += 1 }
    }

    mutating func remove(at offsets: IndexSet) {
        completed -= offsets.filter { $0 < completed }.count
        stops = stops.enumerated().filter { !offsets.contains($0.offset) }.map(\.element)
    }

    mutating func restart() { completed = 0 }
    mutating func clear() { self = TripPlan(walking: walking) }

    init(walking: Bool = false) { self.walking = walking }

    // The file format is shared with Map.AR Android.
    private struct File: Codable {
        struct Stop: Codable { let name: String; let lat: Double; let lon: Double }
        let format: String
        let walking: Bool?
        let stops: [Stop]
    }
    private static let format = "mapar-journey-1"

    func exported() throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        return try encoder.encode(File(format: Self.format, walking: walking,
                                       stops: stops.map { .init(name: $0.name, lat: $0.latitude, lon: $0.longitude) }))
    }

    init(imported data: Data) throws {
        guard data.count <= 256 * 1024 else { throw Invalid() }
        let file = try JSONDecoder().decode(File.self, from: data)
        guard file.format == Self.format, (1...Self.maxStops).contains(file.stops.count) else { throw Invalid() }
        walking = file.walking ?? false
        for stop in file.stops {
            guard !stop.name.isEmpty, stop.name.count <= 200, abs(stop.lat) <= 90, abs(stop.lon) <= 180,
                  append(SavedPlace(name: stop.name, latitude: stop.lat, longitude: stop.lon)) else { throw Invalid() }
        }
    }
}
