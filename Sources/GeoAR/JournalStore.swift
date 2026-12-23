import Foundation
import SQLite3

struct JournalPlace: Identifiable, Equatable {
    let id: Int64
    let name: String
    let latitude: Double
    let longitude: Double
    let firstVisit: Date
    let visits: Int
}

struct JournalSummary: Equatable {
    var walkedMeters = 0.0
    var places = 0
    var trips = 0
    var walkedThisWeek = 0.0
    var newPlacesThisMonth = 0
}

/// Finished trips and the places they led to, kept in one SQLite file on this device.
final class JournalStore {
    struct Failure: Error { let message: String }

    enum Target: String {
        case weeklyWalk, monthlyPlaces
        var initial: Double { self == .weeklyWalk ? 5000 : 3 }
    }

    /// Arrivals this close together count as the same place.
    static let samePlaceMeters = 60.0
    private static let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)
    private var database: OpaquePointer?

    init(path: String) throws {
        guard sqlite3_open(path, &database) == SQLITE_OK else {
            let error = failure()
            sqlite3_close(database)
            throw error
        }
        try run("PRAGMA foreign_keys = ON")
        try run("""
            CREATE TABLE IF NOT EXISTS place(
                id INTEGER PRIMARY KEY, name TEXT NOT NULL,
                latitude REAL NOT NULL, longitude REAL NOT NULL, first_visit REAL NOT NULL)
            """)
        try run("""
            CREATE TABLE IF NOT EXISTS trip(
                id INTEGER PRIMARY KEY, place INTEGER NOT NULL REFERENCES place(id) ON DELETE CASCADE,
                walking INTEGER NOT NULL, meters REAL NOT NULL, seconds REAL NOT NULL, arrived REAL NOT NULL)
            """)
        try run("CREATE TABLE IF NOT EXISTS target(name TEXT PRIMARY KEY, value REAL NOT NULL)")
        try run("PRAGMA user_version = 1")
    }

    deinit { sqlite3_close(database) }

    static func inApplicationSupport() throws -> JournalStore {
        let folder = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                                 appropriateFor: nil, create: true)
        return try JournalStore(path: folder.appendingPathComponent("journal.sqlite").path)
    }

    /// Saves an arrival. Returns the number of places found so far if this one is new, otherwise nil.
    @discardableResult
    func record(name: String, latitude: Double, longitude: Double, walking: Bool,
                meters: Double, seconds: Double, at date: Date = Date()) throws -> Int? {
        guard meters.isFinite, seconds.isFinite, latitude.isFinite, longitude.isFinite else {
            throw Failure(message: "Invalid trip")
        }
        try run("BEGIN IMMEDIATE")
        do {
            let known = try places().first {
                Self.distance($0.latitude, $0.longitude, latitude, longitude) <= Self.samePlaceMeters
            }
            if known == nil {
                try run("INSERT INTO place(name, latitude, longitude, first_visit) VALUES(?, ?, ?, ?)",
                        [name, latitude, longitude, date.timeIntervalSince1970])
            }
            let place = known?.id ?? sqlite3_last_insert_rowid(database)
            try run("INSERT INTO trip(place, walking, meters, seconds, arrived) VALUES(?, ?, ?, ?, ?)",
                    [place, walking ? 1.0 : 0.0, max(0, meters), max(0, seconds), date.timeIntervalSince1970])
            let count = try number("SELECT COUNT(*) FROM place")
            try run("COMMIT")
            return known == nil ? Int(count) : nil
        } catch {
            try? run("ROLLBACK")
            throw error
        }
    }

    func summary(now: Date = Date()) throws -> JournalSummary {
        var calendar = Calendar(identifier: .iso8601)
        calendar.timeZone = .current
        let week = calendar.dateInterval(of: .weekOfYear, for: now)?.start ?? now
        let month = calendar.dateInterval(of: .month, for: now)?.start ?? now
        return JournalSummary(
            walkedMeters: try number("SELECT TOTAL(meters) FROM trip WHERE walking = 1"),
            places: Int(try number("SELECT COUNT(*) FROM place")),
            trips: Int(try number("SELECT COUNT(*) FROM trip")),
            walkedThisWeek: try number("SELECT TOTAL(meters) FROM trip WHERE walking = 1 AND arrived >= ?", [week.timeIntervalSince1970]),
            newPlacesThisMonth: Int(try number("SELECT COUNT(*) FROM place WHERE first_visit >= ?", [month.timeIntervalSince1970])))
    }

    /// Newest first.
    func places() throws -> [JournalPlace] {
        var result: [JournalPlace] = []
        try query("""
            SELECT place.id, name, latitude, longitude, first_visit, COUNT(trip.id) FROM place
            LEFT JOIN trip ON trip.place = place.id GROUP BY place.id ORDER BY first_visit DESC, place.id DESC
            """, []) { row in
            result.append(JournalPlace(
                id: sqlite3_column_int64(row, 0), name: sqlite3_column_text(row, 1).map { String(cString: $0) } ?? "",
                latitude: sqlite3_column_double(row, 2), longitude: sqlite3_column_double(row, 3),
                firstVisit: Date(timeIntervalSince1970: sqlite3_column_double(row, 4)),
                visits: Int(sqlite3_column_int64(row, 5))))
        }
        return result
    }

    func target(_ target: Target) throws -> Double {
        var value = target.initial
        try query("SELECT value FROM target WHERE name = ?", [target.rawValue]) { value = sqlite3_column_double($0, 0) }
        return value
    }

    func setTarget(_ target: Target, to value: Double) throws {
        try run("INSERT INTO target(name, value) VALUES(?, ?) ON CONFLICT(name) DO UPDATE SET value = excluded.value",
                [target.rawValue, value])
    }

    /// Removes a place together with its trips.
    func delete(_ place: JournalPlace) throws { try run("DELETE FROM place WHERE id = ?", [place.id]) }

    func deleteAll() throws { try run("DELETE FROM place") }

    // MARK: SQLite

    private static func distance(_ lat1: Double, _ lon1: Double, _ lat2: Double, _ lon2: Double) -> Double {
        let east = (lon2 - lon1) * 111_195 * cos((lat1 + lat2) / 2 * .pi / 180)
        return hypot(east, (lat2 - lat1) * 111_195)
    }

    private func failure() -> Failure {
        Failure(message: database.map { String(cString: sqlite3_errmsg($0)) } ?? "SQLite unavailable")
    }

    private func query(_ sql: String, _ values: [Any], row: (OpaquePointer) -> Void) throws {
        var statement: OpaquePointer?
        guard sqlite3_prepare_v2(database, sql, -1, &statement, nil) == SQLITE_OK, let statement else { throw failure() }
        defer { sqlite3_finalize(statement) }
        for (i, value) in values.enumerated() {
            let index = Int32(i + 1)
            let status: Int32
            switch value {
            case let text as String: status = sqlite3_bind_text(statement, index, text, -1, Self.transient)
            case let id as Int64: status = sqlite3_bind_int64(statement, index, id)
            case let number as Double: status = sqlite3_bind_double(statement, index, number)
            default: status = SQLITE_MISMATCH
            }
            guard status == SQLITE_OK else { throw Failure(message: "Cannot bind value \(index)") }
        }
        while true {
            switch sqlite3_step(statement) {
            case SQLITE_ROW: row(statement)
            case SQLITE_DONE: return
            default: throw failure()
            }
        }
    }

    private func run(_ sql: String, _ values: [Any] = []) throws { try query(sql, values) { _ in } }

    private func number(_ sql: String, _ values: [Any] = []) throws -> Double {
        var result = 0.0
        try query(sql, values) { result = sqlite3_column_double($0, 0) }
        return result
    }
}
