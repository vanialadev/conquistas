import SwiftUI
import Shared

struct StoreBadge: View {
    let store: Store
    var body: some View {
        RoundedRectangle(cornerRadius: 8)
            .fill(Color(argb: store.colorHex))
            .frame(width: 36, height: 36)
            .overlay(Text(store.badge).font(.subheadline.weight(.bold)).foregroundStyle(.white))
    }
}

/// Capa do jogo. Sem imagem (ou enquanto carrega) fica a primeira letra.
struct Cover: View {
    let image: String
    let title: String
    var size: CGFloat = 52

    var body: some View {
        ZStack {
            Color(uiColor: .tertiarySystemFill)
            Text(String(title.prefix(1)).uppercased()).font(.title3)
            if let url = URL(string: image), !image.isEmpty {
                AsyncImage(url: url) { $0.resizable().scaledToFill() } placeholder: { Color.clear }
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: 10))
    }
}

/// Foto enviada, personagem escolhido ou o ícone de pessoa do sistema.
struct AvatarImage: View {
    let avatar: String
    let photo: String
    var size: CGFloat = 96

    var body: some View {
        Group {
            if avatar == Avatars.shared.PHOTO, let data = Data(base64Encoded: photo), let image = UIImage(data: data) {
                Image(uiImage: image).resizable().scaledToFill()
            } else if Avatars.shared.all.contains(where: { $0.id == avatar }) {
                Image(uiImage: UIImage(named: "avatar_\(avatar)") ?? UIImage()).resizable()
            } else {
                Image(systemName: "person.crop.circle.fill").resizable().foregroundStyle(.secondary)
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
    }
}

/// Jogo numa lista: capa e, para cada plataforma, o progresso e o status.
struct GameRow: View {
    let game: LibraryGame

    var body: some View {
        HStack(spacing: 12) {
            Cover(image: game.image, title: game.title)
            VStack(alignment: .leading, spacing: 5) {
                Text(game.title).font(.headline)
                ForEach(game.copies, id: \.id) { copy in
                    Hint("\(copy.summary) · \(copy.label)")
                    if copy.total > 0 { ProgressView(value: Double(copy.progress)) }
                }
            }
        }
    }
}

struct Stat: View {
    let value: String
    let name: String
    var body: some View {
        VStack {
            Text(value).font(.title.weight(.bold)).foregroundStyle(.tint)
            Hint(name)
        }
        .frame(maxWidth: .infinity)
    }
}
