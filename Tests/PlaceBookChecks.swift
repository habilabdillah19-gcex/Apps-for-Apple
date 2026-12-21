import Foundation

@main
struct PlaceBookChecks {
    static func main() throws {
        let places = (0...10).map { SavedPlace(name: "Place", latitude: -8, longitude: Double($0)) }
        var book = PlaceBook()
        book.record(places[0])
        precondition(book.recent.isEmpty)
        book.home = places[0]
        book.work = places[1]
        book.toggleFavorite(places[0])
        book.toggleFavorite(places[1])
        book.historyEnabled = true
        for place in places { book.record(place) }
        precondition(book.recent.count == 10 && book.recent.last == places[1])
        let renamed = SavedPlace(name: "New name", latitude: -8, longitude: 1)
        book.record(renamed)
        precondition(book.recent.first == renamed && book.recent.count == 10)
        precondition(!book.recent.contains(places[1]))
        book.toggleFavorite(renamed)
        precondition(book.favorites == [places[0]])
        let data = try JSONEncoder().encode(book)
        var copy = try JSONDecoder().decode(PlaceBook.self, from: data)
        precondition(copy == book)
        copy.historyEnabled = false
        precondition(copy.recent.isEmpty && copy.home == book.home && copy.work == book.work)
        precondition(copy.favorites == book.favorites)
    }
}
