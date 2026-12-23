import SwiftUI

/// Shortcuts at the bottom of the start screen.
struct HomePanel: View {
    let book: PlaceBook
    /// Trip that was still running when the app closed.
    let unfinished: SavedPlace?
    let resume: () -> Void
    let discard: () -> Void
    let open: (SavedPlace) -> Void
    let showPlaces: () -> Void
    let explore: () -> Void
    let showJournal: () -> Void

    var body: some View {
        VStack(spacing: 14) {
            if let unfinished {
                HStack(spacing: 8) {
                    Button("Lanjutkan ke \(unfinished.name)", action: resume)
                        .buttonStyle(PrimaryButtonStyle())
                        .lineLimit(1)
                    Button(action: discard) {
                        Image(systemName: "xmark").font(.system(size: 16, weight: .bold))
                            .foregroundStyle(Theme.text).frame(width: 48, height: 48)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Hapus perjalanan terakhir")
                }
            }
            shortcuts
        }
        .padding(.vertical, 16)
        .padding(.horizontal, 12)
        .glassCard()
        .padding(12)
    }

    private var shortcuts: some View {
        HStack(alignment: .top, spacing: 4) {
            shortcut("Rumah", "house", isSet: book.home != nil) { go(book.home) }
            shortcut("Kantor", "briefcase", isSet: book.work != nil) { go(book.work) }
            shortcut("Favorit", "star", isSet: true, action: showPlaces)
            if ARRouteController.isSupported { shortcut("Jelajah", "binoculars", isSet: true, action: explore) }
            shortcut("Jurnal", "book", isSet: true, action: showJournal)
        }
    }

    // An unset shortcut opens the list, which explains how to set it.
    private func go(_ place: SavedPlace?) {
        if let place { open(place) } else { showPlaces() }
    }

    private func shortcut(_ title: String, _ symbol: String, isSet: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(systemName: symbol)
                    .font(.system(size: 20, weight: .medium))
                    .foregroundStyle(Theme.mint)
                    .frame(width: 48, height: 48)
                    .background(Theme.mint.opacity(0.16), in: Circle())
                    .opacity(isSet ? 1 : 0.6)
                Text(isSet ? title : "Atur \(title)")
                    .font(Theme.body(13, relativeTo: .footnote))
                    .foregroundStyle(Theme.text)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
