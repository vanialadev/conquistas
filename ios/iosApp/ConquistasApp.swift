import SwiftUI
import Shared

final class Session: ObservableObject {
    private let api: Api
    let auth: AuthRepository
    let stores: StoresRepository
    let achievements: AchievementsRepository
    @Published var user: User?

    init() {
        let url = Bundle.main.object(forInfoDictionaryKey: "API_URL") as? String ?? "https://vaniala-achievements.onrender.com"
        api = Api(baseUrl: url, store: KeychainStore())
        auth = AuthRepository(api: api)
        stores = StoresRepository(api: api)
        achievements = AchievementsRepository(api: api)
        user = auth.currentUser()
        api.onSessionExpired = { [weak self] in
            DispatchQueue.main.async { self?.user = nil }
        }
    }

    func logout() {
        auth.logout()
        user = nil
    }
}

@main
struct ConquistasApp: App {
    @StateObject private var session = Session()

    var body: some Scene {
        WindowGroup {
            Group {
                if session.user == nil {
                    NavigationStack { LoginView() }
                } else {
                    NavigationStack { HomeView() }
                }
            }
            .environmentObject(session)
            .tint(.ink)
            .preferredColorScheme(.light)
        }
    }
}
