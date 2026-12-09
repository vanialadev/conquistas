import SwiftUI
import Shared

final class Session: ObservableObject {
    private let api: Api
    let auth: AuthRepository
    let stores: StoresRepository
    let achievements: AchievementsRepository
    let community: CommunityRepository
    @Published var user: User?
    @Published var connections: [Connection] = []
    @Published var library: [LibraryGame] = []
    @Published var theme = AppTheme(rawValue: UserDefaults.standard.string(forKey: "theme") ?? "") ?? .playstation {
        didSet { UserDefaults.standard.set(theme.rawValue, forKey: "theme") }
    }
    @Published var appearance = Appearance(rawValue: UserDefaults.standard.string(forKey: "appearance") ?? "") ?? .system {
        didSet { UserDefaults.standard.set(appearance.rawValue, forKey: "appearance") }
    }
    /// A animação do troféu roda ao abrir o app já logado e logo depois de entrar.
    @Published var introShown = false

    init() {
        let url = Bundle.main.object(forInfoDictionaryKey: "API_URL") as? String ?? "https://vaniala-achievements.onrender.com"
        api = Api(baseUrl: url, store: KeychainStore())
        auth = AuthRepository(api: api)
        stores = StoresRepository(api: api)
        achievements = AchievementsRepository(api: api)
        community = CommunityRepository(api: api)
        user = auth.currentUser()
        api.onSessionExpired = { [weak self] in
            DispatchQueue.main.async { self?.signedOut() }
        }
    }

    /// Recarrega contas e jogos. Devolve a mensagem de erro, ou nil. Se falhar, mantém o que já estava na tela.
    @MainActor
    func refresh() async -> String? {
        guard let accounts = try? await stores.connections() else { return "Não deu para carregar. Tente de novo." }
        if let error = accounts.error { return error }
        connections = accounts.items
        guard let games = try? await achievements.library() else { return "Não deu para carregar. Tente de novo." }
        if games.error == nil { library = games.items }
        return games.error
    }

    func signedOut() {
        user = nil
        introShown = false
        connections = []
        library = []
    }

    func logout() {
        auth.logout()
        signedOut()
    }
}

@main
struct ConquistasApp: App {
    @StateObject private var session = Session()

    var body: some Scene {
        WindowGroup {
            ZStack {
                if session.user == nil {
                    NavigationStack { LoginView() }
                } else {
                    MainView()
                    if !session.introShown {
                        TrophyIntro(background: session.theme.palette.background) { session.introShown = true }
                    }
                }
            }
            .environmentObject(session)
            .tint(session.theme.palette.tint)
            .onAppear { session.appearance.apply() }
            .onChange(of: session.appearance) { session.appearance.apply() }
        }
    }
}
