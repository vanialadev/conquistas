import SwiftUI
import Shared

extension Color {
    static let ink = Color(argb: 0xFF231F20)
    static let soft = Color(argb: 0xFFF0EEEE)
    static let success = Color(argb: 0xFF72A797)

    init(argb: Int64) {
        self.init(red: Double((argb >> 16) & 0xFF) / 255,
                  green: Double((argb >> 8) & 0xFF) / 255,
                  blue: Double(argb & 0xFF) / 255)
    }
}

struct Screen<Content: View>: View {
    let title: String
    @ViewBuilder let content: Content

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) { content }
                .padding(.horizontal, 24)
                .padding(.vertical, 8)
        }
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
        .padding(14)
        .background(Color.soft, in: RoundedRectangle(cornerRadius: 12))
    }
}

struct MainButton: View {
    let title: String
    var color: Color = .ink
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
            Text(title).fontWeight(.semibold).frame(maxWidth: .infinity).padding(.vertical, 6)
        }
        .buttonStyle(.borderedProminent)
        .buttonBorderShape(.capsule)
        .tint(color)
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
    var color: Color = .soft
    var body: some View {
        Text(verbatim: text)
            .font(.subheadline)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(color, in: RoundedRectangle(cornerRadius: 12))
    }
}

struct ErrorText: View {
    let message: String?
    var body: some View {
        if let message { Text(message).foregroundStyle(.red) }
    }
}
