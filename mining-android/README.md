# Mining.AR — Map.AR V2 (2.0.0-alpha.2)
Separate Android application ID `com.habilabdillah.miningar`. Map.AR V1 urban navigation remains unchanged.

## Initial scope
- Explicit WGS84 UTM EPSG zone 1–60 and hemisphere, units metres; no guessed datum or zone. Changing CRS clears the loaded datasets to avoid accidental relabeling.
- ASCII DXF LINE, straight LWPOLYLINE and straight 2D/3D POLYLINE/VERTEX. Preserve E/N/ Z, layer and closed geometry. Non-metre INSUNITS, truncated files, unsupported entities and nonstandard normals are rejected or counted. Partial imports can be viewed as plans but cannot open live AR. Unitless files require prior explicit confirmation. DWG, curves, blocks, binary DXF, meshes and local mine grids are not supported yet.
- GeoJSON WGS84 longitude/latitude LineString and MultiLineString (including Feature/FeatureCollection) as a plan-only imported internal route; not verified routing or road network. No interpretation of GeoJSON height as design RL.
- Local interactive plan, pinch/pan/fit, layer controls, clearly labeled synthetic example. No online map or mining data transmission. Files loaded in memory; project persistence not implemented.
- Experimental stationary sensor preview using camera, GNSS, orientation, explicit manual camera RL on the DXF vertical datum. No ARCore physical anchors, occlusion, RTK, automatic height correction or surveyed accuracy. Only fresh actual GNSS <=15 m and stable orientation, explicit 120 m range, no simulated position. Display is approximate and not a safety, staking, clearance or survey tool. If camera/GNSS/sensor is unavailable or position moves, return to plan.
- Camera fallback uses native Android API and requires actual physical-device testing, including Xiaomi Pad 7. No mining operational deployment until independently validated against surveyed control points.

## Build
Use GitHub Actions Mining.AR Android workflow on feature/miningar-v2. Debug APK only. Existing Map.AR build workflow unchanged.

## Next
1. Validate actual DXF sample against trusted CAD and survey control.
2. Add ARCore world tracking, alignment control points, elevation datum configuration, pose quality metrics and uncertainty visualization.
3. Add terrain and bench strings, surfaces, cross sections, project persistence, internal GeoJSON route validation; evaluate supported DWG conversion workflows and external GNSS/RTK as optional.

## Alpha.2
- Multiple DXF/STR files per project, grouped by source filename and source layer/string. 100,000 total vertices, explicit clear action, duplicate filenames rejected.
- Binary STR variant: zero origin header, five-byte zero prefix, big-endian string ID/N/E/RL records with terminated descriptions, explicit separators and END. Rejects unsupported variants rather than inventing geometry. No style-file interpretation; source IDs and descriptions preserved as layer labels. Inputs stay on the device. No actual mine files included in source or build.
