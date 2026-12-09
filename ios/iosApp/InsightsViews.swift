import SwiftUI
import Shared

/// O que a tela do jogo ganhou: alerta de conquista perdível, tempo estimado, parceiro de multiplayer, diário e sugestão.
/// Devolve seções para ficar dentro da lista da tela do jogo.
struct GameExtras: View {
    @EnvironmentObject var session: Session
    let gameId: Int32
    let loaded: AchievementsResult?
    @State private var insights: InsightsResult?
    @State private var partner: Flagged?
    @State private var partnerShown = false
    @State private var suggesting = false

    var body: some View {
        Group {
            if let alerts = loaded?.alerts, !alerts.isEmpty {
                Section("⚠️ Cuidado: pode ficar impossível") {
                    ForEach(Array(alerts.enumerated()), id: \.offset) { _, alert in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(alert.achievement).font(.headline)
                            Text("Ponto sem retorno: \(alert.note)")
                            Hint("Fonte: \(alert.source)")
                        }
                    }
                }
            }
            if let insights, insights.error == nil {
                Section("Tempo e diário") {
                    if let estimate = insights.insights.estimate {
                        Hint("Tempo estimado para completar: \(estimate.label). É uma estimativa, não uma garantia.")
                    } else {
                        Hint("Ainda há poucos jogadores para estimar o tempo deste jogo.")
                    }
                    ReviewEditor(gameId: gameId, current: insights.insights.review)
                        .id("\(gameId)-\(insights.insights.review?.stars ?? -1)")
                }
            }
            if let multiplayer = loaded?.multiplayer, !multiplayer.isEmpty {
                Section("👥 Conquistas de multiplayer") {
                    ForEach(Array(multiplayer.enumerated()), id: \.offset) { _, entry in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(entry.achievement).font(.headline)
                            Hint(entry.note.isEmpty ? "Exige mais de um jogador." : entry.note)
                            Hint("Fonte: \(entry.source)")
                            Button("Procurar parceiro") {
                                partner = entry
                                partnerShown = true
                            }
                            .buttonStyle(.borderless)
                        }
                    }
                }
            }
            Section {
                Button { suggesting = true } label: {
                    Label("Sugerir marcação (perdível ou multiplayer)", systemImage: "flag")
                }
            }
        }
        .task(id: gameId) {
            insights = nil
            insights = try? await session.achievements.insights(gameId: gameId)
        }
        .sheet(isPresented: $partnerShown) {
            if let partner { PartnerView(gameId: gameId, entry: partner).presentationDetents([.medium, .large]) }
        }
        .sheet(isPresented: $suggesting) {
            SuggestView(gameId: gameId).presentationDetents([.large])
        }
    }
}

private struct ReviewEditor: View {
    @EnvironmentObject var session: Session
    let gameId: Int32
    let current: Review?
    @State private var stars: Int?
    @State private var comment: String
    @State private var saved: Bool
    @State private var existing: Bool
    @State private var error: String?

    init(gameId: Int32, current: Review?) {
        self.gameId = gameId
        self.current = current
        _stars = State(initialValue: current.map { Int($0.stars) })
        _comment = State(initialValue: current?.comment ?? "")
        _saved = State(initialValue: current != nil)
        _existing = State(initialValue: current != nil)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Meu diário").font(.headline)
            Hint("Só você vê. Entra na sua retrospectiva.")
            Picker("Nota", selection: Binding(get: { stars }, set: { stars = $0; saved = false })) {
                ForEach(0...Int(Stars.shared.MAX), id: \.self) { Text("\($0)★").tag(Optional($0)) }
            }
            .pickerStyle(.segmented)
            TextField("Comentário curto (opcional)", text: Binding(get: { comment }, set: { comment = String($0.prefix(280)); saved = false }), axis: .vertical)
                .lineLimit(1...4)
            ErrorText(message: error)
            MainButton(title: saved ? "Salvo" : "Salvar") {
                error = (try? await session.achievements.saveReview(gameId: gameId, stars: Int32(stars ?? 0), comment: comment)) ?? nil
                if error == nil { saved = true; existing = true }
            }
            .disabled(stars == nil || saved)
            if existing {
                Button("Apagar do diário", role: .destructive) {
                    Task { @MainActor in
                        error = (try? await session.achievements.removeReview(gameId: gameId)) ?? nil
                        if error == nil { stars = nil; comment = ""; saved = false; existing = false }
                    }
                }
                .buttonStyle(.borderless)
            }
        }
    }
}

private struct PartnerView: View {
    @EnvironmentObject var session: Session
    @Environment(\.dismiss) private var dismiss
    let gameId: Int32
    let entry: Flagged
    @State private var result: PartnersResult?
    @State private var invited: Set<Int32> = []
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Screen(title: "Procurar parceiro") {
                Hint(entry.achievement)
                ErrorText(message: error ?? result?.error)
                if result == nil { ProgressView().frame(maxWidth: .infinity) }
                if let partners = result?.partners, result?.error == nil {
                    if partners.friends.isEmpty { Note(text: "Nenhum amigo com este jogo precisa dessa conquista agora.") }
                    ForEach(partners.friends, id: \.id) { friend in
                        HStack(spacing: 12) {
                            AvatarImage(avatar: friend.avatar, photo: friend.photo, size: 44)
                            VStack(alignment: .leading) {
                                Text(friend.name).font(.headline)
                                Hint(friend.summary)
                            }
                            Spacer()
                            Button(invited.contains(friend.id) ? "Chamado" : "Chamar") {
                                Task { @MainActor in
                                    error = (try? await session.achievements.invitePartner(gameId: gameId, friendId: friend.id, achievement: entry.achievement)) ?? nil
                                    if error == nil { invited.insert(friend.id) }
                                }
                            }
                            .buttonStyle(.borderless)
                            .disabled(invited.contains(friend.id))
                        }
                    }
                    if partners.unchecked > 0 { Note(text: "Não deu para consultar \(partners.unchecked) amigo(s) agora.") }
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Fechar") { dismiss() } } }
        }
        .task {
            result = try? await session.achievements.partners(gameId: gameId, achievement: entry.achievement)
        }
    }
}

private struct SuggestView: View {
    @EnvironmentObject var session: Session
    @Environment(\.dismiss) private var dismiss
    let gameId: Int32
    @State private var kind = FlagKind.missable
    @State private var achievement = ""
    @State private var note = ""
    @State private var source = ""
    @State private var sent = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Screen(title: "Sugerir marcação") {
                Note(text: "Vai para revisão e só aparece para os outros depois de aprovada.")
                Picker("Tipo", selection: $kind) {
                    ForEach(FlagKind.entries, id: \.name) { Text($0.title).tag($0) }
                }
                Field(label: "Nome exato da conquista", text: $achievement)
                Field(label: kind == .missable ? "Ponto sem retorno (ex.: antes do capítulo 5)" : "O que ela exige (ex.: 2 jogadores)", text: $note)
                Field(label: "De onde saiu a informação (guia, wiki, link)", text: $source)
                ErrorText(message: error)
                if sent { Note(text: "Enviado para revisão. Obrigada por ajudar!") }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(sent ? "Fechar" : "Cancelar") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Enviar") {
                        Task { @MainActor in
                            error = (try? await session.achievements.suggestFlag(gameId: gameId, kind: kind, achievement: achievement, note: note, source: source)) ?? nil
                            if error == nil { sent = true }
                        }
                    }
                    .disabled(sent)
                }
            }
        }
    }
}

/// Jogos que ainda faltam, do mais curto ao mais longo, com o XP que rendem.
struct QuickView: View {
    @EnvironmentObject var session: Session
    @State private var hours: Int?
    @State private var result: QuickResult?

    var body: some View {
        Screen(title: "Platinas rápidas") {
            Picker("Tempo", selection: $hours) {
                Text("Todas").tag(Int?.none)
                ForEach([5, 10, 20, 50], id: \.self) { Text("até \($0) h").tag(Optional($0)) }
            }
            .pickerStyle(.segmented)
            ErrorText(message: result?.error)
            if result == nil { ProgressView().frame(maxWidth: .infinity) }
            if let list = result?.list, result?.error == nil {
                if list.items.isEmpty {
                    Note(text: "Nenhum jogo com estimativa por aqui. Ela aparece quando pelo menos 5 jogadores do app completam o jogo.")
                } else {
                    Hint("Você está no nível \(list.level). Faltam \(Int(list.xpToNext).formatted()) XP para o próximo.")
                }
                ForEach(list.items, id: \.id) { game in
                    NavigationLink { GameView(gameId: game.id) } label: {
                        HStack(spacing: 12) {
                            Cover(image: game.image, title: game.title)
                            VStack(alignment: .leading, spacing: 4) {
                                Text(game.title).font(.headline)
                                Hint(game.summary)
                                Hint("+\(Int(game.xp).formatted()) XP ao completar · \(game.estimate.basis)")
                                ProgressView(value: Double(game.unlocked) / Double(max(game.total, 1)))
                            }
                        }
                    }
                }
            }
            Note(text: "O tempo é uma estimativa: a mediana do tempo entre a primeira e a última conquista dos jogadores do app.")
        }
        .task(id: hours) {
            result = nil
            result = try? await session.achievements.quick(hours: hours.map { KotlinInt(int: Int32($0)) })
        }
    }
}

/// Nota e comentário de cada jogo. Só a própria pessoa vê.
struct DiaryView: View {
    @EnvironmentObject var session: Session
    @State private var result: DiaryResult?

    var body: some View {
        Screen(title: "Diário") {
            ErrorText(message: result?.error)
            if result == nil { ProgressView().frame(maxWidth: .infinity) }
            if result?.error == nil, result?.items.isEmpty == true {
                ContentUnavailableView("Diário vazio", systemImage: "book", description: Text("Abra um jogo e dê uma nota com um comentário curto."))
            }
            ForEach(Array((result?.items ?? []).enumerated()), id: \.offset) { _, entry in
                HStack(spacing: 12) {
                    Cover(image: entry.image, title: entry.title)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(entry.title).font(.headline)
                        Text(Stars.shared.text(stars: entry.stars)).foregroundStyle(.tint)
                        if !entry.comment.isEmpty { Text(entry.comment) }
                        Hint(entry.date)
                    }
                }
            }
            Note(text: "Privado: só você vê o seu diário.")
        }
        .task { result = try? await session.achievements.diary() }
    }
}
