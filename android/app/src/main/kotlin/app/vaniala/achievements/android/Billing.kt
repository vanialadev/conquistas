package app.vaniala.achievements.android

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.google.ads.mediation.admob.AdMobAdapter
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Um plano da assinatura, como a Google Play informa. */
class Plan(val id: String, val title: String, val price: String, val trialDays: Int, val details: ProductDetails, val offerToken: String)

/**
 * Assinatura Premium pela Google Play. A Play é a fonte da verdade: o app consulta as compras ao abrir.
 * Os planos (e os 14 dias grátis) são criados no Play Console; aqui só se lê o que a loja devolve.
 */
class Billing(private val app: Application) : PurchasesUpdatedListener {
    private val prefs = app.getSharedPreferences("assinatura", Context.MODE_PRIVATE)

    /** Guardado para abrir sem anúncio mesmo sem internet; a consulta à Play corrige se mudou. */
    var premium by mutableStateOf(prefs.getBoolean("premium", false))
        private set
    var plans by mutableStateOf<List<Plan>>(emptyList())
        private set
    var message by mutableStateOf<String?>(null)
        private set

    private val scope = MainScope()
    private val client = BillingClient.newBuilder(app)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    private suspend fun connect(): Boolean {
        if (client.isReady) return true
        val ready = CompletableDeferred<Boolean>()
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                ready.complete(result.responseCode == BillingClient.BillingResponseCode.OK)
            }
            override fun onBillingServiceDisconnected() {}
        })
        return ready.await()
    }

    /** Consulta o que a pessoa já assinou e os planos à venda. */
    suspend fun refresh() {
        if (!connect()) {
            message = "A Google Play não respondeu. Tente de novo mais tarde."
            return
        }
        val owned = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build())
        if (owned.billingResult.responseCode == BillingClient.BillingResponseCode.OK) setPremium(owned.purchasesList)
        val products = IDS.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.SUBS).build()
        }
        val found = client.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(products).build())
        plans = found.productDetailsList.orEmpty().sortedBy { IDS.indexOf(it.productId) }.mapNotNull(::plan)
        if (plans.isEmpty() && !premium) message = "Os planos ainda não estão disponíveis nesta versão do app."
    }

    private fun plan(details: ProductDetails): Plan? {
        // Prefere a oferta com período grátis; senão, o plano base.
        val offers = details.subscriptionOfferDetails.orEmpty()
        val offer = offers.firstOrNull { o -> o.pricingPhases.pricingPhaseList.any { it.priceAmountMicros == 0L } } ?: offers.firstOrNull() ?: return null
        val phases = offer.pricingPhases.pricingPhaseList
        val trial = phases.firstOrNull { it.priceAmountMicros == 0L }
        return Plan(details.productId, details.name, phases.last().formattedPrice, trial?.let { days(it.billingPeriod) } ?: 0, details, offer.offerToken)
    }

    /** "P14D" -> 14, "P2W" -> 14. */
    private fun days(period: String): Int {
        val (n, unit) = Regex("P(\\d+)([DWMY])").matchEntire(period)?.destructured ?: return 0
        return n.toInt() * when (unit) { "D" -> 1; "W" -> 7; "M" -> 30; else -> 365 }
    }

    fun buy(activity: Activity, plan: Plan) {
        val product = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(plan.details).setOfferToken(plan.offerToken).build()
        val result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product)).build())
        if (result.responseCode != BillingClient.BillingResponseCode.OK && result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
            message = "Não deu para abrir a compra. Tente de novo."
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.let(::setPremium)
            BillingClient.BillingResponseCode.USER_CANCELED -> {}
            else -> message = "A compra não foi concluída."
        }
    }

    private fun setPremium(purchases: List<Purchase>) {
        val active = purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.any(IDS::contains) }
        premium = active.isNotEmpty()
        prefs.edit().putBoolean("premium", premium).apply()
        // A Play devolve o dinheiro se a compra não for confirmada em 3 dias.
        active.filterNot { it.isAcknowledged }.forEach { purchase ->
            scope.launch { client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) }
        }
    }

    companion object {
        val IDS = listOf("premium_mensal", "premium_anual")
    }
}

/** Faixa de anúncio de teste/real conforme o build. Anúncios não personalizados até haver tela de consentimento. */
@Composable
fun AdBanner(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier.fillMaxWidth().heightIn(min = 50.dp),
        factory = { context ->
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = BuildConfig.AD_BANNER_ID
                loadAd(AdRequest.Builder().addNetworkExtrasBundle(AdMobAdapter::class.java, Bundle().apply { putString("npa", "1") }).build())
            }
        },
        onRelease = { it.destroy() },
    )
}

fun startAds(context: Context) = MobileAds.initialize(context)
