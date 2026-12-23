import SwiftUI

/// Next maneuver, shown at the top while navigating.
struct ManeuverCard: View {
    @ObservedObject var navigation: NavigationSession
    let accuracy: Double?

    private var guiding: Bool { navigation.phase == .guiding }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if guiding {
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    if let distance = navigation.distanceToNext ?? navigation.remaining {
                        Text(TravelFormat.distance(distance))
                            .font(Theme.title(46, relativeTo: .largeTitle))
                            .foregroundStyle(Theme.mint)
                            .lineLimit(1)
                            .minimumScaleFactor(0.6)
                    }
                    Spacer(minLength: 0)
                    if let accuracy {
                        Text("GPS ±\(Int(accuracy.rounded())) m · perkiraan")
                            .font(Theme.body(13, bold: true, relativeTo: .footnote))
                            .foregroundStyle(Theme.yellow)
                    }
                }
                Text(navigation.nextInstruction ?? "Menuju tujuan")
                    .font(Theme.body(17, bold: true, relativeTo: .headline))
            } else {
                HStack(spacing: 12) {
                    if navigation.phase == .rerouting {
                        ProgressView().tint(Theme.yellow)
                    } else {
                        Image(systemName: navigation.phase == .waiting ? "location.slash" : "exclamationmark.triangle")
                            .foregroundStyle(Theme.yellow)
                    }
                    Text(navigation.instruction)
                        .font(Theme.title(20, relativeTo: .title3))
                        .foregroundStyle(Theme.yellow)
                }
            }
        }
        .foregroundStyle(Theme.text)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 20)
        .padding(.vertical, 14)
        .glassCard()
        .accessibilityElement(children: .combine)
    }
}

struct NavigationCard: View {
    @ObservedObject var navigation: NavigationSession
    let destination: String
    /// Nil when AR is not offered, such as when driving.
    let openAR: (() -> Void)?
    let reroute: () -> Void
    let end: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    if let remaining = navigation.remaining {
                        Text("\(TravelFormat.distance(remaining)) lagi")
                            .font(Theme.title(24))
                            .lineLimit(1)
                            .minimumScaleFactor(0.6)
                    }
                    Text(destination).font(Theme.body()).lineLimit(2)
                }
                Spacer(minLength: 0)
                if let openAR {
                    Button("AR", action: openAR)
                        .buttonStyle(SecondaryButtonStyle(color: Theme.mint))
                        .accessibilityLabel("Buka kamera AR")
                }
                Button { navigation.voiceEnabled.toggle() } label: {
                    Image(systemName: navigation.voiceEnabled ? "speaker.wave.2.fill" : "speaker.slash.fill")
                        .foregroundStyle(navigation.voiceEnabled ? Theme.mint : Theme.text)
                        .frame(width: 48, height: 48)
                        .background(Theme.text.opacity(0.18), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(navigation.voiceEnabled ? "Matikan suara" : "Aktifkan suara")
                Button("Akhiri", action: end)
                    .buttonStyle(SecondaryButtonStyle(color: Theme.danger))
                    .accessibilityLabel("Akhiri navigasi")
            }
            if let remaining = navigation.remaining, navigation.total > 0 {
                ProgressView(value: min(1, max(0, 1 - remaining / navigation.total)))
                    .tint(Theme.mint)
                    .accessibilityLabel("Kemajuan perjalanan")
            }
            if navigation.phase == .uncertain || navigation.phase == .offRoute {
                Button("Hitung ulang rute", action: reroute).buttonStyle(PrimaryButtonStyle())
            }
            Text("Ikuti rambu dan kondisi jalan.")
                .font(Theme.body(12, relativeTo: .caption))
                .foregroundStyle(Theme.text.opacity(0.8))
        }
        .foregroundStyle(Theme.text)
        .padding(.horizontal, 20)
        .padding(.vertical, 16)
        .glassCard()
        .padding(12)
    }
}

struct ArrivalCard: View {
    let destination: String
    /// Meters between the end of the route and the destination itself.
    let gap: Double
    let distance: Double
    let duration: TimeInterval
    let mode: TravelMode
    /// Nil when the trip is not in the journal.
    let journalNote: String?
    let openJournal: () -> Void
    /// Next stop of the trip plan.
    let next: SavedPlace?
    let openNext: (SavedPlace) -> Void
    let isPractice: Bool
    let done: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 2) {
                Text(isPractice ? "Simulasi selesai" : gap > 60 ? "Rute berakhir di sini" : "Anda sudah tiba").font(Theme.body())
                Text(destination)
                    .font(Theme.title(30, relativeTo: .title))
                    .lineLimit(3)
                    .minimumScaleFactor(0.7)
                    .accessibilityAddTraits(.isHeader)
                if gap > 60 {
                    Text("Tujuan masih sekitar \(TravelFormat.distance(gap)) garis lurus dari ujung jalan ini.")
                        .font(Theme.body())
                        .foregroundStyle(Theme.yellow)
                }
            }
            HStack(alignment: .top, spacing: 12) {
                figure(TravelFormat.distance(distance), mode == .walking ? "jalan kaki" : "naik mobil")
                figure(TravelFormat.duration(duration), "waktu tempuh")
            }
            if let journalNote {
                Button(action: openJournal) {
                    HStack(spacing: 12) {
                        Image(systemName: "checkmark")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(Theme.mint)
                            .frame(width: 48, height: 48)
                            .background(Theme.mint.opacity(0.16), in: Circle())
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Tersimpan di jurnal").font(Theme.body(15, bold: true))
                            Text(journalNote).font(Theme.body(13, relativeTo: .footnote))
                        }
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right")
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            if let next {
                Button("Lanjut ke \(next.name)") { openNext(next) }.buttonStyle(PrimaryButtonStyle()).lineLimit(1)
                Button("Selesai", action: done).buttonStyle(SecondaryButtonStyle()).frame(maxWidth: .infinity)
            } else {
                Button("Selesai", action: done).buttonStyle(PrimaryButtonStyle())
            }
        }
        .foregroundStyle(Theme.text)
        .padding(20)
        .glassCard()
        .padding(12)
    }

    private func figure(_ value: String, _ caption: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value).font(Theme.title(26)).foregroundStyle(Theme.mint)
            Text(caption).font(Theme.body(14, relativeTo: .subheadline))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}
