import SwiftUI
import Shared

struct MainView: View {
    @EnvironmentObject var premium: Premium

    var body: some View {
        VStack(spacing: 0) {
        TabView {
            NavigationStack { HomeView() }
                .tabItem { Label("Início", systemImage: "house") }
            NavigationStack { SearchView() }
                .tabItem { Label("Busca", systemImage: "magnifyingglass") }
            NavigationStack { AchievementsView() }
                .tabItem { Label("Conquistas", systemImage: "trophy") }
            NavigationStack { FriendsView() }
                .tabItem { Label("Amigos", systemImage: "person.2") }
            NavigationStack { ProfileView() }
                .tabItem { Label("Perfil", systemImage: "person.crop.circle") }
        }
        if !premium.active { AdBanner().frame(height: 50) }
        }
        .task { await premium.refresh() }
    }
}

struct HomeView: View {
    @EnvironmentObject var session: Session
    @State private var loading = true
    @State private var error: String?

    private var playing: [LibraryGame] {
        Array(Library.shared.filter(games: session.library, query: "", store: nil, status: .playing).prefix(3))
    }

    var body: some View {
        Screen(title: "Oi, \(session.user?.name ?? "")!") {
            if loading && session.connections.isEmpty { ProgressView().frame(maxWidth: .infinity) }
            ErrorText(message: error)
            if error != nil && session.connections.isEmpty { MainButton(title: "Tentar de novo") { await load() } }
            if let progress = session.progress {
                NavigationLink { QuestsView() } label: { LevelRow(progress: progress) }
            }
            if session.connections.contains(where: { $0.connected }) {
                HStack {
                    Stat(value: "\(session.connections.reduce(0) { $0 + Int($1.achievements) })", name: "conquistas")
                    Stat(value: "\(Library.shared.completed(games: session.library))", name: "jogos 100%")
                }
            }
            NavigationLink { GoalsView() } label: { Label("Metas de platina", systemImage: "target") }
            NavigationLink { SuggestionsView() } label: { Label("O que jogar agora?", systemImage: "gamecontroller") }
            NavigationLink { QuickView() } label: { Label("Platinas rápidas", systemImage: "bolt") }
            NavigationLink { DiaryView() } label: { Label("Diário", systemImage: "book") }
            NavigationLink { RecapView() } label: { Label("Retrospectiva", systemImage: "chart.bar") }
            NavigationLink { EvolutionView() } label: { Label("Evolução", systemImage: "chart.line.uptrend.xyaxis") }
            NavigationLink { CalendarView() } label: { Label("Calendário", systemImage: "calendar") }
            if !playing.isEmpty {
                Section("Continuar jogando") {
                    ForEach(playing, id: \.title) { game in
                        NavigationLink { GameView(gameId: (game.copies.first { $0.status == .playing } ?? game.copies[0]).id) } label: {
                            GameRow(game: game)
                        }
                    }
                }
            }
            if !session.connections.isEmpty {
                Section("Suas contas") {
                    ForEach(session.connections, id: \.store.name) { connection in
                        NavigationLink {
                            StoreView(store: connection.store, connected: connection.connected)
                        } label: {
                            HStack(spacing: 12) {
                                StoreBadge(store: connection.store)
                                VStack(alignment: .leading) {
                                    Text(connection.store.title)
                                    Hint(connection.details)
                                    if connection.unofficial { SmallTag("Beta não oficial") }
                                }
                            }
                        }
                    }
                }
            }
        }
        .toolbar {
            NavigationLink { CalendarView() } label: { Image(systemName: "calendar") }
                .accessibilityLabel("Calendário")
            NavigationLink { WishlistView() } label: { Image(systemName: "heart") }
                .accessibilityLabel("Lista de desejos")
        }
        .refreshable { await load() }
        .onAppear { Task { @MainActor in await load() } }
    }

    @MainActor
    private func load() async {
        loading = true
        error = await session.refresh()
        if error == nil { error = await session.refreshProgress() }
        loading = false
    }
}

/// Mostra a tela de conexão até a loja estar conectada; depois, a conta com os jogos.
struct StoreView: View {
    let store: Store
    @State var connected: Bool
    @State private var managing = false

    var body: some View {
        Group {
            if connected && !managing {
                AccountView(store: store) { managing = true }
            } else {
                ConnectView(store: store) {
                    connected = true
                    managing = false
                }
            }
        }
        .storeTheme(store)
    }
}

/// Conta conectada: números e jogos dessa plataforma.
struct AccountView: View {
    @EnvironmentObject var session: Session
    @Environment(\.dismiss) private var dismiss
    let store: Store
    let onManage: () -> Void
    @State private var error: String?
    @State private var confirming = false

    // Só a cópia desta plataforma de cada jogo.
    private var games: [LibraryGame] {
        session.library.compactMap { game in
            guard let copy = game.copies.first(where: { $0.store == store }) else { return nil }
            return game.doCopy(title: game.title, image: game.image, copies: [copy])
        }
    }

    var body: some View {
        Screen(title: store == .nintendo ? "Switch importado" : "\(store.shortTitle) conectado") {
            HStack {
                Stat(value: "\(games.count)", name: "jogos")
                Stat(value: "\(session.connections.first { $0.store == store }?.achievements ?? 0)", name: "conquistas")
                Stat(value: "\(Library.shared.completed(games: games))", name: "100%")
            }
            if let score = session.connections.first(where: { $0.store == store })?.score, !score.isEmpty { Note(text: score) }
            ErrorText(message: error)
            Section {
                ForEach(games, id: \.title) { game in
                    NavigationLink { GameView(gameId: game.copies[0].id) } label: { GameRow(game: game) }
                }
                if games.isEmpty { Note(text: "Nenhum jogo por aqui ainda.") }
            } header: {
                Text("Jogos")
            } footer: {
                if store != .nintendo { Text("Puxe para baixo para atualizar.") }
            }
            Section {
                Button(store == .nintendo ? "Importar ou adicionar jogo" : store == .steam ? "Trocar o perfil" : "Trocar a chave", action: onManage)
                Button("Desconectar", role: .destructive) { confirming = true }
            }
        }
        .confirmationDialog("Desconectar \(store.shortTitle)?", isPresented: $confirming, titleVisibility: .visible) {
            Button("Desconectar", role: .destructive) {
                Task { @MainActor in
                    error = (try? await session.stores.disconnect(store: store)) ?? nil
                    if error == nil {
                        _ = await session.refresh()
                        dismiss()
                    }
                }
            }
        } message: {
            Text("Apaga a chave e os jogos dessa conta.")
        }
        .refreshable {
            if store != .nintendo { error = (try? await session.stores.sync(store: store)) ?? nil }
            if error == nil { error = await session.refresh() }
        }
        .task { error = await session.refresh() }
    }
}
