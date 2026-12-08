import SwiftUI
import Shared

struct LoginView: View {
    @EnvironmentObject var session: Session
    @State private var email = ""
    @State private var password = ""
    @State private var error: String?

    var body: some View {
        Screen(title: "Entrar") {
            Field(label: "E-mail", text: $email, keyboard: .emailAddress)
            Field(label: "Senha", text: $password, secure: true)
            ErrorText(message: error)
            MainButton(title: "Entrar") {
                let result = try? await session.auth.login(email: email, password: password)
                error = result?.error
                session.user = result?.user
            }
            VStack(spacing: 14) {
                NavigationLink("Esqueci a senha") { ForgotView() }
                NavigationLink("Criar conta") { RegisterView() }
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 4)
        }
    }
}

struct RegisterView: View {
    @EnvironmentObject var session: Session
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var email = ""
    @State private var password = ""
    @State private var confirmation = ""
    @State private var error: String?

    var body: some View {
        Screen(title: "Criar conta") {
            Field(label: "Nome", text: $name)
            Field(label: "E-mail", text: $email, keyboard: .emailAddress)
            Field(label: "Senha", text: $password, secure: true)
            Field(label: "Confirmar senha", text: $confirmation, secure: true)
            ErrorText(message: error)
            MainButton(title: "Criar conta") {
                let result = try? await session.auth.register(name: name, email: email, password: password, confirmation: confirmation)
                error = result?.error
                session.user = result?.user
            }
            Button("Já tem conta? Entrar") { dismiss() }.frame(maxWidth: .infinity)
        }
    }
}

struct ForgotView: View {
    @EnvironmentObject var session: Session
    @State private var email = ""
    @State private var error: String?
    @State private var sent = false

    var body: some View {
        Screen(title: "Recuperar senha") {
            Hint("Te mandamos um link por e-mail.")
            Field(label: "E-mail", text: $email, keyboard: .emailAddress)
            ErrorText(message: error)
            MainButton(title: "Enviar link") {
                do {
                    error = try await session.auth.forgotPassword(email: email)
                    sent = error == nil
                } catch {
                    self.error = "Não deu para enviar o link. Tente de novo."
                }
            }
            if sent {
                Note(text: "Se existir uma conta com esse e-mail, o link chega em instantes. Olhe também o spam.",
                     color: Color(argb: 0xFFE7F2EF))
            }
        }
        .onChange(of: email) { sent = false }
    }
}
