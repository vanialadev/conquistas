package app.vaniala.achievements.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Entrada: o troféu começa pequeno, balança, cresce até cobrir a tela e revela o Início. */
@Composable
fun TrophyIntro(onFinish: () -> Unit) {
    val scale = remember { Animatable(0.15f) }
    val tilt = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        coroutineScope {
            val pop = async { scale.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
            listOf(-16f, 16f, -13f, 13f, -8f, 8f, 0f).forEach { tilt.animateTo(it, tween(140)) }
            pop.await()
        }
        coroutineScope {
            val grow = async { scale.animateTo(18f, tween(650, easing = FastOutLinearInEasing)) }
            val fade = async { alpha.animateTo(0f, tween(250, delayMillis = 450)) }
            grow.await()
            fade.await()
        }
        onFinish()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }
            .background(MaterialTheme.colorScheme.background)
            // Segura os toques enquanto a animação roda.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.trophy),
            "Conquistas",
            Modifier.size(160.dp).graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                rotationZ = tilt.value
            },
        )
    }
}
