# Map.AR Android v2.1.1

A separate Android prototype of the Map.AR urban navigation app (Android 7.0+).
It uses native Java, MapLibre Native, OpenStreetMap raster tiles, Nominatim
for on-demand place search, Valhalla for driving/walking routing, and Android location
services. No Google Maps key or Apple developer account is required.

## Install the APK

Open this repository's Actions tab, select Map.AR Android APK, open the successful
run and download the Map.AR-Android-v2.1.1 artifact. Extract the ZIP, open
Map.AR-v2.1.1.apk on the Android phone, and allow that specific file manager
or browser to install unknown apps when Android requests it. Turn that permission
off again once installed. Use the APK only from the repository you control.
The APK is debug-signed for private testing (not Play Store distribution).
Later CI builds may use a different debug key; if Android reports a signing
conflict, uninstall the old beta first, which deletes its saved destinations.

## Build on Windows

Install JDK 17, Android Studio (SDK platform 35 and build tools 35.0.0),
and Gradle 8.9. In a terminal in android/, run `gradle :app:assembleDebug`.
The APK is at app/build/outputs/apk/debug/app-debug.apk.
The GitHub Actions runner performs geometry checks, builds and lints the Android
project, verifies the APK signature, and uploads the APK and SHA-256 checksum.

## First device test

1. Grant precise foreground location. Check that the blue point matches your actual location.
2. Search a public destination (or press and hold a location on the map).
3. Calculate a driving route; confirm distance, ETA, route line and instructions.
4. Switch to walking and calculate again. Test favorites, home/work, opt-in history.
5. Test navigation on foot or as a passenger, voice if supported, weak GPS, and recalculation.
6. Test network failures and returning from the background. Navigation is foreground-only.
7. Check real public-road routing in Indonesia before relying on guidance.

This is a private beta using public best-effort OSM, Nominatim and Valhalla services.
Nominatim is user-triggered, cached and throttled; endpoints can be changed
under settings for private/self-hosted services. Valhalla may return English
instructions if Indonesian is not supported. Route progress uses basic
geometry matching; rerouting is manual. No background tracking, mining design
import or offline maps are included. Public service limits apply;
production distribution needs dedicated providers and field testing.

## V1.1 UX update

The map is the main screen. Search floats above it and the bottom sheet exposes only the actions for the current stage (search, destination, preview, active navigation). Saved places, results and route instructions stay in the bottom sheet. Settings and server configuration have a back hierarchy. Expand/collapse the sheet using the chevron or a vertical swipe on its heading. During active navigation the guidance banner stays visible; a map gesture pauses camera following until the GPS button is pressed.

Tap targets are at least 48dp for main controls. UI spacing uses 8, 16 and 24dp; route and GPS use blue, actions teal, errors red, degraded GPS amber. Animation uses Android's system animator scale and responds to touch using a short press scale, easing, and staggered search results. Routing remains public-road driving/walking only, with manual rerouting and no background location. 

## V1.2 pedestrian camera AR (experimental)

After selecting Jalan kaki, calculating a real route and starting navigation, select Buka kamera AR. Grant camera permission. Point the rear camera forward while stopped on a safe path. Approximate chevrons are projected from the route's polyline using the latest GPS fix, absolute rotation-vector sensor and local magnetic declination. The guide changes as the device turns and the matched route progress advances. The camera closes on return to map, backgrounding, or end of navigation. No photos or video are recorded or uploaded.

This is sensor-based AR without ARCore world anchors, depth/occlusion, visual positioning, or obstacle detection. It is deliberately pedestrian-only; it cannot establish the exact sidewalk or road alignment. Poor GPS, bad heading, camera error, and off-route states suppress chevrons and instruct the user to return to the map. Do not use camera mode while operating a vehicle, crossing roads or in unsafe surroundings. Device and field testing are required. Mining designs are still reserved for v2.

## V1.3 immersive pedestrian AR

The camera HUD is compact, with a small compass, next maneuver, route progress and a small Peta control. Buttons have a reduced visible surface but retain minimum 48dp touch targets. The walking navigation footer places AR and stop actions side by side. AR projects a translucent ribbon, metric extruded chevrons and a waypoint ring / near-destination beacon from the actual public-road route polyline and device orientation. Haptic checkpoint feedback occurs only on confirmed matched route progression. System reduced-motion setting is respected. The projections remain estimates: no visual world anchors, detected sidewalk, depth/occlusion or obstacle detection. Do not infer a safe or precise running lane from the graphic. Switch to the map when accuracy is uncertain.

## V1.3.1 Map.AR rebrand and minimal camera design

The public display name is Map.AR. Internal package and namespace stay unchanged for compatibility. AR now uses individual teal chevrons only, with no ribbon, destination pop-up, beacon or compass dial. Cardinal bearing labels are projected into the camera from the orientation matrix and magnetic declination; labels move as the camera turns. Text uses subtle edge fades and text shadows rather than translucent cards. The small Peta control retains a 48dp touch target. AR is still approximate sensor-based projection, not ARCore visual anchors.

## V1.4 ARCore optional visual tracking (experimental)

On supported Android hardware, Google Play Services for AR can be installed or updated when AR is opened. ARCore owns the rear camera, tracks camera motion and detects upward horizontal planes. After a fresh GPS fix (15 m or better) and reliable heading, a ground-plane hit creates a local anchor. Route chevrons are 3D meshes at fixed route-distance intervals. Each vertex must be within the tracked plane polygon and within 8 m of its anchor. The anchor is refreshed when the user moves away or route changes. The scene hides guidance when tracking or positioning is degraded. Cardinal direction text is projected from the aligned world. Unsupported devices or ARCore launch failures use the labeled sensor-only mode.

**Local visual stability is not absolute geographic accuracy.** GPS, compass, road geometry and plane reconstruction can still misplace a route; ARCore does not recognize safe sidewalks or certify precise coordinates. No cloud anchors, VPS or depth occlusion are used. Test on an ARCore-compatible phone with Google Play Services for AR installed, outdoors on a flat safe path: first scan the ground slowly, then walk and rotate the phone while checking that the arrows stay on the detected surface. Verify suppression under poor GPS, loss of tracking and returning from AR. Do not use while crossing roads or driving. The emulator only exercises sensor-mode fallback.

## Map.AR 1.8.0 — Urban release candidate

The Android V1 roadmap is integrated into a single release candidate. Existing application ID is retained.
- **Stability:** bounded route-progress matching, foreground camera lifecycle, stale GPS gates, sensor fallback, debug CI tests and deterministic emulator smoke.
- **UI:** System / Terang / Gelap setting with persisted theme and OpenFreeMap light/dark vector basemap and a dimmed raster fallback; AR HUD uses plain filled typography with edge fades (no outlines). Dark mode does not change camera pixels. A custom provider style controls its own palette.
- **Immersive AR:** world-anchored simple chevrons, optional ARCore Depth API GPU occlusion when fresh depth data is available, and conservative adjacent-plane or upward surface-normal hit anchors (experimental). This does not detect safe pedestrian space, obstacles, or certify slope precision. No vehicle AR.
- **Geospatial:** opt-in when a restricted API key is supplied via environment variable MAPAR_ARCORE_API_KEY during a local or private build. Enable ARCore API in Google Cloud, restrict the Android API key to the application ID and that build's certificate, and check compatible device/coverage. Uses reliable Earth pose estimates to align local ground anchors, falls back to GPS/heading otherwise. The default CI APK has no configured credentials; no claim of VPS coverage or centimeter accuracy. Reopening saved GeoJSON allows geographic re-placement, not a resolved persistent cloud anchor. Cloud-anchor hosting remains a future service-dependent feature.
- **Navigation:** server-provided alternatives if available, route matching and throttled auto-rerouting (only online routes, accurate fresh location). Selected route cached on device; manual GeoJSON import/export (one WGS84 LineString, no UTM for V1) and optional local last-trip recording. Rerouting disabled for imported paths; geometry is not verified road routing.
- **Offline:** saved route and GPS/AR guidance can be reopened without a fresh route request. For basemap offline packs, the built-in OpenFreeMap styles permit user-triggered small native offline downloads; a custom HTTPS MapLibre style requires explicit license permission. Download is bounded to a small area around current map center (12–16), stopped conservatively before 3,000 resources or 50 MB, paused on exit, and deletable. Never bulk-download public OSM raster tiles. Areas outside saved tiles need internet. No full offline road-routing engine.
- **Privacy:** locally stored route/history/trips are deletable; geospatial must be enabled by the user on a configured build. Public map/search/routing services receive relevant queries; no app-side frame save or upload (Google Geospatial processing follows Google's own terms).
- **Build:** private debug-signed release candidate, no Apple account, no Samsung firmware required. Actual Galaxy S26 frame and 2340:1080 proportions simulated for demo; physical Samsung + ARCore Depth and geospatial tests remain mandatory before a public release. CI uses an Android emulator with synthetic fixture coordinates. The public Valhalla and Nominatim services are best-effort and need production service capacity/contract before broad distribution.

Build/test: `gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`. In Actions download the `Map.AR-Android-v1.8.0-rc2` artifact. Do not embed an unrestricted key or publish a debug signing key. Signed store release and privacy/compliance review are separate production gates.

## Map.AR 1.9.0 — Immersive AR navigation (RC1)

- World-anchored waypoints remain on fixed route-distance grid; fade near/far and staggered luminance pulse respect Android reduced-motion settings. Route tangents orient them at bends. Sensor mode also uses a fixed grid, not a traveling ribbon.
- HUD separates the next maneuver from total distance and eliminates repeated destination distance. Upper-right tracking indicator, compact edge directions with hysteresis, no text outline/cards/dial.
- Optional label for **selected route destination only**: projected from the route endpoint (not recognition of the real physical landmark), shown near the end, without a card. No arbitrary nearby POIs and no claim of precision.
- Optional stereo directional audio panning (left/right), cooldown and haptic waypoint feedback; stereo audio defaults off, haptics obey system settings. This is stereo cueing, not a binaural spatial audio engine.
- Arrival confidence requires three independent accurate fixes close to both the destination and route endpoint; only a confident tracked plane may display the short ground ring. Sensor fallback shows text, not an asserted surface ring. Arrival remains visible until user returns to map; never confirm access or safe crossing.
- Test geometry, animation policy, turn cues and arrival logic in pure Java. API 34 emulator smoke uses synthetic coordinates and an explicit test location provider where available. Physical ARCore visual tracking and geographic accuracy still require a supported phone and field verification.

### V1.13.0 RC1 — final V1 scope
- Immersive walking AR: local ARCore plane/depth surface placement where tracking permits, sensor fallback, world-aligned compass/azimuth, simple animated chevrons, optional positional audio/haptics, stationary landmark tap. Weak positioning hides guidance. Geospatial requires valid configuration and available VPS; no guarantee of survey accuracy.
- Long trips: create multiple explicit stops from destination selection, or import a JSON plan. Up to 100 separately prepared legs; each leg has at most 50,000 route points, 5 MiB serialized cache, 100 MiB aggregate. Route provider distance/coverage limits still apply. A 10,000 km trip is a planning use case, not a verified nationwide route. Never connect unprepared stops with imaginary roads. Preview is simplified; active matching is windowed. The user opens the next segment at a safe stop. Online avoid-toll/ferry preferences are soft.
- Offline: saved GeoJSON routes, licensed cached map tiles, and routing with a separate imported directed road graph. No nationwide network bundled. Pack format below. A graph's data provenance and restrictions must be verified by its producer; routing follows only its nodes and allowed edges, not unrepresented access paths.
- Optional foreground location service with notification during navigation. It saves progress and guides along the current route while the Activity is hidden. Camera stops and automatic rerouting/recording are foreground-only. Disable background navigation to pause when leaving the app. No guaranteed tracking after force-stop/OS shutdown; resume from stored session. Clear local route data to delete the session.
- Debug sideload candidate, not a Play Store release. Physical-device AR, road safety, GPS/compass, battery consumption, provider limits and Geospatial credentials still require field validation. No mining features in V1.

Journey JSON: `{"format":"mapar-journey-1","walking":false,"stops":[{"name":"Stop","lat":-6.6,"lon":106.8}]}` (WGS84; 1–100 stops; calculation starts at current position).

Road graph JSON (synthetic example, not a real navigable street network):
```json
{"format":"mapar-roadpack-1","directed":true,"name":"Synthetic sample","source":"Test fixture; not for travel","date":"2026-12-22","nodes":[[106.8,-6.6],[106.801,-6.6]],"edges":[[0,1,3,80,false,false],[1,0,3,80,false,false]],"forbiddenTurns":[]}
```
Coordinates are [longitude,latitude]. Edge fields are [from node index,to node index,mode mask (1 foot,2 car,3 both),seconds,toll,ferry]. Forbidden turns list pairs of incoming/outgoing edge indices. Edge direction encodes one-way restrictions; include separate edges/appropriate mode mask and cost for each permitted movement. Use shape nodes for bends; graph max 60k nodes / 160k edges / 16 MiB, each edge max 20 km. Offline toll/ferry exclusions are hard filters. A nearest node must be within 50 m; the resulting route does not invent access geometry. Check local access outside graph. Not intended for mine survey.

### V1.13.0 RC2 — POI landmark correction
The user-selected POI latitude/longitude, not the snapped route endpoint, is projected by both ARCore and sensor fallback. The route still follows its road geometry; no straight-line extension to a POI in a median/closed area. Optional mapped metric `height` from Nominatim extratags is retained in local place metadata; if absent, the geographic pin is near estimated ground. The location/height is approximate, not object segmentation or visual identification. Only text can move within the viewport to avoid clipping; a leader links it to the unchanged projected pin. No marker shown when out of view, tracking uncertain, or outside the nearby range. Overlapping cardinal labels yield to the POI. Reaching the road endpoint while the POI remains farther away shows a separate access advisory, not an invented finish or instruction to cross. Arrival still requires independent accurate fixes near both route endpoint and destination.

## V1.13.0 RC3 — online-only routing

- Public-road route calculation, automatic/manual recalculation, and preparation of new journey segments use the configured online routing service exclusively.
- No road-network import or offline routing switch. Existing offline graph files are not deleted, but the legacy preference is removed on startup and legacy graph-derived routes require online recalculation before navigation (including resumed sessions).
- Previously calculated routes may be reopened; they are stored historical geometry, not current road conditions. Imported GeoJSON remains a separately identified, unverified walking path.
- Saving a small map area is for map display only, not route calculation.
- Loss of internet or server failure reports an error; no fabricated fallback route is generated. When off route without internet, AR guidance remains uncertain and requests connectivity.
- AR out-of-view heading cue uses compact chevrons without duplicate turn text. Actual route maneuvers remain in navigation instructions.
- Debug APK artifact: `Map.AR-Android-v1.13.0-rc3`. Real-device walking, GPS, ARCore and live service availability still require field tests.

## V1.14.0 — Immersive AR

Landmark rendering uses an original turquoise downward triangle with an in-place, distance-scaled breathing animation and layered glow. The tip remains fixed to the projected geographic POI, separately from the road route endpoint. When the marker does not fit the usable camera area it is hidden, not relocated. The plain text label is optional, with no card or duplicated distance. Reduced-motion settings disable marker animation. Offscreen hints and ground path chevrons remain separate; GPS quality gates still apply. Landmark position is approximate, and the marker itself is a screen-projected AR annotation, not an occlusion-tested 3D object. Ground markers retain the existing ARCore depth/plane support. Online-only route calculation remains unchanged.

## V1.15.0 — Adaptive Scene Contrast

The landmark name is displayed without the approximation prefix; the AR accuracy notice remains in the HUD. Each landmark, compass label and HUD text uses the local camera brightness rather than a global day/night switch. ARCore samples the camera Y plane in display coordinates every 250 ms; the sensor fallback samples a tiny TextureView bitmap. Only a 16×24 brightness grid is retained in memory, with temporal smoothing, hysteresis and stale-data fallback. No frame is saved or sent. A low-opacity edge fade and soft contrast-dependent text glow replace thick borders; warning colors remain distinct. Device testing remains needed for camera-specific exposure/crop behavior.

## V1.16.0 — Immersive Maps

Tap the small map-mode control to cycle **Relief → 3D → 2D**. Relief is the default. Mapzen Terrarium terrain tiles provide a real bare-earth DEM for hillshade; the surface itself remains flat (2.5D only). Three-dimensional building rendering uses existing OpenMapTiles building data, including provider-derived approximate heights and exclusion of hidden building outlines. Missing building data remains unextruded, and raster/custom styles without building data remain usable. Buildings appear from zoom 14.5, with an adjustable perspective and persisted mode across themes. Routes and GPS overlays remain above map layers, and routing is still online-only. Terrain attribution: https://github.com/tilezen/joerd/blob/master/docs/attribution.md ; AWS registry https://registry.opendata.aws/terrain-tiles/. Relief is not survey-grade elevation or obstacle detection. Field testing is required for rendering coverage, visual performance and online service availability.

## v1.17.1 — tablet & no-GNSS rehearsal

- Home → **Latihan tanpa GPS** works without location permission or internet, using a clearly labeled synthetic course. Playback is manual or accelerated; no real location, checkpoint, trip recording, background navigation, or routing request is generated.
- Select a destination, pan the map to the intended start, and tap **Latihan rute dari pusat peta** to request a real online route for rehearsal only. An existing route can be rehearsed with **Latihan rute ini**. Routing failures are explicitly labeled when using a synthetic replacement.
- Camera rehearsal is optional and uses a screen-space illustrative chevron, NOT ARCore tracking or a safe route indication. Camera access is requested separately.
- Settings → **Kompatibilitas perangkat** reports GNSS hardware, camera, orientation sensor and ARCore availability. External GNSS is not required and direct Bluetooth/NMEA integration is not implemented; an Android-provided fresh genuine GPS fix is required for real navigation. Network-based locations and physical-device mock fixes cannot drive real navigation. Debug emulator fixture only is permitted for CI.
- Device-specific performance/actual Xiaomi Pad 7 behavior still requires physical-device testing.

## v1.18.1 — immersive AR HUD

- Active destination and verified route progress are displayed without a card. Progress never reports confirmed arrival until the existing arrival confidence policy passes. Rehearsal progress is explicitly simulated.
- Existing geographically stable chevrons gain additional emphasis near upcoming manoeuvres without moving their world positions. The arrival ring remains restricted to observed ARCore ground.
- Spatial POI labels use named point features already rendered by the map (OpenFreeMap/OSM or compatible style), with distance and collision filtering. At most two supplementary map POIs appear at once; labels are approximate and do not imply visual recognition or visibility through obstacles. Snapshot is cleared after moving 65 m; return to map/reopen camera to refresh. Raster tiles or unavailable map data show no invented POIs.
- **Eksplorasi AR** opens an independent sensor-camera view without a route, requires fresh GPS and orientation, and does not start a navigation service or write a trip. It uses the same map POIs. No extra server or location query is made.
- Optional heading-up 60 m route sketch (off by default) uses the active route geometry and is hidden when position/orientation is uncertain. It is not a full street map. Tap a visible POI while stationary to inspect its map name and straight-line distance.
- ARCore surface/depth support and adaptive contrast remain optional by device. Physical-device testing and expanded v1.19/v1.20 capabilities are still required.

## v1.19.0 — contextual exploration
- Refresh nearby mapped POIs while AR is open after movement (40 m/20 s), or every minute. Existing MapLibre tiles, not a new location-query service.
- Discovery shows a nearby place label when available (not an official boundary), category filter, and stationary POI detail with destination selection. Routing remains online.
- POI symbols are estimated mapped positions, not recognition of physical objects. Weak GPS hides context. Map camera is restored upon closing AR.
- Map texture rendering allows the map to update behind camera; physical-device performance/battery and geospatial alignment require field validation.

## v1.20.0 — neon HUD
- Steady mint-green destination and spatial POI text with a soft shadow, no luminance-based color switching. High-contrast edge fades and condensed status typography.
- Heading-up angular mini map uses visible OpenMapTiles transportation geometry, with active route overlay; no synthetic roads. If roads are unavailable, navigation shows a clearly labeled route schematic and exploration hides the map.
- AR Sandbox is in Settings only, synthetic or selected-route simulation; it is not actual navigation. Physical device performance and AR alignment still require testing.

## v1.21.0 — Android fused/network location

- Display a fresh Android location from GNSS, the fused provider (Google Play services where available), or Android's network provider. Draw the reported horizontal accuracy radius; show the source and uncertainty. Accept map estimates up to 5 km and 120 seconds old; remove expired dots. No random/demo position is supplied.
- Route calculation/navigation requires precise-location permission, a location no older than 30 seconds and reported accuracy of 80 m or better. Background guidance remains stricter (35 m/15 s). AR excludes the network-only provider, requires a newer, more accurate GNSS/fused fix, and remains subject to device/sensor/tracking gates. Fused fixes are not necessarily satellite fixes.
- Turn on device location, Google Location Accuracy, and Wi-Fi; grant Map.AR precise location. A no-GNSS tablet may show its location and still be unable to navigate or display geographically reliable AR. No external receiver is required for estimated map location. Physical-device validation is pending.

## v1.22.0 — manual map destination

- Tap **Pilih di peta** on the map or long-press a map point. Tap again to move the pin; pan/zoom normally. Coordinates are shown in the confirmation sheet. Press **Gunakan titik ini** to commit, or Back/close to cancel and retain the previous selected destination and route.
- Manual destination selection works without location permission or a GNSS fix. Route calculation still requires a recent sufficiently accurate device position and internet. The selected point is a coordinate, not a verified address or access entrance; the online routing service determines the reachable road path. The existing fused/network location behavior from v1.21.0 remains unchanged.
- The red map pin uses a bottom anchor on the selected coordinate, with the same symbol on raster and vector maps. The draft survives activity recreation; a previously calculated route is not submitted again until the user chooses to calculate.

## v1.23.0 — degraded AR guidance

- Ground chevrons require fresh real GNSS, reliable heading and a detected visible surface.
- If grounding fails, a distinct amber screen-fixed arrow can indicate the approximate bearing toward the next route point, only with a recent matched location and reliable compass.
- If the bearing is uncertain, show a known route maneuver symbol (or explicitly labeled last instruction), not a fabricated ground arrow. No route guidance is invented when neither is available.
- This is not indoor routing or a guarantee of walkable surfaces. Physical validation on Xiaomi Pad 7 remains necessary.

## v1.24.0 — Cyberpunk spatial HUD

- Original neon mint (#52FFC0), white, midnight navy and separate amber uncertainty palette; bundled Rajdhani Bold/SemiBold and Inter Regular/Bold (SIL OFL license files included in assets/fonts).
- Large distance typography, compact outline buttons (48dp touch area), heading-driven horizontal compass, angular heading-up mini-map with real road geometry when available, and stable neon landmark label. Camera remains primary; no text outline or explanatory cards.
- Local camera luminance adjusts edge fades and soft label halos, rather than flashing or darkening the landmark name. Ground arrows remain subject to existing tracking/accuracy gates; amber approximate or symbolic fallback remains distinct.
- Phone/tablet sizing evaluated at 360dp and 640dp; physical Xiaomi Pad 7 and outdoor AR validation still required. Mini-map hides on insufficient viewport or unreliable position/orientation. Arrival ring, haptics and depth occlusion retain their existing confidence gates.
- Compass tape is hidden until a recent location and reliable orientation are available; practice mode does not simulate real cardinal heading.

## v1.25.1 — Fixes

- Travel time stops at the first arrival. It kept running while the arrival card was open.
- The map is centred again after the cards settle, both when navigation starts and after a rotation.
  Before, a traveller who stood still could stay off-centre until the next movement.

## v1.25.0 — New look, every screen shape

- Full-height map with floating translucent cards, round controls, Quicksand titles and Inter text (both SIL OFL, bundled). Mint is the route, magenta is the destination only, amber always means an uncertain position. System, light and dark themes remain.
- Home shows Rumah, Kantor, Favorit and Jelajah plus "Rute & perjalanan". Less frequent route actions are under "Lainnya"; no function was removed.
- AR view: compact cards and markers dimmed by half while walking, full details when standing still. An uncertain position is always explained, also while walking. "Anda sudah tiba" shows distance and travel time computed on the device.
- Rounded ground chevrons, a frameless turn arrow close to a turn, a teardrop destination pin and a circular mini-map. The compass tape is now off by default (Pengaturan > Kompas HUD AR).
- Landscape and resizable windows: a side panel from 560dp wide, a bottom card otherwise. Rotating the device keeps the active route. Sensor AR converts the rotation matrix, camera crop and field of view to the current screen rotation.
- Accuracy gates are unchanged: 15 m for ARCore, 30 m for sensor arrows, 30–80 m for the amber approximate arrow, map only beyond that.
- The 3D renderer is still the previous one. Physical checks in landscape on Xiaomi Pad 7 remain necessary.

## v2.0.0 — 3D street view

- Walking arrows, lit path, round turn sign with standing distance digits, destination pin with light beam, arrival rings and the ring at the traveller's feet are real 3D models, drawn by Filament 1.75.0 on a transparent layer over the camera. Models, materials and light are baked by `tools/ar3d` (see its README) and bundled; nothing is downloaded.
- The AR screen has no cards. Compass ribbon and instruction at the top, radar with journey progress at the bottom left, round buttons at the bottom right. The end button asks for confirmation.
- Accuracy gates are unchanged: ARCore up to 15 m, sensor arrows up to 30 m, amber symbol up to 80 m, otherwise the map. With a fix of 15 m or better in sensor mode the traveller is taken to be on the matched route, so arrows start 2 m ahead; with a weaker fix they start beyond the uncertainty. Closed mint ring: good position. Wide dashed amber ring: uncertain position.
- With ARCore, the existing plane, anchor and depth checks still decide where an arrow may stand; Filament only draws it. An arrow behind a nearer surface is hidden as a whole, not partly.
- Needs OpenGL ES 3.0. Older devices, low-memory devices, and devices whose graphics driver fails twice while starting keep the flat drawing. Settings > Tampilan AR 3D turns it off.
- Checked with unit checks, rendered previews and the CI emulator. Not yet checked on a physical device: alignment, frame rate, heat, battery and outdoor readability.

### v2.0.1

- The turn instruction, turn sign, notification and voice stay on the current turn until 3 m before the corner. They used to move to the next step 12 m before it, which hid the turn just when it was needed.

## v2.1.0 — Journal, tabs, position engine

- Personal journal in SQLite (`JournalStore`), on the device only. A place is recorded after three separate readings near the destination; a visit within 50 m of a known place counts as a return visit. Walked distance is progress on the route between positions of 25 m or better; driving and simulation do not count. Weekly distance (from Monday) and new places per month are personal goals that can be changed or turned off. The app asks before the first record; Pengaturan turns the journal off or deletes it.
- The route colour in the 3D view can be mint, magenta or blue. Amber still means an uncertain position. The flat drawing in sensor mode follows it; flat ARCore arrows stay mint.
- Tabs: Peta, Jelajah, Jurnal, Perjalanan. The bottom card has three heights and follows the finger. Favourites, history and journal places are deleted with a swipe to the left (or the screen reader action "Hapus") and can be put back. Lists that load show grey shapes. In the side panel on wide screens the tabs stay at the top.
- Walking position (`PositionEngine`): steps from the accelerometer (no permission needed) and the compass move the position along the route between readings; each reading corrects it by how sure both are. Accuracy gates, off-route detection and arrival limits are unchanged; accuracy and off-route checks use the raw reading. It never moves more than 20 m on steps alone, nor stays further from a reading than that reading's own accuracy (5 m at least). Pengaturan > Penstabil posisi turns it off. Not used for driving or in the background service.
- On the map, arrival now needs three readings near the destination instead of one.
- `PositionChecks` compares the engine with the plain matched position on simulated noisy readings. This is a simulation: step detection, compass quality and the benefit outdoors still need a physical device.

## v2.1.1 — AR text without a dark outline

- Standing 3D digits are drawn without the dark glass behind them.
- Flat text over the camera (instruction, compass tape, names, distances, button labels)
  has only a wide, faint shade. The edge fades at the top and bottom still follow the
  brightness of the camera picture.
- On a graphics chip that is far behind (a picture takes over 0.25 s) the 3D layer pauses
  between pictures, so the screen keeps answering touches.
- The emulator smoke test never reads a stale screen dump, and keeps asking while the
  software-rendered 3D view is too busy to answer.
