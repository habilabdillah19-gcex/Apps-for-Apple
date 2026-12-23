import MapKit
import SwiftUI

// Text and round controls over the camera, without cards. The middle belongs to the street.

extension View {
    /// Keeps text without a card readable over a bright street. The shade is wide and soft, so letters get no outline.
    func overStreet() -> some View {
        shadow(color: Theme.ink.opacity(0.45), radius: 14)
    }
}

/// Darkens the edges behind the text.
struct ARFades: View {
    var body: some View {
        VStack(spacing: 0) {
            LinearGradient(colors: [Theme.ink.opacity(0.72), .clear], startPoint: .top, endPoint: .bottom).frame(maxHeight: 230)
            Spacer(minLength: 0)
            LinearGradient(colors: [.clear, Theme.ink.opacity(0.78)], startPoint: .top, endPoint: .bottom).frame(maxHeight: 250)
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// Strip of compass directions with the camera's heading in the middle.
struct CompassTape: View {
    let heading: Int
    let color: Color
    /// Bearing to the destination, shown as a dot.
    var destination: Double?
    private static let names = ["U", "TL", "T", "TG", "S", "BD", "B", "BL"]

    var body: some View {
        Canvas { context, size in
            let middle = size.width / 2, unit = min(middle, 330) / 54
            for bearing in stride(from: 0, to: 360, by: 5) {
                let delta = ARGuide.wrap(Double(bearing - heading))
                guard abs(delta) <= 52, abs(delta) >= (bearing % 45 == 0 ? 13 : 9) else { continue }
                var tick = context
                tick.opacity = max(0.25, 1 - pow(abs(delta) / 52, 2) * 0.75)
                let x = middle + delta * unit
                if bearing % 45 == 0 {
                    tick.draw(Text(Self.names[bearing / 45]).font(Theme.title(16)).foregroundStyle(Color.white), at: CGPoint(x: x, y: 13))
                } else {
                    let strong = bearing % 15 == 0, height: CGFloat = strong ? 10 : 5
                    let line = CGRect(x: x - 1.25, y: 13 - height / 2, width: 2.5, height: height)
                    tick.fill(Path(roundedRect: line, cornerRadius: 1.25), with: .color(.white))
                }
            }
            context.draw(Text("\(heading)°").font(Theme.title(20)).foregroundStyle(color), at: CGPoint(x: middle, y: 13))
            var mark = Path()
            mark.move(to: CGPoint(x: middle - 8, y: 33))
            mark.addLine(to: CGPoint(x: middle, y: 28))
            mark.addLine(to: CGPoint(x: middle + 8, y: 33))
            context.stroke(mark, with: .color(color), style: StrokeStyle(lineWidth: 3.5, lineCap: .round, lineJoin: .round))
            if let destination {
                let delta = ARGuide.wrap(destination - Double(heading))
                // Outside the strip the dot waits at the edge on the shorter side to turn to.
                let shown = CGFloat(max(-52, min(52, delta)))
                let dot = CGRect(x: middle + shown * unit - 5, y: 26, width: 10, height: 10)
                context.fill(Path(ellipseIn: dot.insetBy(dx: -2, dy: -2)), with: .color(Theme.ink))
                context.fill(Path(ellipseIn: dot), with: .color(Theme.arMagenta))
            }
        }
        .frame(height: 40)
        .frame(maxWidth: 660)
        .overStreet()
        .accessibilityElement()
        .accessibilityLabel("Kompas")
        .accessibilityValue(value)
    }

    private var value: String {
        let facing = "\(heading) derajat, \(Self.names[((heading + 22) / 45) % 8])"
        guard let destination else { return facing }
        let delta = Int(ARGuide.wrap(destination - Double(heading)).rounded())
        return facing + (abs(delta) < 10 ? ", tujuan lurus di depan" : ", tujuan \(abs(delta)) derajat ke \(delta < 0 ? "kiri" : "kanan")")
    }
}

/// Round control with its name below it. The main one is larger and filled.
struct AROrb: View {
    let symbol: String
    let title: String
    var main = false

    var body: some View {
        VStack(spacing: 4) {
            Image(systemName: symbol)
                .font(.system(size: main ? 26 : 20, weight: .bold))
                .foregroundStyle(main ? Theme.ink : .white)
                .frame(width: main ? 72 : 56, height: main ? 72 : 56)
                .background(main ? Theme.arMint : Theme.ink.opacity(0.5), in: Circle())
                .overlay { if !main { Circle().strokeBorder(Theme.arMint.opacity(0.7), lineWidth: 2.4) } }
            Text(title).font(Theme.body(13, bold: true, relativeTo: .footnote)).foregroundStyle(.white).lineLimit(1).overStreet()
        }
        .frame(minWidth: 64)
        .contentShape(Rectangle())
    }
}

/// Badge for an uncertain position: the approximate direction, turned relative to the camera.
struct ARApproximateBadge: View {
    let angle: Double
    let accuracy: Double?

    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: "arrow.up")
                .font(.system(size: 62, weight: .heavy))
                .rotationEffect(.degrees(angle))
                .frame(width: 124, height: 124)
                .background(Theme.ink.opacity(0.82), in: Circle())
                .overlay(Circle().strokeBorder(lineWidth: 5))
                .padding(8)
                .overlay(Circle().strokeBorder(lineWidth: 1.5).opacity(0.8))
            if let accuracy {
                Text("±\(Int(accuracy.rounded())) m").font(Theme.title(40, relativeTo: .largeTitle))
            }
            Text("Arah perkiraan. Lihat peta untuk jalur sebenarnya.")
                .font(Theme.body(14, bold: true, relativeTo: .footnote))
                .foregroundStyle(.white)
                .multilineTextAlignment(.center)
        }
        .foregroundStyle(Theme.yellow)
        .overStreet()
        .padding(.horizontal, 32)
        .accessibilityElement(children: .combine)
    }
}

/// Map around the user inside a ring that fills with the trip. Shows the percentage while the position is uncertain.
struct ARRadar: View {
    let route: MKRoute?
    let progress: Double
    let certain: Bool
    let size: CGFloat

    var body: some View {
        let color = certain ? Theme.arMint : Theme.yellow
        ZStack {
            Circle().fill(Theme.ink.opacity(0.6))
            if certain, let route {
                Map(initialPosition: .userLocation(followsHeading: true, fallback: .automatic),
                    bounds: MapCameraBounds(maximumDistance: 500), interactionModes: []) {
                    UserAnnotation()
                    MapPolyline(route.polyline).stroke(Theme.arMint, lineWidth: 5)
                }
                .mapControlVisibility(.hidden)
                .clipShape(Circle())
                .padding(8)
            } else {
                Text("\(Int(progress * 100))%").font(Theme.title(22)).foregroundStyle(color)
            }
            Circle().stroke(Color.white.opacity(0.28), lineWidth: 5).padding(2.5)
            Circle().trim(from: 0, to: progress)
                .stroke(color, style: StrokeStyle(lineWidth: 5, lineCap: .round))
                .rotationEffect(.degrees(-90))
                .padding(2.5)
        }
        .frame(width: size, height: size)
        .allowsHitTesting(false)
        .accessibilityElement()
        .accessibilityLabel("Kemajuan perjalanan")
        .accessibilityValue("\(Int(progress * 100)) persen")
    }
}

/// What the camera view shows and can do besides the 3D scene.
struct ARHudContent {
    var destination: String
    var route: MKRoute?
    var accuracy: Double?
    /// Fewer controls while walking.
    var compact: Bool
    var messages: [String]
    var distance: Double
    var duration: TimeInterval
    /// Meters between the end of the route and the destination itself.
    var gap: Double
    var inJournal: Bool
    var mode = TravelMode.walking
    /// Expected speed on this route in m/s, for vehicles.
    var pace: Double?
    var showMap: () -> Void
    var keepWalking: () -> Void
    var end: () -> Void
    var done: () -> Void
    /// Goes on to the next stop of the trip plan.
    var next: (() -> Void)?
}

struct ARHud: View {
    @ObservedObject var navigation: NavigationSession
    @ObservedObject var controller: ARRouteController
    let trip: ARTrip
    let content: ARHudContent
    @Environment(\.verticalSizeClass) private var height
    @State private var asksToEnd = false

    private var arrived: Bool { navigation.phase == .arrived }
    private var driving: Bool { content.mode == .driving }
    private var certain: Bool { navigation.phase == .guiding && controller.mode == (driving ? .driving : .full) }
    private var progress: Double { navigation.total > 0 ? min(1, max(0, navigation.covered / navigation.total)) : 0 }

    var body: some View {
        VStack(spacing: 0) {
            if arrived { arrivalTop } else { top }
            Spacer(minLength: 0)
            if arrived { arrivalBottom } else { bottom }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .foregroundStyle(.white)
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .confirmationDialog("Akhiri navigasi?", isPresented: $asksToEnd, titleVisibility: .visible) {
            Button("Akhiri", role: .destructive, action: content.end)
            Button("Lanjut", role: .cancel) {}
        }
    }

    // MARK: Guidance

    private var top: some View {
        VStack(spacing: 6) {
            if let heading = controller.heading {
                CompassTape(heading: heading, color: certain ? Theme.arMint : Theme.yellow,
                            destination: navigation.phase == .guiding ? destinationBearing : nil)
            }
            VStack(spacing: 4) {
                Text(navigation.phase == .guiding ? navigation.nextInstruction ?? "Menuju tujuan" : navigation.instruction)
                    .font(Theme.title(height == .compact ? 19 : 22))
                    .foregroundStyle(navigation.phase == .guiding ? .white : Theme.yellow)
                    .lineLimit(2)
                    .minimumScaleFactor(0.8)
                if let distance = distanceText {
                    Text(distance).font(Theme.title(34, relativeTo: .largeTitle)).foregroundStyle(Theme.arMint)
                }
            }
            .accessibilityElement(children: .combine)
            if navigation.phase == .guiding, case .unavailable(let reason) = controller.mode { note(reason) }
            ForEach(content.messages, id: \.self) { note($0) }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .overStreet()
    }

    private var destinationBearing: Double? {
        #if targetEnvironment(simulator)
        if let bearing = controller.photoBearing { return bearing }
        #endif
        return trip.position.map { ARGuide.bearing($0, trip.destination) }
    }

    private func note(_ text: String) -> some View {
        Text(text).font(Theme.body(14, bold: true, relativeTo: .footnote)).foregroundStyle(Theme.yellow)
    }

    /// Left out while the same number is visible in the street, at the turn or above the pin.
    private var distanceText: String? {
        guard navigation.phase == .guiding, let distance = navigation.distanceToNext ?? navigation.remaining else { return nil }
        let isSeen = navigation.distanceToNext == nil
            ? controller.labels.contains { $0.isDestination && !$0.isFar } : controller.showsSign
        return certain && isSeen ? nil : TravelFormat.distance(distance)
    }

    private var bottom: some View {
        VStack(spacing: 10) {
            HStack(alignment: .bottom, spacing: 12) {
                ARRadar(route: content.route, progress: progress, certain: certain, size: height == .compact ? 92 : 108)
                VStack(alignment: .leading, spacing: 3) {
                    Text(navigation.remaining.map { "\(TravelFormat.distance($0)) lagi" } ?? "Memeriksa posisi…")
                        .font(Theme.title(23))
                        .lineLimit(2)
                        .minimumScaleFactor(0.7)
                    Text(details).font(Theme.body(13, bold: true, relativeTo: .footnote)).lineLimit(2)
                    Text(content.destination).font(Theme.title(14, relativeTo: .footnote)).foregroundStyle(ARHud.pink).lineLimit(1)
                }
                .overStreet()
                .frame(minHeight: height == .compact ? 92 : 108)
                Spacer(minLength: 0)
                controls
            }
            caution(driving ? "Pasang HP di dudukan. Jangan sentuh layar saat berkendara." : "Posisi AR adalah perkiraan. Perhatikan jalan dan sekitar.")
        }
    }

    static let pink = Color(red: 1, green: 0.61, blue: 0.75)

    /// On foot about 4.5 km per hour, the usual pace on a sidewalk.
    private var details: String {
        var parts: [String] = []
        if let remaining = navigation.remaining { parts.append("±\(TravelFormat.duration(remaining / (driving ? max(1, content.pace ?? 8) : 1.25)))") }
        if let accuracy = content.accuracy, accuracy >= 0 { parts.append("GPS ±\(Int(accuracy.rounded())) m") }
        return parts.joined(separator: " · ")
    }

    @ViewBuilder private var controls: some View {
        let layout = height == .compact ? AnyLayout(HStackLayout(alignment: .bottom, spacing: 12)) : AnyLayout(VStackLayout(spacing: 12))
        layout {
            if !content.compact {
                Button { asksToEnd = true } label: { AROrb(symbol: "xmark", title: "Akhiri") }
                    .accessibilityLabel("Akhiri navigasi")
            }
            // With an uncertain position the map is the better guide, so it becomes the main control.
            Button(action: content.showMap) { AROrb(symbol: "map", title: "Peta", main: !certain) }
                .accessibilityLabel("Kembali ke peta")
            if !content.compact, certain {
                Button(action: content.keepWalking) { AROrb(symbol: "chevron.up.2", title: "Lanjut", main: true) }
                    .accessibilityLabel("Lanjut jalan")
            }
        }
        .buttonStyle(.plain)
    }

    private func caution(_ text: String) -> some View {
        Text(text)
            .font(Theme.body(12, bold: true, relativeTo: .caption))
            .multilineTextAlignment(.center)
            .overStreet()
    }

    // MARK: Arrival

    private var arrivalTop: some View {
        VStack(spacing: 4) {
            Text(content.gap > 60 ? "Rute berakhir di sini" : "Anda sudah tiba")
                .font(Theme.title(36, relativeTo: .largeTitle))
                .accessibilityAddTraits(.isHeader)
            Text(content.destination).font(Theme.title(22)).foregroundStyle(ARHud.pink).lineLimit(2)
            if content.gap > 60 { note("Tujuan masih sekitar \(TravelFormat.distance(content.gap)) garis lurus dari ujung jalan ini.") }
        }
        .minimumScaleFactor(0.7)
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .padding(.top, 12)
        .overStreet()
    }

    private var arrivalBottom: some View {
        VStack(spacing: 14) {
            HStack(spacing: 40) {
                figure(TravelFormat.distance(content.distance), driving ? "naik kendaraan" : "jalan kaki")
                figure(TravelFormat.duration(content.duration), "waktu tempuh")
            }
            if content.inJournal {
                Text("Tersimpan di jurnal").font(Theme.body(15, bold: true)).overStreet()
            }
            HStack(alignment: .bottom, spacing: 28) {
                Button(action: content.showMap) { AROrb(symbol: "map", title: "Peta") }.accessibilityLabel("Kembali ke peta")
                Button(action: content.done) { AROrb(symbol: "checkmark", title: "Selesai", main: content.next == nil) }.accessibilityLabel("Selesai")
                if let next = content.next {
                    Button(action: next) { AROrb(symbol: "arrow.right", title: "Berikutnya", main: true) }.accessibilityLabel("Lanjut ke titik berikutnya")
                }
            }
            .buttonStyle(.plain)
            caution("Titik tujuan dari peta. Periksa pintu masuk dan keadaan sekitar.")
        }
    }

    private func figure(_ value: String, _ caption: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(Theme.title(26))
            Text(caption).font(Theme.body(13, bold: true, relativeTo: .footnote)).foregroundStyle(Theme.arMint)
        }
        .overStreet()
        .accessibilityElement(children: .combine)
    }
}
