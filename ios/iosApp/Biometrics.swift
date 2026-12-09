import SwiftUI
import LocalAuthentication

enum Biometrics {
    private static var context: LAContext? {
        let context = LAContext()
        return context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil) ? context : nil
    }

    /// Há Face ID ou Touch ID cadastrado.
    static var available: Bool { context != nil }

    static var name: String { context?.biometryType == .touchID ? "Touch ID" : "Face ID" }

    /// Pede Face ID/Touch ID; o código do aparelho serve de reserva.
    static func ask() async -> Bool {
        (try? await LAContext().evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Entrar no Conquistas")) ?? false
    }
}

/// App com sessão salva, esperando o Face ID.
struct LockView: View {
    @EnvironmentObject var session: Session

    var body: some View {
        VStack(spacing: 16) {
            Image(uiImage: UIImage(named: "trophy") ?? UIImage()).resizable().frame(width: 120, height: 120)
            Text("Oi, \(session.user?.name ?? "")!").font(.title2.weight(.semibold))
            Button { unlock() } label: { Label("Entrar com \(Biometrics.name)", systemImage: "faceid") }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
            Button("Entrar com e-mail e senha") { session.logout() }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(session.theme.palette.background)
        .task { unlock() }
    }

    private func unlock() {
        Task { @MainActor in
            if await Biometrics.ask() { session.locked = false }
        }
    }
}
