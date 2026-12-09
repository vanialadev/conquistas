import SwiftUI
import Shared

struct FriendsView: View {
    @EnvironmentObject var session: Session
    @State private var tab = 0
    @State private var code = ""
    @State private var metric = RankMetric.achievements
    @State private var friends: Friends?
    @State private var ranking: [RankEntry] = []
    @State private var feed: [FeedItem] = []
    @State private var error: String?

    var body: some View {
        Screen(title: "Amigos") {
            Picker("Seção", selection: $tab) {
                Text("Amigos").tag(0)
                Text("Ranking").tag(1)
                Text("Mural").tag(2)
            }
            .pickerStyle(.segmented)
            ErrorText(message: error)
            if friends == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if tab == 0 { friendList } else if tab == 1 { rankingList } else { feedList }
        }
        .refreshable { await load() }
        .task { await load() }
    }

    @ViewBuilder
    private var friendList: some View {
        if let friends {
            Section("Seu código") {
                HStack {
                    Text(friends.code).font(.title2.monospaced().weight(.bold))
                    Spacer()
                    ShareLink(item: "Me adiciona no app Conquistas com o código \(friends.code)") {
                        Image(systemName: "square.and.arrow.up")
                    }
                }
            }
            Section("Adicionar amigo") {
                TextField("Código do amigo", text: $code)
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                MainButton(title: "Enviar convite") {
                    await run { try await session.community.addFriend(code: code) }
                    if error == nil { code = "" }
                }
            }
            if !friends.requests.isEmpty {
                Section("Convites") {
                    ForEach(friends.requests, id: \.id) { person in
                        HStack(spacing: 12) {
                            AvatarImage(avatar: person.avatar, photo: person.photo, size: 44)
                            Text(person.name)
                            Spacer()
                            Button("Aceitar") {
                                Task { @MainActor in await run { try await session.community.accept(id: person.id) } }
                            }
                            .buttonStyle(.bordered)
                        }
                        .swipeActions {
                            Button("Recusar", role: .destructive) {
                                Task { @MainActor in await run { try await session.community.remove(id: person.id) } }
                            }
                        }
                    }
                }
            }
            Section("Meus amigos") {
                if friends.friends.isEmpty { Note(text: "Você ainda não tem amigos aqui. Envie seu código!") }
                ForEach(friends.friends, id: \.id) { person in
                    NavigationLink { FriendView(id: person.id) } label: {
                        HStack(spacing: 12) {
                            AvatarImage(avatar: person.avatar, photo: person.photo, size: 44)
                            VStack(alignment: .leading) {
                                Text(person.name).font(.headline)
                                Hint(person.playingText)
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var feedList: some View {
        if feed.isEmpty { Note(text: "Quando você ou um amigo desbloquear algo, aparece aqui.") }
        ForEach(feed, id: \.id) { item in
            HStack(alignment: .top, spacing: 12) {
                AvatarImage(avatar: item.person.avatar, photo: item.person.photo, size: 44)
                VStack(alignment: .leading, spacing: 6) {
                    Text(item.me ? "Você" : item.person.name).font(.headline)
                    Hint("\(item.text) · \(item.date)")
                    HStack(spacing: 8) {
                        ForEach(item.reactions, id: \.reaction.name) { count in
                            Button(count.count > 0 ? "\(count.reaction.emoji) \(count.count)" : count.reaction.emoji) {
                                Task { @MainActor in await run { try await session.game.react(item: item, reaction: count.reaction) } }
                            }
                            .buttonStyle(.bordered)
                            .tint(item.mine == count.reaction ? session.theme.palette.tint : .gray)
                            .disabled(item.me)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var rankingList: some View {
        let ranked = Ranking.shared.by(metric: metric, entries: ranking)
        Picker("Comparar", selection: $metric) {
            ForEach(RankMetric.entries, id: \.name) { Text($0.title).tag($0) }
        }
        if ranked.count >= 2 { podium(Array(ranked.prefix(3))) }
        ForEach(ranked, id: \.entry.id) { item in
            if item.entry.me {
                row(item)
            } else {
                NavigationLink { FriendView(id: item.entry.id) } label: { row(item) }
            }
        }
    }

    private func row(_ item: Ranked) -> some View {
        HStack(spacing: 12) {
            Text("\(item.position)").font(.headline).frame(width: 24)
            AvatarImage(avatar: item.entry.avatar, photo: item.entry.photo, size: 40)
            Text(item.entry.me ? "\(item.entry.name) (você)" : item.entry.name)
            Spacer()
            Text(metric.label(entry: item.entry)).font(.headline).foregroundStyle(.tint)
        }
    }

    /// Os três primeiros: o primeiro no meio e mais alto.
    private func podium(_ top: [Ranked]) -> some View {
        let order = [1, 0, 2].filter { $0 < top.count }.map { top[$0] }
        return HStack(alignment: .bottom, spacing: 8) {
            ForEach(order, id: \.entry.id) { item in
                VStack(spacing: 4) {
                    AvatarImage(avatar: item.entry.avatar, photo: item.entry.photo, size: 52)
                    Text(item.entry.name).font(.subheadline).lineLimit(1)
                    Hint(metric.label(entry: item.entry))
                    UnevenRoundedRectangle(topLeadingRadius: 12, topTrailingRadius: 12)
                        .fill(.tint)
                        .frame(height: CGFloat(110 - 25 * (min(Int(item.position), 3) - 1)))
                        .overlay(Text("\(item.position)").font(.title.weight(.bold)).foregroundStyle(Color(uiColor: .systemBackground)))
                }
                .frame(maxWidth: .infinity)
            }
        }
    }

    /// Faz a ação e recarrega; a mensagem de erro fica na tela.
    @MainActor
    private func run(_ action: () async throws -> String?) async {
        do {
            error = try await action()
        } catch {
            self.error = "Algo deu errado. Tente de novo."
        }
        if error == nil { await load() }
    }

    @MainActor
    private func load() async {
        guard let result = try? await session.community.friends(),
              let board = try? await session.community.ranking(),
              let news = try? await session.game.feed() else { return }
        error = result.error ?? board.error ?? news.error
        if news.error == nil { feed = news.items }
        if result.error == nil { friends = result.data }
        if board.error == nil { ranking = board.entries }
    }
}

struct FriendView: View {
    @EnvironmentObject var session: Session
    @Environment(\.dismiss) private var dismiss
    let id: Int32
    @State private var page: FriendPage?
    @State private var error: String?
    @State private var confirming = false
    @State private var notify = true

    var body: some View {
        Screen(title: page?.person.name ?? "Perfil") {
            ErrorText(message: error)
            if page == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if let page {
                VStack(spacing: 8) {
                    AvatarImage(avatar: page.person.avatar, photo: page.person.photo, size: 96)
                    Text("Nível \(page.person.level)").font(.headline)
                    Hint(page.person.playingText)
                }
                .frame(maxWidth: .infinity)
                HStack {
                    Stat(value: "\(page.stats.achievements)", name: "conquistas")
                    Stat(value: "\(page.stats.games)", name: "jogos")
                    Stat(value: "\(page.stats.completed)", name: "100%")
                }
                Toggle("Avisar quando desbloquear", isOn: Binding(get: { notify }, set: { on in
                    Task { @MainActor in
                        error = (try? await session.game.setFriendNotify(friendId: id, on: on)) ?? nil
                        if error == nil { notify = on }
                    }
                }))
                Section("Por plataforma") {
                    LabeledContent("Xbox", value: "\(page.stats.xbox)")
                    LabeledContent("PlayStation", value: "\(page.stats.playstation)")
                    LabeledContent("Switch", value: "\(page.stats.nintendo)")
                    LabeledContent("RetroArch", value: "\(page.stats.retroarch)")
                    LabeledContent("Steam", value: "\(page.stats.steam)")
                }
                Section("Jogos") {
                    ForEach(Array(page.games.enumerated()), id: \.offset) { _, game in
                        HStack(spacing: 12) {
                            Cover(image: game.image, title: game.title)
                            VStack(alignment: .leading, spacing: 5) {
                                Text(game.title).font(.headline)
                                Hint(game.summary)
                                if game.total > 0 { ProgressView(value: Double(game.progress)) }
                            }
                        }
                    }
                }
                Button("Desfazer amizade", role: .destructive) { confirming = true }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("Desfazer amizade?", isPresented: $confirming, titleVisibility: .visible) {
            Button("Desfazer", role: .destructive) {
                Task { @MainActor in
                    error = (try? await session.community.remove(id: id)) ?? nil
                    if error == nil { dismiss() }
                }
            }
        }
        .task {
            guard let result = try? await session.community.friend(id: id) else { return }
            page = result.page
            notify = result.page?.notify ?? true
            error = result.error
        }
    }
}
