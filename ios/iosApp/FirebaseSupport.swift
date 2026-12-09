import AuthenticationServices
import CryptoKit
import FirebaseAuth
import FirebaseCore
import FirebaseMessaging
import GoogleSignIn
import Shared
import SwiftUI

/// Push e login Google/Apple pelo Firebase. Sem o GoogleService-Info.plist no app, tudo isso fica desligado.
enum FirebaseSupport {
    static var available: Bool { FirebaseApp.app() != nil }

    static func configure() {
        guard Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil else { return }
        FirebaseApp.configure()
    }

    private static func api() -> Api {
        let url = Bundle.main.object(forInfoDictionaryKey: "API_URL") as? String ?? "https://vaniala-achievements.onrender.com"
        return Api(baseUrl: url, store: KeychainStore())
    }

    /// Manda ao servidor o código deste aparelho, se há login e os avisos estão ligados.
    @MainActor
    static func sendToken() async {
        guard available, Reminders.isOn, let token = UserDefaults.standard.string(forKey: "fcmToken") else { return }
        let api = api()
        guard api.user != nil else { return }
        _ = try? await ProgressRepository(api: api).registerDevice(token: token, platform: "ios")
    }

    @MainActor
    static func unregister() async {
        guard available, let token = UserDefaults.standard.string(forKey: "fcmToken") else { return }
        let api = api()
        guard api.user != nil else { return }
        _ = try? await ProgressRepository(api: api).unregisterDevice(token: token)
    }

    @MainActor
    static func enablePush() async {
        guard available else { return }
        UIApplication.shared.registerForRemoteNotifications()
        await sendToken()
    }

    /// idToken do Firebase para o servidor conferir. O servidor guarda a sessão; o Firebase não fica logado.
    private static func finish(_ credential: AuthCredential) async -> String? {
        guard let user = try? await Auth.auth().signIn(with: credential).user else { return nil }
        let token = try? await user.getIDToken()
        try? Auth.auth().signOut()
        return token
    }

    @MainActor
    static func googleIdToken() async -> String? {
        guard available, let clientID = FirebaseApp.app()?.options.clientID,
              let root = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow?.rootViewController }).first
        else { return nil }
        GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientID)
        guard let result = try? await GIDSignIn.sharedInstance.signIn(withPresenting: root),
              let idToken = result.user.idToken?.tokenString else { return nil }
        return await finish(GoogleAuthProvider.credential(withIDToken: idToken, accessToken: result.user.accessToken.tokenString))
    }

    /// Facebook pelo navegador do próprio Firebase: sem SDK do Facebook e sem pedir permissão de rastreamento.
    @MainActor
    static func facebookIdToken() async -> String? {
        guard available else { return nil }
        let provider = OAuthProvider(providerID: "facebook.com")
        provider.scopes = ["email", "public_profile"]
        guard let credential = try? await provider.credential(with: nil) else { return nil }
        return await finish(credential)
    }

    static func appleIdToken(_ authorization: ASAuthorization, nonce: String) async -> String? {
        guard available, let apple = authorization.credential as? ASAuthorizationAppleIDCredential,
              let data = apple.identityToken, let token = String(data: data, encoding: .utf8) else { return nil }
        return await finish(OAuthProvider.appleCredential(withIDToken: token, rawNonce: nonce, fullName: apple.fullName))
    }

    static func nonce() -> String {
        let chars = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-._")
        return String((0..<32).map { _ in chars.randomElement()! })
    }

    static func sha256(_ text: String) -> String {
        SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate, MessagingDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        FirebaseSupport.configure()
        if FirebaseSupport.available {
            Messaging.messaging().delegate = self
            if Reminders.isOn { application.registerForRemoteNotifications() }
        }
        return true
    }

    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let fcmToken else { return }
        UserDefaults.standard.set(fcmToken, forKey: "fcmToken")
        Task { await FirebaseSupport.sendToken() }
    }
}

/// Botões "Entrar com Google/Apple", só quando o Firebase está ligado.
struct SocialButtons: View {
    @EnvironmentObject var session: Session
    @State private var nonce = ""
    @State private var error: String?

    private func enter(_ idToken: String?) async {
        guard let idToken else { return }
        let result = try? await session.auth.loginSocial(idToken: idToken)
        error = result == nil ? "Não deu para entrar. Tente de novo." : result?.error
        session.user = result?.user
    }

    var body: some View {
        if FirebaseSupport.available {
            ErrorText(message: error)
            MainButton(title: "Entrar com Google") { await enter(await FirebaseSupport.googleIdToken()) }
            MainButton(title: "Entrar com Facebook") { await enter(await FirebaseSupport.facebookIdToken()) }
            SignInWithAppleButton(.signIn) { request in
                nonce = FirebaseSupport.nonce()
                request.requestedScopes = [.fullName, .email]
                request.nonce = FirebaseSupport.sha256(nonce)
            } onCompletion: { result in
                guard case .success(let authorization) = result else { return }
                Task { await enter(await FirebaseSupport.appleIdToken(authorization, nonce: nonce)) }
            }
            .frame(height: 48)
        }
    }
}
