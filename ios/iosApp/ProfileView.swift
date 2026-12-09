import SwiftUI
import PhotosUI
import Shared

/// Recorta no centro, reduz para 256 px e devolve o JPEG em base64.
private func encodePhoto(_ data: Data) -> String? {
    guard let image = UIImage(data: data), image.size.width > 0, image.size.height > 0 else { return nil }
    let side: CGFloat = 256
    let scale = side / min(image.size.width, image.size.height)
    let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    format.opaque = true
    let square = UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: format).image { _ in
        image.draw(in: CGRect(origin: CGPoint(x: (side - size.width) / 2, y: (side - size.height) / 2), size: size))
    }
    return square.jpegData(compressionQuality: 0.8)?.base64EncodedString()
}

struct ProfileView: View {
    @EnvironmentObject var session: Session
    @EnvironmentObject var premium: Premium
    @State private var name = ""
    @State private var nickname = ""
    @State private var email = ""
    @State private var avatar = ""
    @State private var photo = ""
    // nil: a foto não mudou e não precisa ser reenviada.
    @State private var newPhoto: String?
    @State private var loaded = false
    @State private var changed = false
    @State private var error: String?
    @State private var item: PhotosPickerItem?
    @State private var choosing = false
    @State private var confirming = false

    var body: some View {
        Screen(title: "Perfil") {
            Section {
                VStack(spacing: 8) {
                    AvatarImage(avatar: avatar, photo: photo, size: 112)
                    if !nickname.isEmpty { Text("@\(nickname)").font(.headline) }
                }
                .frame(maxWidth: .infinity)
                Button { choosing = true } label: { Label("Escolher personagem", systemImage: "face.smiling") }
                PhotosPicker(selection: $item, matching: .images) { Label("Usar uma foto minha", systemImage: "photo") }
            }
            Section {
                if let progress = session.progress {
                    NavigationLink { QuestsView() } label: { LevelRow(progress: progress) }
                }
                NavigationLink { NotificationsView() } label: {
                    Label("Notificações", systemImage: "bell")
                }
                .badge(Int(session.progress?.unread ?? 0))
            }
            Section("Dados") {
                HStack {
                    Text("Nome")
                    TextField("Seu nome", text: edit($name, limit: 80)).multilineTextAlignment(.trailing)
                }
                HStack {
                    Text("Apelido")
                    TextField("Nickname", text: edit($nickname, limit: 30))
                        .multilineTextAlignment(.trailing)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
                LabeledContent("E-mail", value: email)
                ErrorText(message: error)
            }
            Section {
                NavigationLink { PremiumView() } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(premium.active ? "⭐ Premium ativo" : "⭐ Assinar Premium")
                        Hint(premium.active ? "Sem anúncios. Gerenciar assinatura" : "Sem anúncios · 14 dias grátis")
                    }
                }
            }
            Section("Tema") {
                Picker("Tema", selection: $session.theme) {
                    ForEach(AppTheme.allCases) { theme in
                        HStack(spacing: 12) {
                            Circle()
                                .fill(theme.palette.swatch)
                                .overlay(Circle().strokeBorder(theme.palette.accent, lineWidth: 4))
                                .frame(width: 28, height: 28)
                            Text(theme.title)
                        }
                        .tag(theme)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
                Picker("Aparência", selection: $session.appearance) {
                    ForEach(Appearance.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                Toggle("Tema segue a loja aberta", isOn: $session.themeFollowsStore)
            }
            if Biometrics.available {
                Section {
                    Toggle("Entrar com \(Biometrics.name)", isOn: $session.biometricsOn)
                } footer: {
                    Text("Pede ao abrir o app e guarda o login cifrado neste aparelho.")
                }
            }
            Section {
                NavigationLink { WishlistView() } label: { Label("Lista de desejos", systemImage: "heart") }
            }
            Section {
                Button("Sair") { session.logout() }
                Button("Excluir minha conta", role: .destructive) { confirming = true }
            }
        }
        .toolbar {
            Button("Salvar") { Task { @MainActor in await save() } }
                .disabled(!loaded || !changed)
        }
        .task { await load() }
        .onAppear { Task { @MainActor in _ = await session.refreshProgress() } }
        .onChange(of: item) {
            guard let item else { return }
            Task { @MainActor in
                if let data = try? await item.loadTransferable(type: Data.self), let encoded = encodePhoto(data) {
                    photo = encoded
                    newPhoto = encoded
                    avatar = Avatars.shared.PHOTO
                    changed = true
                } else {
                    error = "Não consegui abrir essa imagem."
                }
                self.item = nil
            }
        }
        .sheet(isPresented: $choosing) {
            CharacterPicker(selected: avatar) {
                avatar = $0
                changed = true
            }
        }
        .confirmationDialog("Excluir conta?", isPresented: $confirming, titleVisibility: .visible) {
            Button("Excluir", role: .destructive) {
                Task { @MainActor in
                    error = (try? await session.auth.deleteAccount()) ?? nil
                    if error == nil {
                        session.forgetLogin()
                        session.signedOut()
                    }
                }
            }
        } message: {
            Text("Apaga sua conta, a foto, as chaves das lojas, a lista de jogos e a de desejos. Não dá para desfazer.")
        }
    }

    private func edit(_ value: Binding<String>, limit: Int) -> Binding<String> {
        Binding(get: { value.wrappedValue }, set: {
            if $0 != value.wrappedValue { changed = true }
            value.wrappedValue = String($0.prefix(limit))
        })
    }

    @MainActor
    private func load() async {
        guard !changed, let result = try? await session.auth.profile() else { return }
        error = result.error
        guard let profile = result.profile else { return }
        name = profile.name
        nickname = profile.nickname
        email = profile.email
        avatar = profile.avatar
        photo = profile.photo
        loaded = true
    }

    @MainActor
    private func save() async {
        guard let result = try? await session.auth.saveProfile(name: name, nickname: nickname, avatar: avatar, photo: newPhoto) else { return }
        error = result.error
        guard result.profile != nil else { return }
        changed = false
        newPhoto = nil
        session.user = session.auth.currentUser()
    }
}

/// Personagens originais do app, separados por plataforma.
private struct CharacterPicker: View {
    @Environment(\.dismiss) private var dismiss
    let selected: String
    let onPick: (String) -> Void
    @State private var group = Store.nintendo

    var body: some View {
        NavigationStack {
            ScrollView {
                Picker("Grupo", selection: $group) {
                    ForEach(Store.entries, id: \.name) { Text($0.shortTitle).tag($0) }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)
                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 20) {
                    ForEach(Avatars.shared.of(group: group), id: \.id) { option in
                        Button {
                            onPick(option.id)
                            dismiss()
                        } label: {
                            VStack {
                                AvatarImage(avatar: option.id, photo: "", size: 100)
                                    .padding(4)
                                    .overlay(Circle().stroke(.tint, lineWidth: option.id == selected ? 4 : 0))
                                Text(option.name).font(.subheadline).foregroundStyle(.primary)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding()
            }
            .navigationTitle("Personagens")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Fechar") { dismiss() } }
            }
        }
    }
}
