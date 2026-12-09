package app.vaniala.achievements.android

import android.app.Activity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext

private val BENEFITS = listOf(
    "Sem anúncios em todo o app",
    "Apoia o desenvolvimento de novas lojas e recursos",
    "Cancele quando quiser, pela Google Play",
)

@Composable
fun PremiumScreen(session: Session, onBack: () -> Unit) {
    val billing = session.billing
    val activity = LocalContext.current as Activity
    LaunchedEffect(Unit) { billing.refresh() }
    Screen("Premium", onBack) {
        if (billing.premium) {
            Text("Você é Premium 🎉", style = MaterialTheme.typography.titleLarge)
            Hint("Obrigada por apoiar o app! Para trocar de plano ou cancelar, abra a Google Play > Pagamentos e assinaturas > Assinaturas.")
        } else {
            Text("Conquistas Premium", style = MaterialTheme.typography.titleLarge)
            Column { BENEFITS.forEach { Hint("✓ $it") } }
            billing.plans.forEach { plan ->
                val trial = if (plan.trialDays > 0) "Comece com ${plan.trialDays} dias grátis. " else ""
                MainButton(if (plan.trialDays > 0) "${plan.title}: ${plan.trialDays} dias grátis" else "${plan.title}: ${plan.price}") { billing.buy(activity, plan) }
                Hint("$trial${plan.price} por período depois. Renova sozinha até você cancelar.")
            }
            billing.message?.let { ErrorText(it) }
            Note("O pagamento é feito pela Google Play. Cancelando antes do fim do período grátis, nada é cobrado.")
        }
    }
}
