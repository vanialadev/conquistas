import BackgroundTasks
import Foundation
import UserNotifications
import Shared

/// Lembretes agendados no próprio aparelho, sem servidor de push. São remarcados a cada abertura do app.
enum Reminders {
    private static let key = "reminders"
    private static var center: UNUserNotificationCenter { .current() }

    static var isOn: Bool { UserDefaults.standard.bool(forKey: key) }

    /// Devolve se os lembretes ficaram ligados (a pessoa pode negar a permissão).
    static func choose(_ on: Bool) async -> Bool {
        let allowed = on ? ((try? await center.requestAuthorization(options: [.alert, .sound])) ?? false) : false
        UserDefaults.standard.set(allowed, forKey: key)
        if allowed { schedule([]); await FirebaseSupport.enablePush() } else { cancel(); await FirebaseSupport.unregister() }
        return allowed
    }

    static func schedule(_ goals: [Goal]) {
        guard isOn else { return }
        cancel()
        add("inactive", days: 3, message: "Faz 3 dias que você não aparece. Que tal uma partida?")
        // Avisa um dia antes da meta que vence primeiro.
        if let goal = goals.filter({ !$0.done && $0.daysLeft >= 2 }).min(by: { $0.daysLeft < $1.daysLeft }) {
            add("goal", days: Int(goal.daysLeft) - 1, message: "Sua meta de \(goal.title) vence amanhã.")
        }
    }

    static let newsTask = "app.vaniala.achievements.news"

    /// O iOS decide a hora; pedimos para não ser antes de uma hora.
    static func scheduleNews() {
        guard isOn else { return }
        let request = BGAppRefreshTaskRequest(identifier: newsTask)
        request.earliestBeginDate = Date(timeIntervalSinceNow: 3600)
        try? BGTaskScheduler.shared.submit(request)
    }

    /// Confere as novidades dos amigos em segundo plano, sem servidor de push.
    @MainActor
    static func checkNews() async {
        guard isOn else { return }
        scheduleNews()
        let url = Bundle.main.object(forInfoDictionaryKey: "API_URL") as? String ?? "https://vaniala-achievements.onrender.com"
        let api = Api(baseUrl: url, store: KeychainStore())
        guard api.user != nil,
              let news = try? await ProgressRepository(api: api).news(afterId: Int32(UserDefaults.standard.integer(forKey: "lastNews")))
        else { return }
        for notice in news.suffix(5) {
            let content = UNMutableNotificationContent()
            content.title = "Conquistas"
            content.body = notice.message
            content.sound = .default
            try? await center.add(UNNotificationRequest(identifier: "news-\(notice.id)", content: content, trigger: nil))
        }
        if let last = news.last { UserDefaults.standard.set(Int(last.id), forKey: "lastNews") }
    }

    static func cancel() {
        center.removePendingNotificationRequests(withIdentifiers: ["inactive", "goal"])
    }

    private static func add(_ id: String, days: Int, message: String) {
        let content = UNMutableNotificationContent()
        content.title = "Conquistas"
        content.body = message
        content.sound = .default
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: TimeInterval(days * 86_400), repeats: false)
        center.add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
    }
}
