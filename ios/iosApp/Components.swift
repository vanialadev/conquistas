import SwiftUI
import Shared

extension Color {
    init(argb: Int64) {
        self.init(red: Double((argb >> 16) & 0xFF) / 255,
                  green: Double((argb >> 8) & 0xFF) / 255,
                  blue: Double(argb & 0xFF) / 255)
    }
}

/// Tela padrão do iOS: lista agrupada com título grande, nas cores do tema.
struct Screen<Content: View>: View {
    @EnvironmentObject private var session: Session
    let title: String
    @ViewBuilder let content: Content

    var body: some View {
        List {
            Group { content }
                .listRowBackground(session.theme.palette.card)
        }
        .scrollContentBackground(.hidden)
        .background(session.theme.palette.background)
        .navigationTitle(title)
        .scrollDismissesKeyboard(.interactively)
    }
}

struct Field: View {
    let label: String
    @Binding var text: String
    var secure = false
    var keyboard: UIKeyboardType = .default

    var body: some View {
        Group {
            if secure { SecureField(label, text: $text) } else { TextField(label, text: $text) }
        }
        .keyboardType(keyboard)
        .textInputAutocapitalization(keyboard == .emailAddress ? .never : .sentences)
        .autocorrectionDisabled()
    }
}

/// Linha de ação principal de um formulário.
struct MainButton: View {
    let title: String
    let action: () async -> Void
    @State private var busy = false

    var body: some View {
        Button {
            busy = true
            Task { @MainActor in
                await action()
                busy = false
            }
        } label: {
            HStack(spacing: 8) {
                if busy { ProgressView() }
                Text(title).fontWeight(.semibold)
            }
            .frame(maxWidth: .infinity)
        }
        .disabled(busy)
    }
}

struct Hint: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Text(text).font(.subheadline).foregroundStyle(.secondary) }
}

struct Note: View {
    let text: String
    var body: some View {
        Text(verbatim: text).font(.footnote).foregroundStyle(.secondary)
    }
}

struct ErrorText: View {
    let message: String?
    var body: some View {
        if let message { Text(message).foregroundStyle(.red) }
    }
}
