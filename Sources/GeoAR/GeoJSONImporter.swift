import CoreLocation
import Foundation

struct GeoJSONImporter {
    static func decode(_ data: Data) throws -> [GeoJSONFeature] {
        let collection = try JSONDecoder().decode(GeoJSONFeatureCollection.self, from: data)
        return collection.features
    }
}

struct GeoJSONFeatureCollection: Decodable {
    let features: [GeoJSONFeature]
}

struct GeoJSONFeature: Decodable {
    let type: String
    let geometry: GeoJSONGeometry?
    let properties: [String: GeoJSONValue]?
    let id: GeoJSONValue?
}

struct GeoJSONGeometry: Decodable {
    let type: String
    let coordinates: GeoJSONValue

    func positions() -> [[CLLocationCoordinate2D]] {
        switch type {
        case "Point":
            return [coordinates.position.map { [$0] } ?? []].filter { !$0.isEmpty }
        case "MultiPoint", "LineString":
            return [coordinates.positionArray]
        case "MultiLineString", "Polygon":
            return coordinates.positionGroups
        case "MultiPolygon":
            return coordinates.positionPolygons.flatMap { $0 }
        default:
            return []
        }
    }
}

indirect enum GeoJSONValue: Decodable {
    case number(Double)
    case string(String)
    case bool(Bool)
    case array([GeoJSONValue])
    case object([String: GeoJSONValue])
    case null

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() { self = .null }
        else if let value = try? container.decode(Double.self) { self = .number(value) }
        else if let value = try? container.decode(String.self) { self = .string(value) }
        else if let value = try? container.decode(Bool.self) { self = .bool(value) }
        else if let value = try? container.decode([GeoJSONValue].self) { self = .array(value) }
        else { self = .object(try container.decode([String: GeoJSONValue].self)) }
    }

    var position: CLLocationCoordinate2D? {
        guard case .array(let values) = self,
              values.count >= 2,
              case .number(let longitude) = values[0],
              case .number(let latitude) = values[1],
              (-180...180).contains(longitude),
              (-90...90).contains(latitude) else { return nil }
        return CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }

    var positionArray: [CLLocationCoordinate2D] {
        guard case .array(let values) = self else { return [] }
        return values.compactMap(\.position)
    }

    var positionGroups: [[CLLocationCoordinate2D]] {
        guard case .array(let values) = self else { return [] }
        return values.map(\.positionArray).filter { !$0.isEmpty }
    }

    var positionPolygons: [[[CLLocationCoordinate2D]]] {
        guard case .array(let values) = self else { return [] }
        return values.map(\.positionGroups)
    }
}
