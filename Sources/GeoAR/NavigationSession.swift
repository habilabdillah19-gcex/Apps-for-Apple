import AVFoundation
import Combine
import CoreLocation
import Foundation
import MapKit

@MainActor
final class NavigationSession: ObservableObject {
    enum Phase: Equatable { case idle, waiting, guiding, uncertain, offRoute, rerouting, arrived }
    @Published private(set) var phase: Phase = .idle
    @Published private(set) var instruction = ""
    @Published private(set) var nextInstruction: String?
    @Published private(set) var distanceToNext: Double?
    @Published private(set) var remaining: Double?
    @Published var voiceEnabled = false {
        didSet {
            if !voiceEnabled { silence() }
            else if phase == .guiding { speak(instruction) }
        }
    }
    private(set) var geometry = RouteProgress(segments: [])
    /// Changes with every new route, because each one has its own local origin.
    private(set) var routeID = UUID()
    private(set) var frame = LocalFrame(MKMapPoint(x: 0, y: 0))
    private var labels: [Int: String] = [:]
    private var stepEnds: [Int: Double] = [:]
    private var lastStep: Int?
    private(set) var progress: Double?
    private var lastTimestamp: Date?
    private var lastMatchTimestamp: Date?
    private var misses = 0
    private var arrivalSamples = 0
    private var spokenStep: Int?
    private var spokenUpcoming: Int?
    private let speech = SpeechOutput()

    var isActive: Bool { phase != .idle }
    /// Length of the current route and the distance matched along it so far, in meters.
    var total: Double { geometry.total }
    var covered: Double { progress ?? 0 }

    @discardableResult
    func start(route: MKRoute) -> Bool {
        stop()
        guard route.polyline.pointCount > 0 else { return false }
        let first = route.polyline.points()[0]
        frame = LocalFrame(first)
        routeID = UUID()
        var segments: [RouteSegment] = []
        var offset = 0.0
        for (index, step) in route.steps.enumerated() {
            let points = step.polyline.points()
            guard step.polyline.pointCount >= 2 else { continue }
            let label = step.instructions.trimmingCharacters(in: .whitespacesAndNewlines)
            labels[index] = label.isEmpty ? "Ikuti rute" : label
            let stepOffset = offset
            for i in 0..<(step.polyline.pointCount - 1) {
                let start = metric(points[i])
                let end = metric(points[i + 1])
                let segment = RouteSegment(start: start, end: end, offset: offset, step: index)
                guard segment.length > 0.01 else { continue }
                segments.append(segment)
                offset += segment.length
            }
            if offset > stepOffset {
                stepEnds[index] = offset
                lastStep = index
            }
        }
        guard !segments.isEmpty, offset.isFinite, frame.scale.isFinite, frame.scale > 0 else { return false }
        geometry = RouteProgress(segments: segments)
        remaining = geometry.total
        instruction = "Menunggu GPS akurat"
        phase = .waiting
        return true
    }

    func update(_ location: CLLocation?, now: Date = Date()) {
        guard phase != .idle, phase != .arrived, phase != .rerouting else { return }
        guard let location, abs(location.timestamp.timeIntervalSince(now)) < 12,
              location.horizontalAccuracy >= 0, location.horizontalAccuracy <= 35 else {
            misses = 0
            arrivalSamples = 0
            pause(.waiting, "Menunggu GPS akurat")
            return
        }
        guard lastTimestamp.map({ location.timestamp > $0 }) ?? true else { return }
        lastTimestamp = location.timestamp
        let point = metric(MKMapPoint(location.coordinate))
        let elapsed = lastMatchTimestamp.map { max(0, location.timestamp.timeIntervalSince($0)) } ?? 0
        // Bound the forward search to reduce false matches on looped routes.
        let lookAhead = progress == nil ? 250 : min(600, max(100, 40 * elapsed + 70))
        guard let match = geometry.match(point, previous: progress, lookAhead: lookAhead) else {
            pause(.uncertain, "Posisi rute belum pasti")
            return
        }
        let offThreshold = max(45, 2 * location.horizontalAccuracy)
        if match.distance > offThreshold {
            misses += 1
            arrivalSamples = 0
            pause(misses >= 3 ? .offRoute : .uncertain,
                  misses >= 3 ? "Anda mungkin keluar dari rute" : "Memeriksa posisi rute")
            return
        }
        misses = 0
        if match.distance > max(22, location.horizontalAccuracy) ||
            (progress.map { match.progress < $0 - 30 } ?? false) {
            arrivalSamples = 0
            pause(.uncertain, "Posisi rute belum pasti")
            return
        }
        lastMatchTimestamp = location.timestamp
        progress = max(progress ?? 0, match.progress)
        let along = progress ?? match.progress
        let tolerance = min(30, max(12, location.horizontalAccuracy))
        if geometry.isNearEnd(match, point: point, tolerance: tolerance) {
            arrivalSamples += 1
            if arrivalSamples >= 2 {
                phase = .arrived
                instruction = "Anda berada dekat tujuan"
                remaining = 0
                nextInstruction = nil
                distanceToNext = nil
                speak(instruction)
                return
            }
        } else { arrivalSamples = 0 }

        let step = geometry.segments.last(where: { $0.offset <= along })?.step ?? match.step
        phase = .guiding
        instruction = labels[step] ?? "Ikuti rute"
        remaining = max(0, geometry.total - along)
        // MapKit describes the maneuver at the END of each step, so the current step
        // holds the next turn. The last one only says that the destination is there.
        if step != lastStep, let end = stepEnds[step] {
            let distance = max(0, end - along)
            nextInstruction = labels[step]
            distanceToNext = distance
            if distance <= 100 {
                if spokenUpcoming != step { announce(instruction, in: distance) }
                spokenUpcoming = step
            } else if spokenStep != step { announce(instruction, in: distance) }
        } else {
            nextInstruction = nil
            distanceToNext = nil
            instruction = "Menuju tujuan"
            if spokenStep != step { speak(instruction) }
        }
        spokenStep = step
    }

    private func announce(_ text: String, in distance: Double) {
        guard text != "Ikuti rute" else { return }
        speak(distance < 15 ? text : "Dalam \(TravelFormat.spoken(distance)), \(text)")
    }

    /// A coordinate in the same local plane as `geometry`.
    func local(_ coordinate: CLLocationCoordinate2D) -> RoutePoint { metric(MKMapPoint(coordinate)) }

    func beginRerouting() { pause(.rerouting, "Menghitung ulang rute…") }

    /// Resume the old route, keeping its geometry and progress, when no new route could be loaded.
    func rerouteFailed() {
        guard phase == .rerouting else { return }
        pause(.offRoute, "Rute baru belum tersedia. Kembali ke rute semula jika aman.")
    }

    func stop() {
        silence()
        phase = .idle
        instruction = ""
        nextInstruction = nil
        distanceToNext = nil
        remaining = nil
        geometry = RouteProgress(segments: [])
        labels = [:]
        stepEnds = [:]
        lastStep = nil
        progress = nil
        lastTimestamp = nil
        lastMatchTimestamp = nil
        misses = 0
        arrivalSamples = 0
        spokenStep = nil
        spokenUpcoming = nil
    }

    private func metric(_ point: MKMapPoint) -> RoutePoint { frame.point(point) }

    private func pause(_ phase: Phase, _ message: String) {
        if self.phase != phase { silence() }
        self.phase = phase
        instruction = message
        nextInstruction = nil
        distanceToNext = nil
        remaining = nil
    }

    private func silence() { speech.stop() }
    private func speak(_ text: String) {
        guard voiceEnabled, !text.isEmpty else { return }
        silence()
        speech.speak(text)
    }
}

/// Speaks over music, also with the screen locked, and lets the music return afterward.
private final class SpeechOutput: NSObject, AVSpeechSynthesizerDelegate {
    private let synthesizer = AVSpeechSynthesizer()

    override init() {
        super.init()
        synthesizer.delegate = self
    }

    func speak(_ text: String) {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .voicePrompt, options: [.duckOthers, .interruptSpokenAudioAndMixWithOthers])
        try? session.setActive(true)
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = AVSpeechSynthesisVoice(language: "id-ID")
        synthesizer.speak(utterance)
    }

    func stop() {
        guard synthesizer.isSpeaking else { return }
        synthesizer.stopSpeaking(at: .immediate)
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) { release() }
    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) { release() }

    private func release() {
        guard !synthesizer.isSpeaking else { return }
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}

