import SwiftUI

/// Short confirmation that can take back the last change.
struct Toast: Identifiable {
    let id = UUID()
    let text: String
    var undo: (() -> Void)?
}

private struct ToastModifier: ViewModifier {
    @Binding var toast: Toast?

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let toast {
                    HStack(spacing: 12) {
                        Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.mint)
                        Text(toast.text).font(Theme.body(15)).lineLimit(2)
                        Spacer(minLength: 0)
                        if let undo = toast.undo {
                            Button("Urungkan") {
                                undo()
                                self.toast = nil
                            }
                            .font(Theme.body(15, bold: true))
                            .foregroundStyle(Theme.mint)
                            .frame(minHeight: 44)
                        }
                    }
                    .foregroundStyle(Theme.text)
                    .padding(.horizontal, 18)
                    .frame(minHeight: 52)
                    .glassCard(radius: 26)
                    .frame(maxWidth: 460)
                    .padding(12)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .task(id: toast.id) {
                        UIAccessibility.post(notification: .announcement, argument: toast.text)
                        try? await Task.sleep(for: .seconds(5))
                        if !Task.isCancelled { self.toast = nil }
                    }
                }
            }
            .animation(.easeOut(duration: 0.25), value: toast?.id)
    }
}

/// Grey shapes in the place of text that is still loading.
struct Skeleton: View {
    var rows = 3
    @State private var dim = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            ForEach(0..<rows, id: \.self) { row in
                VStack(alignment: .leading, spacing: 8) {
                    bar(width: row.isMultiple(of: 2) ? 190 : 150, height: 15)
                    bar(width: row.isMultiple(of: 2) ? 240 : 210, height: 11)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .opacity(dim ? 0.45 : 1)
        .onAppear {
            guard !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 0.8).repeatForever(autoreverses: true)) { dim = true }
        }
        .accessibilityElement()
        .accessibilityLabel("Memuat")
    }

    private func bar(width: CGFloat, height: CGFloat) -> some View {
        Capsule().fill(Theme.text.opacity(0.22)).frame(width: width, height: height)
    }
}

extension View {
    func toast(_ toast: Binding<Toast?>) -> some View { modifier(ToastModifier(toast: toast)) }
}
