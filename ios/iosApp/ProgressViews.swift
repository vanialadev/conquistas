import SwiftUI
import UserNotifications
import Shared

/// Nível, título e barra até o próximo nível.
struct LevelRow: View {
    let progress: PlayerProgress

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(progress.headline).font(.title3.weight(.bold)).foregroundStyle(.tint)
            ProgressView(value: Double(progress.fraction))
            Hint(progress.remaining)
            Hint("Missões de hoje: \(progress.quests.filter { $0.done }.count) de \(progress.quests.count) · 🔥 \(progress.streakText)")
        }
    }
}

struct QuestsView: View {
    @EnvironmentObject var session: Session
    @State private var error: String?

    var body: some View {
        Screen(title: "Nível e missões") {
            ErrorText(message: error)
            if let progress = session.progress {
                LevelRow(progress: progress)
                Section("Missões de hoje") {
                    ForEach(progress.quests, id: \.id) { quest in
                        HStack(spacing: 12) {
                            Image(systemName: quest.done ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(quest.done ? AnyShapeStyle(.tint) : AnyShapeStyle(.tertiary))
                                .accessibilityLabel(quest.done ? "Feita" : "Pendente")
                            Text(quest.name)
                            Spacer()
                            Hint("+\(quest.xp) XP")
                        }
                    }
                }
                Section {
                    Note(text: "Você também ganha XP por conquista (10), jogo em 100% (200), platina (100), dia jogado (15) e meta cumprida (300). Jogos preenchidos à mão não pontuam.")
                    Note(text: "Títulos: Novato, Explorador (nível 5), Caçador (10), Veterano (20), Mestre (35) e Lenda (50).")
                }
            }
        }
        .refreshable { error = await session.refreshProgress() }
        .task { error = await session.refreshProgress() }
    }
}

struct GoalsView: View {
    @EnvironmentObject var session: Session
    @State private var goals: [Goal]?
    @State private var error: String?

    var body: some View {
        Screen(title: "Metas de platina") {
            ErrorText(message: error)
            if goals == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if goals?.isEmpty == true && error == nil {
                Note(text: "Nenhuma meta ainda. Abra um jogo e escolha um prazo para completar.")
            }
            ForEach(goals ?? [], id: \.id) { goal in
                HStack(spacing: 12) {
                    Cover(image: goal.image, title: goal.title)
                    VStack(alignment: .leading, spacing: 5) {
                        Text(goal.title).font(.headline)
                        Hint(goal.summary)
                        if goal.total > 0 { ProgressView(value: Double(goal.progress)) }
                    }
                }
                .swipeActions {
                    if !goal.done {
                        Button("Apagar", role: .destructive) {
                            Task { @MainActor in
                                error = (try? await session.game.removeGoal(id: goal.id)) ?? nil
                                if error == nil { await load() }
                            }
                        }
                    }
                }
            }
            NavigationLink { SuggestionsView() } label: { Label("Escolher um jogo", systemImage: "plus.circle") }
        }
        .onAppear { Task { @MainActor in await load() } }
    }

    @MainActor
    private func load() async {
        guard let result = try? await session.game.goals() else { return }
        error = result.error
        if result.error == nil { goals = result.items }
    }
}

struct SuggestionsView: View {
    @EnvironmentObject var session: Session
    @State private var games: [Suggestion]?
    @State private var error: String?

    var body: some View {
        Screen(title: "O que jogar agora?") {
            ErrorText(message: error)
            if games == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if games?.isEmpty == true && error == nil {
                Note(text: "Comece um jogo e ele aparece aqui quando estiver a caminho dos 100%.")
            }
            ForEach(games ?? [], id: \.id) { game in
                NavigationLink { GameView(gameId: game.id) } label: {
                    HStack(spacing: 12) {
                        Cover(image: game.image, title: game.title)
                        VStack(alignment: .leading, spacing: 5) {
                            Text(game.title).font(.headline)
                            Hint(game.summary)
                            ProgressView(value: Double(game.progress))
                        }
                    }
                }
            }
        }
        .task {
            _ = await session.refresh()
            guard let result = try? await session.game.suggestions() else { return }
            error = result.error
            if result.error == nil { games = result.items }
        }
    }
}

/// O que vai na imagem compartilhada.
private struct RecapCard: View {
    let title: String
    let lines: [String]

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("🏆 Conquistas").font(.headline).foregroundStyle(Color(red: 1, green: 0.78, blue: 0.24))
            Text(title).font(.title.weight(.bold))
            ForEach(lines, id: \.self) { Text($0).font(.body) }
        }
        .foregroundStyle(.white)
        .padding(28)
        .frame(width: 360, height: 360, alignment: .leading)
        .background(Color(red: 0.06, green: 0.08, blue: 0.16))
    }
}

struct RecapView: View {
    @EnvironmentObject var session: Session
    @State private var whole = false
    @State private var recap: Recap?
    @State private var error: String?

    private var year: Int { Calendar(identifier: .gregorian).component(.year, from: Date()) }
    private var title: String { whole ? "Meu ano de \(year)" : "Meu mês de jogos" }
    private var period: String {
        let month = Calendar(identifier: .gregorian).component(.month, from: Date())
        return whole ? "\(year)" : String(format: "%d-%02d", year, month)
    }

    var body: some View {
        Screen(title: "Retrospectiva") {
            Picker("Período", selection: $whole) {
                Text("Este mês").tag(false)
                Text("Este ano").tag(true)
            }
            .pickerStyle(.segmented)
            ErrorText(message: error)
            if recap == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if let recap {
                RecapCard(title: title, lines: recap.lines)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                    .frame(maxWidth: .infinity)
                if let image = card(recap) {
                    ShareLink(item: image, preview: SharePreview(title, image: image)) {
                        Label("Compartilhar cartão", systemImage: "square.and.arrow.up")
                    }
                }
                if !recap.played.isEmpty {
                    Section("O que você jogou e o que achou") {
                        ForEach(Array(recap.played.enumerated()), id: \.offset) { _, game in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(game.title).font(.headline)
                                Hint(game.days == 1 ? "1 dia jogado" : "\(game.days) dias jogados")
                                if let stars = game.stars { Text(Stars.shared.text(stars: stars.int32Value)).foregroundStyle(.tint) }
                                if !game.comment.isEmpty { Text(game.comment) }
                            }
                        }
                    }
                }
                Note(text: "Conquistas novas e jogos completados contam a partir das sincronizações feitas depois desta atualização.")
            }
        }
        .task(id: whole) {
            recap = nil
            guard let result = try? await session.game.recap(period: period) else { return }
            recap = result.recap
            error = result.error
        }
    }

    @MainActor
    private func card(_ recap: Recap) -> Image? {
        let renderer = ImageRenderer(content: RecapCard(title: title, lines: recap.lines))
        renderer.scale = 3
        return renderer.uiImage.map { Image(uiImage: $0) }
    }
}

struct NotificationsView: View {
    @EnvironmentObject var session: Session
    @State private var notices: [Notice]?
    @State private var error: String?
    @State private var reminders = Reminders.isOn

    var body: some View {
        Screen(title: "Notificações") {
            Section {
                Toggle("Avisos no celular", isOn: Binding(get: { reminders }, set: { on in
                    Task { @MainActor in
                        reminders = await Reminders.choose(on)
                        _ = await session.refreshProgress()
                    }
                }))
            } footer: {
                Text("Metas para vencer, 3 dias sem abrir o app e novidades de amigos (o iPhone decide quando conferir, pode demorar horas). Precisa da permissão de notificações.")
            }
            ErrorText(message: error)
            if notices == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if notices?.isEmpty == true && error == nil { Note(text: "Nenhuma notificação por enquanto.") }
            ForEach(notices ?? [], id: \.id) { notice in
                HStack(spacing: 12) {
                    Text(notice.emoji).font(.title2)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(notice.message)
                        Hint(notice.date)
                    }
                    if !notice.read {
                        Spacer()
                        Text("Nova").font(.caption.weight(.bold)).foregroundStyle(.tint)
                    }
                }
            }
        }
        .task {
            guard let result = try? await session.game.openNotifications() else { return }
            error = result.error
            if result.error == nil { notices = result.items }
            _ = await session.refreshProgress()
        }
    }
}
