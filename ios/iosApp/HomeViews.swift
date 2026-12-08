import SwiftUI
import Shared

struct HomeView: View {
    @EnvironmentObject var session: Session
    @State private var connections: [Connection] = []
    @State private var loading = true
    @State private var error: String?
    @State private var confirming = false

    var body: some View {
        Screen(title: "Oi, \(session.user?.name ?? "")!") {
            if loading && connections.isEmpty { ProgressView().frame(maxWidth: .infinity) }
            ErrorText(message: error)
            if error != nil && connections.isEmpty { MainButton(title: "Tentar de novo") { await load() } }
            ForEach(connections, id: \.store.name) { connection in
                NavigationLink {
                    StoreView(store: connection.store, connected: connection.connected)
                } label: {
                    HStack(spacing: 16) {
                        RoundedRectangle(cornerRadius: 10)
                            .fill(Color(argb: connection.store.colorHex))
                            .frame(width: 40, height: 40)
                        VStack(alignment: .leading) {
                            Text(connection.store.title).fontWeight(.bold).foregroundStyle(Color.ink)
                            Hint(connection.status)
                        }
                        Spacer()
                    }
                    .padding(16)
                    .background(Color.soft, in: RoundedRectangle(cornerRadius: 12))
                }
            }
            Button("Sair") { session.logout() }.frame(maxWidth: .infinity)
            Button("Excluir minha conta", role: .destructive) { confirming = true }.frame(maxWidth: .infinity)
        }
        .onAppear { Task { @MainActor in await load() } }
        .alert("Excluir conta?", isPresented: $confirming) {
            Button("Excluir", role: .destructive) {
                Task { @MainActor in
                    error = (try? await session.auth.deleteAccount()) ?? nil
                    if error == nil { session.user = nil }
                }
            }
            Button("Cancelar", role: .cancel) {}
        } message: {
            Text("Apaga sua conta, as chaves das lojas e a lista de jogos. Não dá para desfazer.")
        }
    }

    @MainActor
    private func load() async {
        loading = true
        let result = try? await session.stores.connections()
        error = result?.error
        if let result, result.error == nil { connections = result.items }
        loading = false
    }
}

/// Mostra a tela de conexão até a loja estar conectada; depois, a lista de conquistas.
struct StoreView: View {
    let store: Store
    @State var connected: Bool
    @State private var managing = false

    var body: some View {
        if connected && !managing {
            GamesView(store: store) { managing = true }
        } else {
            ConnectView(store: store) {
                connected = true
                managing = false
            }
        }
    }
}

struct GamesView: View {
    @EnvironmentObject var session: Session
    @Environment(\.dismiss) private var dismiss
    let store: Store
    let onManage: () -> Void
    @State private var connection: Connection?
    @State private var games: [Game]?
    @State private var error: String?

    var body: some View {
        Screen(title: store.title) {
            if let connection { Hint("\(connection.achievements) conquistas · \(connection.platinums) platinas") }
            if games == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            ErrorText(message: error)
            if error == nil && games?.isEmpty == true { Note(text: "Nenhum jogo por aqui ainda.") }
            ForEach(Array((games ?? []).enumerated()), id: \.offset) { _, game in
                HStack(spacing: 14) {
                    Circle()
                        .fill(Color(argb: 0xFFD6D2D3))
                        .frame(width: 48, height: 48)
                        .overlay(Text(String(game.title.prefix(1))).font(.title3))
                    VStack(alignment: .leading, spacing: 6) {
                        Text(game.title).fontWeight(.bold)
                        ProgressView(value: Double(game.progress)).tint(.success)
                        Hint(game.label)
                    }
                }
                .padding(14)
                .background(Color.soft, in: RoundedRectangle(cornerRadius: 12))
            }
            if store == .nintendo {
                Button("Importar ou adicionar jogo", action: onManage).frame(maxWidth: .infinity)
            } else {
                MainButton(title: "Atualizar") {
                    error = (try? await session.stores.sync(store: store)) ?? nil
                    if error == nil { await load() }
                }
                Button("Trocar a chave", action: onManage).frame(maxWidth: .infinity)
            }
            Button("Desconectar", role: .destructive) {
                Task { @MainActor in
                    error = (try? await session.stores.disconnect(store: store)) ?? nil
                    if error == nil { dismiss() }
                }
            }
            .frame(maxWidth: .infinity)
        }
        .task { await load() }
    }

    @MainActor
    private func load() async {
        connection = (try? await session.stores.connections())?.items.first { $0.store == store }
        let result = try? await session.achievements.games(store: store)
        error = result?.error
        games = result?.items ?? []
    }
}
