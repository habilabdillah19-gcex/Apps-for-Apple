import Foundation

struct SavedPlace: Codable, Identifiable, Equatable {
    let name: String
    let latitude: Double
    let longitude: Double
    var id: String { "\(latitude),\(longitude)" }
}

struct PlaceBook: Codable, Equatable {
    var home: SavedPlace?
    var work: SavedPlace?
    var favorites: [SavedPlace] = []
    var historyEnabled = false {
        didSet { if !historyEnabled { recent.removeAll() } }
    }
    var recent: [SavedPlace] = []

    func contains(_ place: SavedPlace) -> Bool {
        favorites.contains { $0.id == place.id }
    }

    mutating func toggleFavorite(_ place: SavedPlace) {
        if contains(place) {
            favorites.removeAll { $0.id == place.id }
        } else {
            favorites.insert(place, at: 0)
        }
    }

    mutating func record(_ place: SavedPlace) {
        guard historyEnabled else { return }
        recent.removeAll { $0.id == place.id }
        recent.insert(place, at: 0)
        recent = Array(recent.prefix(10))
    }
}
