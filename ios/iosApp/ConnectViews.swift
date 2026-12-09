import SwiftUI
import UniformTypeIdentifiers
import Shared

private let stored = "A chave fica guardada cifrada no servidor, só para buscar suas conquistas."
private let failure = "Não deu para conectar. Tente de novo."

struct ConnectView: View {
    let store: Store
    let onDone: () -> Void

    var body: some View {
        switch store {
        case .xbox: XboxView(onDone: onDone)
        case .playstation: PlayStationView(onDone: onDone)
        case .nintendo: SwitchView(onDone: onDone)
        case .steam: SteamView(onDone: onDone)
        default: RetroArchView(onDone: onDone)
        }
    }
}

/// As funções do Kotlin devolvem a mensagem de erro, ou nil quando dá certo.
@MainActor
private func attempt(_ message: Binding<String?>, _ onDone: () -> Void, _ block: () async throws -> String?) async {
    do {
        message.wrappedValue = try await block()
    } catch {
        message.wrappedValue = failure
    }
    if message.wrappedValue == nil { onDone() }
}

struct XboxView: View {
    @EnvironmentObject var session: Session
    let onDone: () -> Void
    @State private var key = ""
    @State private var error: String?

    var body: some View {
        Screen(title: "Xbox") {
            Hint("Entre em xbl.io com sua conta Microsoft, copie sua chave de API e cole aqui.")
            Field(label: "Chave da API do OpenXBL", text: $key, secure: true)
            ErrorText(message: error)
            MainButton(title: "Conectar") {
                await attempt($error, onDone) { try await session.stores.connectXbox(apiKey: key) }
            }
            Hint("Plano grátis: 150 requisições por hora.")
            Note(text: stored)
        }
    }
}

struct PlayStationView: View {
    @EnvironmentObject var session: Session
    let onDone: () -> Void
    @State private var token = ""
    @State private var error: String?

    var body: some View {
        Screen(title: "PlayStation") {
            Field(label: "Token npsso (cole aqui)", text: $token, secure: true)
            ErrorText(message: error)
            MainButton(title: "Conectar") {
                await attempt($error, onDone) { try await session.stores.connectPlayStation(npsso: token) }
            }
            Note(text: "API não oficial. Você pega o token no site da PSN e cola aqui. Dura uns 2 meses, depois repete. A Sony não autoriza: há risco de bloqueio da conta.")
            Note(text: stored)
        }
    }
}

struct RetroArchView: View {
    @EnvironmentObject var session: Session
    let onDone: () -> Void
    @State private var user = ""
    @State private var key = ""
    @State private var error: String?

    var body: some View {
        Screen(title: "RetroArch") {
            Hint("Via RetroAchievements (oficial). A chave está em Settings, no campo Web API Key.")
            Field(label: "Usuário RetroAchievements", text: $user)
            Field(label: "Chave de API", text: $key, secure: true)
            ErrorText(message: error)
            MainButton(title: "Conectar") {
                await attempt($error, onDone) { try await session.stores.connectRetroArch(username: user, apiKey: key) }
            }
            Note(text: stored)
        }
    }
}

struct SteamView: View {
    @EnvironmentObject var session: Session
    let onDone: () -> Void
    @State private var profile = ""
    @State private var error: String?

    var body: some View {
        Screen(title: "Steam") {
            Hint("Via API oficial da Steam. Cole o link do seu perfil (steamcommunity.com/id/…) ou o seu ID de 17 números.")
            Field(label: "Link ou ID do perfil", text: $profile)
            ErrorText(message: error)
            MainButton(title: "Conectar") {
                await attempt($error, onDone) { try await session.stores.connectSteam(profile: profile) }
            }
            Note(text: "Na Steam, deixe o perfil e os \"detalhes dos jogos\" como públicos (Perfil > Editar perfil > Privacidade). Nenhuma senha é pedida.")
        }
    }
}

struct SwitchView: View {
    @EnvironmentObject var session: Session
    let onDone: () -> Void
    @State private var picking = false
    @State private var manual = false
    @State private var title = ""
    @State private var unlocked = ""
    @State private var total = ""
    @State private var error: String?

    var body: some View {
        Screen(title: "Switch") {
            Hint("A Nintendo não tem conquistas. Com o TrophyNX (Switch modificado), copie o log.txt do cartão SD para o celular.")
            MainButton(title: "Importar log.txt") {
                picking = true
            }
            Button(manual ? "Fechar preenchimento manual" : "ou preencher manualmente") { manual.toggle() }
                .frame(maxWidth: .infinity)
            if manual {
                Field(label: "Nome do jogo", text: $title)
                Field(label: "Conquistas desbloqueadas", text: $unlocked, keyboard: .numberPad)
                Field(label: "Total de conquistas", text: $total, keyboard: .numberPad)
                MainButton(title: "Salvar jogo") {
                    await attempt($error, onDone) {
                        try await session.stores.addManualGame(title: title, unlocked: unlocked, total: total)
                    }
                }
            }
            ErrorText(message: error)
            Note(text: "sdmc:/switch/TrophyNX/log.txt\n(o unlocks/<seu-usuario>.json também serve, mas sem nomes dos jogos)\nUsar homebrew viola os termos da Nintendo e pode banir o console.")
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: [.plainText, .json, .data]) { result in
            guard case .success(let url) = result else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            let content = (try? String(contentsOf: url, encoding: .utf8)) ?? ""
            if scoped { url.stopAccessingSecurityScopedResource() }
            Task { @MainActor in
                await attempt($error, onDone) { try await session.stores.importSwitch(content: content) }
            }
        }
    }
}
