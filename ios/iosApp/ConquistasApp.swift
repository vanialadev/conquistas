import GoogleSignIn
import SwiftUI
import Shared

final class Session: ObservableObject {
    private let api: Api
    let auth: AuthRepository
    let stores: StoresRepository
    let achievements: AchievementsRepository
    let community: CommunityRepository
    let game: ProgressRepository
    /// Nível, missões e notificações não lidas.
    @Published var progress: PlayerProgress?
    @Published var user: User?
    @Published var connections: [Connection] = []
    @Published var library: [LibraryGame] = []
    @Published var theme = AppTheme(rawValue: UserDefaults.standard.string(forKey: "theme") ?? "") ?? .playstation {
        didSet { UserDefaults.standard.set(theme.rawValue, forKey: "theme") }
    }
    @Published var appearance = Appearance(rawValue: UserDefaults.standard.string(forKey: "appearance") ?? "") ?? .system {
        didSet { UserDefaults.standard.set(appearance.rawValue, forKey: "appearance") }
    }
    private let saved = KeychainStore(account: "credentials")
    let premium = Premium()
    @Published var themeFollowsStore = UserDefaults.standard.object(forKey: "themeFollowsStore") as? Bool ?? true {
        didSet { UserDefaults.standard.set(themeFollowsStore, forKey: "themeFollowsStore") }
    }
    /// Pedir Face ID ao abrir e guardar o login para entrar sem digitar. Ligado por padrão.
    @Published var biometricsOn = UserDefaults.standard.object(forKey: "biometrics") as? Bool ?? true {
        didSet {
            UserDefaults.standard.set(biometricsOn, forKey: "biometrics")
            if !biometricsOn { forgetLogin() }
        }
    }
    @Published var locked = false
    @Published var hasSavedLogin = false
    private var leftAt: Date?

    func remember(email: String, password: String) {
        guard biometricsOn, Biometrics.available else { return }
        saved.write(value: "\(email.trimmingCharacters(in: .whitespaces))\n\(password)")
        hasSavedLogin = true
    }

    func forgetLogin() {
        saved.write(value: nil)
        hasSavedLogin = false
    }

    /// Entra com o login salvo. Só chamar depois do Face ID. Devolve a mensagem de erro, ou nil.
    @MainActor
    func loginWithSaved() async -> String? {
        let parts = saved.read()?.split(separator: "\n", maxSplits: 1).map(String.init) ?? []
        guard parts.count == 2 else { return "Digite o e-mail e a senha." }
        let result = try? await auth.login(email: parts[0], password: parts[1])
        user = result?.user
        return result == nil ? "Não deu para entrar. Tente de novo." : result?.error
    }

    /// Volta a pedir o Face ID depois de 5 minutos fora do app.
    func scene(_ phase: ScenePhase) {
        if phase == .background { leftAt = Date() }
        if phase == .active, let leftAt, Date().timeIntervalSince(leftAt) > 300, user != nil, biometricsOn, Biometrics.available {
            locked = true
        }
        if phase == .active { leftAt = nil }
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
        game = ProgressRepository(api: api)
        user = auth.currentUser()
        locked = user != nil && biometricsOn && Biometrics.available
        hasSavedLogin = saved.read() != nil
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

    /// Atualiza o nível e remarca os lembretes. Devolve a mensagem de erro, ou nil.
    @MainActor
    func refreshProgress() async -> String? {
        guard let result = try? await game.progress() else { return "Não deu para carregar. Tente de novo." }
        if let value = result.progress { progress = value }
        if result.error == nil && Reminders.isOn, let goals = try? await game.goals(), goals.error == nil {
            Reminders.schedule(goals.items)
        }
        return result.error
    }

    func signedOut() {
        // Lembretes são da conta: ao sair, nada fica agendado.
        UserDefaults.standard.set(false, forKey: "reminders")
        Reminders.cancel()
        progress = nil
        user = nil
        locked = false
        introShown = false
        connections = []
        library = []
    }

    func logout() {
        // Antes de sair, avisa o servidor para parar de mandar push a este aparelho.
        Task { @MainActor in
            await FirebaseSupport.unregister()
            auth.logout()
            signedOut()
        }
    }
}

@main
struct ConquistasApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @StateObject private var session = Session()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            ZStack {
                if session.user == nil {
                    NavigationStack { LoginView() }
                } else if session.locked {
                    LockView()
                } else {
                    MainView()
                    if !session.introShown {
                        TrophyIntro(background: session.theme.palette.background) { session.introShown = true }
                    }
                }
            }
            .environmentObject(session)
            .environmentObject(session.premium)
            .task { startAds() }
            .task(id: session.user?.email) { await FirebaseSupport.sendToken() }
            .onOpenURL { GIDSignIn.sharedInstance.handle($0) }
            .tint(session.theme.palette.tint)
            .onAppear { session.appearance.apply() }
            .onChange(of: scenePhase) {
                session.scene(scenePhase)
                if scenePhase == .background { Reminders.scheduleNews() }
            }
            .onChange(of: session.appearance) { session.appearance.apply() }
        }
        .backgroundTask(.appRefresh(Reminders.newsTask)) { await Reminders.checkNews() }
    }
}
