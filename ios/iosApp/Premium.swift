import StoreKit
import SwiftUI

/// Assinatura Premium pela App Store (StoreKit 2). A loja é a fonte da verdade: o app consulta ao abrir.
/// Os planos e os 14 dias grátis são criados no App Store Connect.
@MainActor
final class Premium: ObservableObject {
    static let ids = ["premium_mensal", "premium_anual"]

    /// Guardado para abrir sem anúncio mesmo sem internet; a consulta à loja corrige se mudou.
    @Published var active = UserDefaults.standard.bool(forKey: "premium")
    @Published var products: [Product] = []
    @Published var trialEligible = false
    @Published var message: String?
    private var updates: Task<Void, Never>?

    nonisolated init() {
        updates = Task { [weak self] in
            for await result in Transaction.updates {
                if case .verified(let transaction) = result { await transaction.finish() }
                await self?.refresh()
            }
        }
    }

    deinit { updates?.cancel() }

    func refresh() async {
        if let found = try? await Product.products(for: Self.ids) {
            products = found.sorted { (Self.ids.firstIndex(of: $0.id) ?? 0) < (Self.ids.firstIndex(of: $1.id) ?? 0) }
            trialEligible = await products.first?.subscription?.isEligibleForIntroOffer ?? false
        }
        var found = false
        for await result in Transaction.currentEntitlements {
            if case .verified(let transaction) = result, Self.ids.contains(transaction.productID), transaction.revocationDate == nil {
                found = true
            }
        }
        active = found
        UserDefaults.standard.set(found, forKey: "premium")
        if products.isEmpty && !active { message = "Os planos ainda não estão disponíveis nesta versão do app." }
    }

    /// Dias grátis da oferta de introdução, ou 0.
    func trialDays(_ product: Product) -> Int {
        guard trialEligible, let offer = product.subscription?.introductoryOffer, offer.paymentMode == .freeTrial else { return 0 }
        let unit = switch offer.period.unit {
        case .day: 1
        case .week: 7
        case .month: 30
        default: 365
        }
        return offer.period.value * unit
    }

    func buy(_ product: Product) async {
        do {
            if case .success(let result) = try await product.purchase(), case .verified(let transaction) = result {
                await transaction.finish()
                await refresh()
            }
        } catch {
            message = "A compra não foi concluída."
        }
    }

    func restore() async {
        try? await AppStore.sync()
        await refresh()
    }
}

struct PremiumView: View {
    @EnvironmentObject var premium: Premium

    var body: some View {
        Screen(title: "Premium") {
            if premium.active {
                Text("Você é Premium 🎉").font(.title3.weight(.bold))
                Hint("Obrigada por apoiar o app! Para trocar de plano ou cancelar, abra Ajustes > seu nome > Assinaturas.")
            } else {
                Text("Conquistas Premium").font(.title3.weight(.bold))
                Hint("✓ Sem anúncios em todo o app")
                Hint("✓ Apoia o desenvolvimento de novas lojas e recursos")
                Hint("✓ Cancele quando quiser, pela App Store")
                ForEach(premium.products) { product in
                    let days = premium.trialDays(product)
                    MainButton(title: days > 0 ? "\(product.displayName): \(days) dias grátis" : "\(product.displayName): \(product.displayPrice)") {
                        await premium.buy(product)
                    }
                    Hint("\(days > 0 ? "Comece com \(days) dias grátis. " : "")\(product.displayPrice) por período depois. Renova sozinha até você cancelar.")
                }
                ErrorText(message: premium.message)
                Button("Restaurar compras") { Task { await premium.restore() } }
                Note(text: "O pagamento é feito pela App Store. Cancelando antes do fim do período grátis, nada é cobrado.")
            }
        }
        .task { await premium.refresh() }
    }
}

#if canImport(GoogleMobileAds)
import GoogleMobileAds

/// Faixa de anúncio. Por padrão usa o ID de teste do Google; o real vai em ADMOB_BANNER_ID no build de loja.
struct AdBanner: UIViewRepresentable {
    func makeUIView(context: Context) -> BannerView {
        let banner = BannerView(adSize: AdSizeBanner)
        banner.adUnitID = Bundle.main.object(forInfoDictionaryKey: "ADMOB_BANNER_ID") as? String ?? "ca-app-pub-3940256099942544/2934735716"
        banner.rootViewController = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow?.rootViewController }.first
        let request = Request()
        // Não personalizados até haver tela de consentimento.
        let extras = Extras()
        extras.additionalParameters = ["npa": "1"]
        request.register(extras)
        banner.load(request)
        return banner
    }

    func updateUIView(_ view: BannerView, context: Context) {}
}

func startAds() { MobileAds.shared.start(completionHandler: nil) }
#else
struct AdBanner: View {
    var body: some View { EmptyView() }
}

func startAds() {}
#endif
