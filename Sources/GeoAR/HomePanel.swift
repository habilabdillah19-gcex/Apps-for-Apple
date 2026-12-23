import SwiftUI

/// Shortcuts at the bottom of the start screen.
struct HomePanel: View {
    let book: PlaceBook
    let open: (SavedPlace) -> Void
    let showPlaces: () -> Void
    let showJournal: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            shortcut("Rumah", "house", isSet: book.home != nil) { go(book.home) }
            shortcut("Kantor", "briefcase", isSet: book.work != nil) { go(book.work) }
            shortcut("Favorit", "star", isSet: true, action: showPlaces)
            shortcut("Jurnal", "book", isSet: true, action: showJournal)
        }
        .padding(.vertical, 16)
        .padding(.horizontal, 12)
        .glassCard()
        .padding(12)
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
