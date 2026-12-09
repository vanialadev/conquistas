import Charts
import SwiftUI
import Shared

struct CompareView: View {
    @EnvironmentObject var session: Session
    let gameId: Int32
    @State private var friends: [ComparedFriend]?
    @State private var selected: Int32 = 0
    @State private var comparison: Comparison?
    @State private var error: String?

    private var game: LibraryGame? { session.library.first { $0.copies.contains { $0.id == gameId } } }
    private var copy: GameCopy? { game?.copies.first { $0.id == gameId } }

    var body: some View {
        Screen(title: "Comparar") {
            if let game { Text(game.title).font(.title3.weight(.bold)) }
            ErrorText(message: error)
            if friends == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if friends?.isEmpty == true { Note(text: "Nenhum amigo tem este jogo nesta loja.") }
            if let friends, let friend = friends.first(where: { $0.id == selected }) {
                Picker("Amigo", selection: $selected) {
                    ForEach(friends, id: \.id) { Text($0.name).tag($0.id) }
                }
                LabeledContent("Você", value: copy?.label ?? "")
                LabeledContent(friend.name, value: friend.summary)
                if let note = comparison?.note { Note(text: note) }
                if comparison == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
                ForEach(Array((comparison?.items ?? []).enumerated()), id: \.offset) { _, item in
                    HStack(spacing: 12) {
                        Cover(image: item.image, title: "★", size: 44)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.name).font(.headline)
                            Hint(item.summary.replacingOccurrences(of: "quem você compara", with: friend.name))
                        }
                        Spacer()
                        Text("\(item.mine ? "✅" : "—")  \(item.theirs ? "✅" : "—")")
                    }
                }
            }
        }
        .storeTheme(copy?.store)
        .task {
            guard let result = try? await session.game.comparableFriends(gameId: gameId) else { return }
            error = result.error
            if result.error == nil {
                friends = result.items
                if selected == 0 { selected = result.items.first?.id ?? 0 }
            }
        }
        .task(id: selected) {
            comparison = nil
            guard selected != 0, let result = try? await session.game.compare(gameId: gameId, friendId: selected) else { return }
            comparison = result.comparison
            error = result.error
        }
    }
}

struct EvolutionView: View {
    @EnvironmentObject var session: Session
    @State private var series: [ScoreSeries]?
    @State private var error: String?

    var body: some View {
        Screen(title: "Evolução") {
            ErrorText(message: error)
            if series == nil && error == nil { ProgressView().frame(maxWidth: .infinity) }
            if series?.isEmpty == true { Note(text: "Conecte uma conta para começar o seu histórico.") }
            ForEach(series ?? [], id: \.store.name) { line in
                Section(line.store.shortTitle) {
                    Hint(line.summary)
                    Chart(line.points, id: \.day) { point in
                        LineMark(x: .value("Dia", point.date), y: .value(line.unit, Int(point.value)))
                        PointMark(x: .value("Dia", point.date), y: .value(line.unit, Int(point.value)))
                    }
                    .chartYScale(domain: .automatic(includesZero: false))
                    .frame(height: 140)
                }
            }
            if series?.isEmpty == false {
                Note(text: "O histórico começa nesta versão e ganha um ponto por dia em que você sincroniza ou abre esta tela.")
            }
        }
        .task {
            guard let result = try? await session.game.evolution() else { return }
            error = result.error
            if result.error == nil { series = result.items }
        }
    }
}

struct SharedImage: Identifiable {
    let id = UUID()
    let image: UIImage
}

struct ShareSheet: UIViewControllerRepresentable {
    let image: UIImage
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [image], applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

/// Cartão de uma conquista: arte, nome, raridade e data. Sem a arte, sai só o texto.
@MainActor
func achievementCard(game: String, achievement: Achievement, store: Store) async -> SharedImage? {
    var icon: UIImage?
    if !achievement.image.isEmpty, let url = URL(string: achievement.image),
       let (data, _) = try? await URLSession.shared.data(from: url) {
        icon = UIImage(data: data)
    }
    let lines = [game, achievement.ultraRare ? "💎 Ultra rara" : "", achievement.reward(store: store), achievement.details]
        .filter { !$0.isEmpty }
    let view = VStack(alignment: .leading, spacing: 14) {
        HStack {
            Text("🏆 Conquistas").font(.headline).foregroundStyle(Color(red: 1, green: 0.78, blue: 0.24))
            Spacer()
            if let icon { Image(uiImage: icon).resizable().scaledToFit().frame(width: 64, height: 64) }
        }
        Text(achievement.name).font(.title.weight(.bold))
        ForEach(lines, id: \.self) { Text($0).font(.body) }
    }
    .foregroundStyle(.white)
    .padding(28)
    .frame(width: 360, height: 360, alignment: .leading)
    .background(Color(red: 0.06, green: 0.08, blue: 0.16))
    let renderer = ImageRenderer(content: view)
    renderer.scale = 3
    return renderer.uiImage.map { SharedImage(image: $0) }
}
