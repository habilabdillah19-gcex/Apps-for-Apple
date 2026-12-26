# Mining.AR — Map.AR V2 (2.0.0-alpha.6)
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

## Alpha.3
- Offline orthographic 3D string viewer (scale Z 1:1, orbit/pan/fit/pinch), batched Canvas rendering. No invented TIN, terrain or classified crest/toe. GeoJSON has no design RL, so is shown only in 2D.
- Shared RL window clips segments through both elevation boundaries; all filters apply to 2D, 3D and both camera previews. Original datasets unchanged.
- File-grouped searchable layer manager, per-file checkboxes, select/hide all. Colors identify layer IDs only, not inferred rock classification.
- Capability report on device; compatible Android 7/API 24+ application, no mandatory camera/GNSS/rotation sensors, no Google Play Services or ARCore dependency. 2D/3D require none. Camera-only manual pose simulation uses user's E/N/RL/grid azimuth/tilt, does not request location or track motion. Explicit warning always shown; not real-world anchored AR. Sensor preview still requires real GNSS + rotation vector + camera. No automatic switch that could masquerade as tracking.
- Tablet layout responds to landscape without discarding loaded design; CPU batch rendering avoids per-line view objects and camera segment allocation. Actual tablet compatibility/performance must be validated on hardware. No claims of survey-grade accuracy.

## Alpha.4
- ARCore is optional; no ARCore-supported hardware is required for install, 2D/3D, sensor preview or manual camera simulation. Version 1.58.0 matches Map.AR's existing Android SDK integration.
- Experimental local 2-control-point mode: user enters known UTM E/N/RL points, taps real horizontal detected surfaces A/B at 2–8 m horizontal separation; anchors preserve world tracking. No GNSS/compass required. No automatic location alignment or altitude estimation. A/B baseline consistency thresholds are rejection gates, not accuracy certification. Hide design if camera, anchor tracking, baseline, or 8 m camera radius fails. Filter geometry clipped to 8 m 3D radius around A.
- ARCore local mode does not use Geospatial or cloud anchors and does not transmit design files. Google Play Services for AR availability/install/runtime compatibility varies by device. No ARCore field validation or real-world occlusion; only test in safe controlled environments and compare independently against survey controls. 

## Alpha.5
- Up to 24 named local projects. Explicit save/save-as, open, delete saved snapshot, and restore the last saved project on restart. Geometry is copied into validated versioned snapshots (CRC32, bounded sizes/counts, atomic files), not linked to external file paths. No network or upload; original DXF/STR/GeoJSON unchanged. Unsaved edits are not automatically persisted; current AR tracking sessions are never saved. Uninstall erases the app-private snapshots.
- User-defined color overrides per source layer, shared between 2D/3D and all three camera modes. No material or crest/toe classification inferred.
- Optional RL annotations from near-horizontal segments, limited to five non-overlapping labels; color follows layer. Quick selection of actual detected RL levels (±0.25 m default filter). This does not generate TIN surfaces or automatically identify benches.
- Device compatibility unchanged (camera/GNSS/ARCore optional, four native ABIs); actual field tracking and Xiaomi hardware validation still outstanding.

## Alpha.6 — GeoTIFF overlay
- Import a single local georeferenced raster (.tif/.tiff) through Android's document picker. Select the project CRS first. Projected WGS84 / UTM EPSG:32601–32660 or EPSG:32701–32760, metres only; exact EPSG match required. Geographic/other projected CRS, BigTIFF, unreferenced TIFF, inconsistent tiepoints and unsupported variants are rejected with conversion guidance, never silently repositioned.
- Classic TIFF strips and tiles, integer 8-bit RGB/RGBA/palette/gray, 16-bit integer and Float32 single-band grayscale preview. Supports uncompressed, LZW, DEFLATE, PackBits and 8-bit RGB/YCbCr JPEG tiles/strips (pixel interleaved), TIFF integer horizontal predictor, both byte orders and separate RGB(A) bands for lossless compression. Explicit alpha and numeric single-band NoData handled; JPEG NoData and separate internal TIFF masks are not interpreted. Floating-point predictor 3 and unsupported codecs require conversion. First full image only: no overview selection or on-demand full-resolution tile cache.
- Affine pixel-corner transform from ModelPixelScale + ModelTiepoint or ModelTransformation (including rotation and skew); PixelIsPoint half-pixel correction. No invented extent, no geocoding. Original DXF/STR coordinates and RL unchanged. Raster opacity 0–100%, toggle, raster fit, bounds/GSD metadata, zero-overlap warning. Fit defaults to design when design exists. Raster visible only in 2D; 3D string and camera modes do not claim terrain, elevation or orthophoto anchoring. Float and Int16 values are grayscale stretched for display, not an analytical DEM.
- Cache-streamed import up to 512 MiB, source dimension max 100,000 pixels per side, output bounded to 1536 px longest side (1024 px on low-memory devices); max 16 MiB decoded per TIFF block and 2 GiB decoded work per import. Oversized/sparse/incompatible blocks fail with explicit messages. Preview snapshots include original affine, dimensions, opacity, visibility and sampled ARGB pixels, not full GeoTIFF; codec v2 opens v1/alpha.5 snapshots. No network, no mandatory AR/GNSS hardware.
- Tests use small synthetic GDAL fixtures only; source mine files are never committed. Tests independently compare affine corner positions, exact RGB lossless pixels, JPEG approximate color, NoData, rotation, pixel-is-point, downsample footprint, CRS rejection, and raster+DXF snapshot round-trip. Future TIN/DEM draping and analytical elevations require separate validation; no survey-grade claim.
