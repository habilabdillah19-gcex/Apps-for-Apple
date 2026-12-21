# GeoAR — Geospatial Augmented Reality for iOS

GeoAR is an iPhone application foundation for placing geospatial information into a live camera view. Intended use cases include mine-pit design visualization, field routes, site boundaries, and AR navigation.

## Initial technology

- SwiftUI — application interface
- ARKit + RealityKit — camera-based AR scene and 3D rendering
- Core Location — GPS position, accuracy, and device heading
- GeoCoordinateProjector — converts latitude/longitude into a local east/north AR coordinate frame
- UTMCoordinateConverter — converts WGS 84 UTM easting/northing values into latitude/longitude
- In-app UTM settings — lets users select zone 1–60 and northern/southern hemisphere; the selection is stored on-device
- XcodeGen — generates the Xcode project from `project.yml`
- GitHub Actions — builds the iOS Simulator target on a macOS runner

## Repository structure

```
project.yml
Sources/GeoAR/
  GeoARApp.swift
  ContentView.swift
  LocationManager.swift
  ARSceneView.swift
  GeoCoordinateProjector.swift
  UTMCoordinateConverter.swift
  GeoJSONImporter.swift
  DXFImporter.swift
.github/workflows/ios-build.yml
```

## Build

This repository can be edited on Windows, with iOS builds performed on a Mac or GitHub Actions.

1. Install Xcode on a Mac.
2. Install XcodeGen: `brew install xcodegen`.
3. Run `xcodegen generate`.
4. Open `GeoAR.xcodeproj` in Xcode, select an iPhone simulator, and build.

GitHub Actions performs an unsigned iOS Simulator build. It does not create an App Store archive or sign an app for device distribution.

## Current prototype scope

- Requests camera access through ARKit and displays a live AR scene.
- Requests foreground location permission and displays GPS coordinates and horizontal accuracy.
- Reads device heading when available.
- Includes a geographic-to-local coordinate conversion utility.
- Adds user-selectable UTM zone (1–60) and hemisphere settings, saved on the device. The initial default is unset so users must choose the correct project zone.
- Adds a WGS 84 UTM-to-geographic coordinate conversion utility for importing projected design coordinates.
- Adds an initial GeoJSON decoder for Point, MultiPoint, LineString, MultiLineString, Polygon, and MultiPolygon geometries.
- Adds an initial ASCII DXF reader for LINE and LWPOLYLINE entities, including layer names and closed-polyline flags.
- Displays a local demonstration marker in AR.

## Important accuracy notes

The demonstration marker is positioned in the AR session's local coordinate frame; it is not yet registered to a real-world GPS coordinate. GPS and phone compass readings can drift, especially around mine infrastructure, high walls, metal structures, and in poor satellite visibility.

Accurate site overlays require the correct UTM zone and hemisphere, a surveyed origin, heading/rotation calibration, altitude handling, and field validation. The current UTM conversion uses the WGS 84 ellipsoid; other datums and datum transformations are not implemented yet. For engineering-grade placement, evaluate RTK GNSS or surveyed control points. Do not use this prototype for operational mine surveying or safety-critical navigation.

## Next development milestones

1. Add file-picker workflows and preview screens for GeoJSON and DXF imports.
2. Support additional DXF entities, units, blocks, and coordinate reference metadata.
3. Convert DWG to DXF before import, or evaluate a licensed DWG SDK for native DWG support.
4. Calibrate the geographic origin and heading against the AR world frame.
5. Render imported routes, pit boundaries, and design strings as AR geometry.
6. Validate positional error in the field.

## Import format limitations

The first DXF reader is intentionally limited to text-based ASCII DXF entities LINE and LWPOLYLINE. It is not a complete AutoCAD DXF implementation and does not yet handle binary DXF, blocks, INSERT transforms, splines, meshes, or drawing-unit conversion. DWG files must be exported to DXF for this prototype. GeoJSON is parsed directly, but its coordinate reference system must be confirmed; standard GeoJSON commonly uses WGS 84 longitude/latitude coordinates.
