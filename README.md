# GeoAR

GeoAR is developed in two clearly separated product stages.

## Product roadmap

### GeoAR 1.7.0 — Urban Navigation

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

## Architecture for 1.4.0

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

GitHub Actions runs UI tests of the whole trip (search, preview, navigation, arrival) on an iPhone 16 and an iPhone SE simulator with live MapKit data, uploads the screenshots (`GeoAR-screenshots-*`), then uploads an unsigned IPA (`GeoAR-iOS-unsigned`). iPhone refuses unsigned apps, so the IPA must be signed while installing.

### Install on an iPhone from Windows (no Mac)

1. Install Sideloadly and the web versions of iTunes and iCloud (not the Microsoft Store versions).
2. Connect the iPhone by USB and tap Trust.
3. Open the IPA in Sideloadly and sign it with an Apple Account. The account is used by a third-party tool; a separate account is safer than the main one.
4. On the iPhone, enable Settings > Privacy & Security > Developer Mode, then trust the profile in Settings > General > VPN & Device Management.

With a free Apple Account the app expires after 7 days and must be signed again. TestFlight and App Store distribution need the paid Apple Developer Program and a signed archive, which this workflow does not create.

## Current implementation status

The V1 foundation includes real maps, foreground GPS, address search, car/walking modes, available alternative routes sorted by estimated time, route preview, manual route refresh, and a list of maneuver instructions from MapKit. The V1 navigation beta adds foreground GPS progress matched to MapKit step geometry, next maneuver and approximate distance, optional speech, uncertain-location hold, three-sample off-route detection with a 45-second automatic reroute cooldown, and two-sample near-destination detection. If a reroute fails, guidance keeps following the old route and retries later. On iOS 18 or later, search lists places within the 30 km region around the user before wider matches. The route preview remains separate. On foot, an AR camera (ARKit and RealityKit) shows 3D arrows, a round turn badge with standing digits, the destination pin and an accuracy ring when location is within 15 m; from 15 to 80 m it shows one approximate direction, and otherwise it points back to the map. A light beam and a name with the straight-line distance mark the direction of a destination up to 10 km away. In a car or on a motorcycle, with the phone in a mount, the camera shows the turn sign from 300 m and the destination in the direction of travel, without arrows on the road. The camera view has no cards: a compass strip, a round radar with trip progress and round buttons sit at the edges. The 3D models are shared with Map.AR Android (`Tools/ar3d`). GPS fixes and the direction walked correct the AR position gradually. Arrivals are saved to an on-device SQLite journal with places, walking distance and personal targets. Navigation and voice continue with the screen locked, with the iOS location indicator showing. "Jelajah" shows nearby Apple Maps places in the camera. Multi-stop plans use the same JSON file as Map.AR Android (`mapar-journey-1`). A route can be rehearsed with a simulated position, and a destination can be picked on the map. No offline maps, lane guidance, motorcycle-specific routing or mine features. This is experimental geometry matching (not lane-level navigation); parallel roads, loops, poor GPS and route coverage can cause errors. Never rely on it in place of signs or road conditions. Apple Maps turn-by-turn feature availability does not list Indonesia; validate MKDirections on-device before deciding whether to integrate another provider.

## Device acceptance checklist

- Verify location permission granted and denied; no stale location used after revocation.
- On iPhone in Indonesia, search a real nearby public destination and calculate both car and walking routes. Record any unsupported route coverage or network failure.
- Check map line, destination marker, distance, ETA, alternate routes where returned, and maneuver list. Verify mode changes and manual refresh.
- Cancel during routing and confirm old results do not return. Search again, including invalid terms and network failure.
- Verify route overview on small screens, with keyboard, light and dark appearance. Do not interact with the preview while driving.
- In a simulator with location simulation, and later safely on-device as a passenger, validate navigation start, next maneuver, missing/stale GPS, off-route detection, rerouting cooldown/failure, return to route, arrival, voice toggle, cancellation and background session termination.
- Simulator tests use simulated GPS, and a virtual camera for the AR scene; ARKit tracking, compass, camera image, device and regional coverage validation are required before release.

## Saved destinations (V1 build 3)

Use the bookmark in a route summary to set Home or Work or toggle a favorite. Open Tujuan saya beside search to request a fresh route using current GPS and the selected travel mode. Saved coordinates are used directly, so verify the destination entrance in the preview.

The app stores names and coordinates locally in UserDefaults. Destination history defaults to off. Enabling it retains up to ten distinct destinations when navigation starts. Disabling it clears history. No GPS trail is saved. Requesting routes still uses MapKit.

- Verify favorites and shortcuts survive relaunch, swipe to delete, then check both travel modes.
- Enable history, start navigation twice to the same place, and verify a single entry. Disable history, relaunch and verify shortcuts remain and history is empty.
