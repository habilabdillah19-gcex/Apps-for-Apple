# GeoAR

GeoAR is developed in two clearly separated product stages.

## Product roadmap

### GeoAR 1.0.0 — Urban Navigation

The first release focuses on everyday urban navigation using real-world maps and public roads.

Planned foundation:
- SwiftUI interface and MapKit real map.
- Core Location for live user position and location permission.
- Place and address search using MapKit local search.
- Public-road driving route calculation using MapKit Directions.
- Route distance and estimated travel time.
- Route display on the map with user-location controls.

The initial implementation uses Apple's MapKit services. Map data availability, route coverage, and directions depend on the user's region, network connection, and Apple's supported data. This version does not include private mine roads, DXF/DWG import, UTM project settings, or mine-design AR.

### GeoAR 2.0.0 — Mining Design AR

The second stage is dedicated to visualizing mine engineering designs in the real environment using Augmented Reality.

Planned capabilities:
- Import mine design data from DXF/DWG (DWG support subject to a suitable conversion workflow or licensed SDK).
- Configurable UTM zone and hemisphere, with datum/CRS validation.
- Visualize pit, bench, ramp, disposal, stockpile, and other engineering objects.
- Register designs to surveyed field coordinates and orientation.
- AR rendering with ARKit and RealityKit.
- Field calibration and positional-accuracy validation.

## Architecture for 1.0.0

- **Presentation:** SwiftUI.
- **Map:** MapKit.
- **Location:** Core Location.
- **Place search:** MKLocalSearchCompleter and MKLocalSearch.
- **Routing:** MKDirections for public-road routes.
- **App entry:** GeoARApp.

The routing and search layers are kept separate from the map presentation so providers or routing strategies can be changed later if needed.

## Build

The repository can be edited on Windows. iOS builds require macOS and Xcode, or the configured GitHub Actions macOS workflow.

1. Install Xcode on a Mac.
2. Install XcodeGen: `brew install xcodegen`.
3. Run `xcodegen generate`.
4. Open `GeoAR.xcodeproj`, select an iPhone simulator, and build.

GitHub Actions performs an unsigned iOS Simulator build. It does not create an App Store archive or sign an app for device distribution.

## Current implementation status

The V1 foundation provides a real MapKit map, foreground location permission, place/address autocomplete, and driving-route calculation from the current location to a selected destination. This is an initial routing foundation, not yet a complete turn-by-turn navigation product. Voice guidance, rerouting, traffic-aware route selection, offline maps, and broader transport modes remain future work.
