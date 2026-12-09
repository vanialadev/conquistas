import SwiftUI
import Shared

/// Busca nativa por nome, com o filtro de plataforma.
struct SearchView: View {
    @EnvironmentObject var session: Session
    @State private var query = ""
    @State private var store: Store?
    @State private var loading = true
    @State private var error: String?

    private var games: [LibraryGame] {
        Library.shared.filter(games: session.library, query: query, store: store, status: nil)
    }

    var body: some View {
        Screen(title: "Busca") {
            Picker("Plataforma", selection: $store) {
                Text("Todas").tag(Store?.none)
                ForEach(Store.entries, id: \.name) { Text($0.shortTitle).tag(Store?.some($0)) }
            }
            ErrorText(message: error)
            if loading && session.library.isEmpty { ProgressView().frame(maxWidth: .infinity) }
            if !loading && error == nil && games.isEmpty {
                if session.library.isEmpty {
                    ContentUnavailableView("Sem jogos", systemImage: "gamecontroller",
                                           description: Text("Conecte uma conta no Início para ver seus jogos."))
                } else {
                    ContentUnavailableView.search(text: query)
                }
            }
            ForEach(games, id: \.title) { game in
                // O filtro de plataforma também escolhe qual cópia abrir.
                NavigationLink { GameView(gameId: (game.copies.first { $0.store == store } ?? game.copies[0]).id) } label: {
                    GameRow(game: game)
                }
            }
        }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Buscar nos seus jogos")
        .task {
            error = await session.refresh()
            loading = false
        }
    }
}

/// Seus jogos separados por status.
struct AchievementsView: View {
    @EnvironmentObject var session: Session
    @State private var status: GameStatus?
    @State private var error: String?

    private var games: [LibraryGame] {
        Library.shared.filter(games: session.library, query: "", store: nil, status: status)
    }

    var body: some View {
        Screen(title: "Conquistas") {
            Picker("Status", selection: $status) {
                Text("Todos").tag(GameStatus?.none)
                ForEach(GameStatus.entries, id: \.name) { Text($0.title).tag(GameStatus?.some($0)) }
            }
            ErrorText(message: error)
            if games.isEmpty && error == nil {
                Note(text: session.library.isEmpty ? "Conecte uma conta no Início para ver seus jogos." : "Nenhum jogo com esse status.")
            }
            ForEach(games, id: \.title) { game in
                NavigationLink { GameView(gameId: (game.copies.first { $0.status == status } ?? game.copies[0]).id) } label: {
                    GameRow(game: game)
                }
            }
        }
        .refreshable { error = await session.refresh() }
        .task { error = await session.refresh() }
    }
}

/// Todas as conquistas de um jogo, com troca de plataforma quando há mais de uma cópia.
struct GameView: View {
    @EnvironmentObject var session: Session
    @State private var selected: Int32
    @State private var tab = 0
    @State private var marked: Int32?
    @State private var period = GoalPeriod.month
    @State private var savedGoal: String?
    @State private var card: SharedImage?
    @State private var result: AchievementsResult?
    @State private var error: String?

    init(gameId: Int32) { _selected = State(initialValue: gameId) }

    private var game: LibraryGame? { session.library.first { $0.copies.contains { $0.id == selected } } }

    private var list: [Achievement] {
        (result?.items ?? []).filter { tab == 0 || (tab == 1) == $0.unlocked }
    }

    var body: some View {
        Screen(title: game?.title ?? "Jogo") {
            if let game, let copy = game.copies.first(where: { $0.id == selected }) {
                Section {
                    if game.copies.count > 1 {
                        Picker("Plataforma", selection: $selected) {
                            ForEach(game.copies, id: \.id) { Text($0.store.shortTitle).tag($0.id) }
                        }
                        .pickerStyle(.segmented)
                    }
                    HStack(spacing: 14) {
                        Cover(image: game.image, title: game.title, size: 80)
                        VStack(alignment: .leading, spacing: 8) {
                            Hint("\(copy.summary) · \(copy.label)")
                            if copy.total > 0 { ProgressView(value: Double(copy.progress)) }
                        }
                    }
                    if copy.status != .complete { statusPicker(copy) }
                    Button {
                        Task { @MainActor in
                            error = (try? await session.community.markPlayed(gameId: copy.id)) ?? nil
                            if error == nil { marked = copy.id }
                        }
                    } label: {
                        Label(marked == copy.id ? "Marcado no calendário" : "Joguei hoje", systemImage: "calendar.badge.plus")
                    }
                    .disabled(marked == copy.id)
                    NavigationLink { CompareView(gameId: copy.id) } label: {
                        Label("Comparar com um amigo", systemImage: "person.2")
                    }
                }
                GameExtras(gameId: selected, loaded: result)
                if copy.total > 0 && copy.status != .complete {
                    Section("Meta para completar") {
                        Picker("Prazo", selection: $period) {
                            ForEach(GoalPeriod.entries, id: \.name) { Text($0.title).tag($0) }
                        }
                        let key = "\(copy.id)-\(period.name)"
                        Button {
                            Task { @MainActor in
                                error = (try? await session.game.addGoal(gameId: copy.id, period: period)) ?? nil
                                if error == nil { savedGoal = key }
                            }
                        } label: {
                            Label(savedGoal == key ? "Meta salva" : "Criar meta", systemImage: "target")
                        }
                        .disabled(savedGoal == key)
                    }
                }
                Section {
                    Picker("Mostrar", selection: $tab) {
                        Text("Todas").tag(0)
                        Text("Feitas").tag(1)
                        Text("Faltam").tag(2)
                    }
                    .pickerStyle(.segmented)
                    ErrorText(message: error ?? result?.error)
                    if result == nil { ProgressView().frame(maxWidth: .infinity) }
                    if let note = result?.note { Note(text: note) }
                    ForEach(Array(list.enumerated()), id: \.offset) { _, achievement in
                        HStack(spacing: 12) {
                            Cover(image: achievement.image, title: "★", size: 44)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(achievement.name).font(.headline)
                                if achievement.ultraRare { SmallTag("💎 Ultra rara") }
                                if achievement.missable { SmallTag("⚠️ Pode ficar perdida") }
                                if achievement.multiplayer { SmallTag("👥 Multiplayer") }
                                if !achievement.description_.isEmpty { Hint(achievement.description_) }
                                Hint([achievement.reward(store: copy.store), achievement.details].filter { !$0.isEmpty }.joined(separator: " · "))
                            }
                            Spacer()
                            if achievement.unlocked {
                                Button {
                                    Task { @MainActor in
                                        card = await achievementCard(game: game.title, achievement: achievement, store: copy.store)
                                    }
                                } label: {
                                    Image(systemName: "square.and.arrow.up")
                                }
                                .buttonStyle(.borderless)
                                .accessibilityLabel("Compartilhar \(achievement.name)")
                            } else {
                                Image(systemName: "lock.fill").foregroundStyle(.tertiary).accessibilityLabel("Bloqueada")
                            }
                        }
                    }
                }
            } else {
                Note(text: "Jogo não encontrado. Volte e atualize a lista.")
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .storeTheme(game?.copies.first { $0.id == selected }?.store)
        .sheet(item: $card) { ShareSheet(image: $0.image) }
        .task(id: selected) {
            result = nil
            result = try? await session.achievements.achievements(gameId: selected)
        }
    }

    private func statusPicker(_ copy: GameCopy) -> some View {
        let choices = StatusChoice.entries
        let current = copy.marked ? choices.firstIndex { $0.name == copy.status.name } ?? 0 : 0
        return Picker("Meu status", selection: Binding(get: { current }, set: { index in
            Task { @MainActor in
                error = (try? await session.achievements.setStatus(gameId: copy.id, status: choices[index])) ?? nil
                if error == nil { error = await session.refresh() }
            }
        })) {
            ForEach(choices.indices, id: \.self) { Text(choices[$0].title).tag($0) }
        }
    }
}

struct WishlistView: View {
    @EnvironmentObject var session: Session
    @State private var wishes: [Wish]?
    @State private var error: String?
    @State private var adding = false

    var body: some View {
        Screen(title: "Lista de desejos") {
            ErrorText(message: error)
            if wishes == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if wishes?.isEmpty == true && error == nil {
                ContentUnavailableView("Lista vazia", systemImage: "heart", description: Text("Toque em + para anotar um jogo."))
            }
            ForEach(wishes ?? [], id: \.id) { wish in
                HStack(spacing: 12) {
                    Cover(image: wish.image, title: wish.title)
                    VStack(alignment: .leading) {
                        Text(wish.title).font(.headline)
                        Hint(wish.store.shortTitle)
                    }
                }
                .swipeActions {
                    Button("Remover", role: .destructive) {
                        Task { @MainActor in
                            error = (try? await session.achievements.removeWish(id: wish.id)) ?? nil
                            if error == nil { await load() }
                        }
                    }
                }
            }
        }
        .toolbar {
            Button { adding = true } label: { Image(systemName: "plus") }
                .accessibilityLabel("Adicionar jogo")
        }
        .sheet(isPresented: $adding) {
            AddWishView { Task { @MainActor in await load() } }
                .presentationDetents([.medium])
        }
        .task { await load() }
    }

    @MainActor
    private func load() async {
        guard let result = try? await session.achievements.wishlist() else { return }
        error = result.error
        if result.error == nil { wishes = result.items }
    }
}

private struct AddWishView: View {
    @EnvironmentObject var session: Session
    @Environment(\.dismiss) private var dismiss
    let onAdded: () -> Void
    @State private var title = ""
    @State private var store = Store.xbox
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Screen(title: "Novo desejo") {
                Field(label: "Nome do jogo", text: $title)
                Picker("Plataforma", selection: $store) {
                    ForEach(Store.entries, id: \.name) { Text($0.shortTitle).tag($0) }
                }
                ErrorText(message: error)
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Adicionar") {
                        Task { @MainActor in
                            error = (try? await session.achievements.addWish(title: title, store: store)) ?? nil
                            if error == nil {
                                onAdded()
                                dismiss()
                            }
                        }
                    }
                }
            }
        }
    }
}
