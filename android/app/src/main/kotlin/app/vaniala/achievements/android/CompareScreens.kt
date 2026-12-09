package app.vaniala.achievements.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.ComparedFriend
import app.vaniala.achievements.ComparedFriendsResult
import app.vaniala.achievements.ComparisonResult
import app.vaniala.achievements.EvolutionResult
import app.vaniala.achievements.ScoreSeries

@Composable
fun CompareScreen(session: Session, gameId: Int, onBack: () -> Unit) {
    val group = session.library?.items?.firstOrNull { game -> game.copies.any { it.id == gameId } }
    val copy = group?.copies?.firstOrNull { it.id == gameId }
    val friends by produceState<ComparedFriendsResult?>(null, gameId) { value = session.game.comparableFriends(gameId) }
    var picked by remember { mutableStateOf<ComparedFriend?>(null) }
    val selected = picked ?: friends?.items?.firstOrNull()
    val result by produceState<ComparisonResult?>(null, selected?.id) {
        value = null
        value = selected?.let { session.game.compare(gameId, it.id) }
    }
    StoreTheme(session, copy?.store) {
        Screen("Comparar", onBack) {
            group?.let { Text(it.title, style = MaterialTheme.typography.titleLarge) }
            ErrorText(friends?.error ?: result?.error)
            if (friends == null) CircularProgressIndicator()
            if (friends?.error == null && friends?.items?.isEmpty() == true) Note("Nenhum amigo tem este jogo nesta loja.")
            val friend = selected ?: return@Screen
            Chips(friends?.items.orEmpty(), friend, { it.name }) { picked = it }
            Item("Você", {}) { Hint(copy?.label.orEmpty()) }
            Item(friend.name, { AvatarImage(friend.avatar, friend.photo, 40.dp) }) { Hint(friend.summary) }
            if (result == null) CircularProgressIndicator()
            val comparison = result?.comparison ?: return@Screen
            comparison.note?.let { Note(it) }
            comparison.items.forEach { item ->
                Item(
                    item.name,
                    { Cover(item.image, "★", 44.dp) },
                    trailing = { Text("${if (item.mine) "✅" else "—"}  ${if (item.theirs) "✅" else "—"}") },
                ) { Hint(item.summary.replace("quem você compara", friend.name)) }
            }
        }
    }
}

@Composable
fun EvolutionScreen(session: Session, onBack: () -> Unit) {
    val result by produceState<EvolutionResult?>(null) { value = session.game.evolution() }
    Screen("Evolução", onBack) {
        ErrorText(result?.error)
        if (result == null) CircularProgressIndicator()
        if (result?.error == null && result?.items?.isEmpty() == true) Note("Conecte uma conta para começar o seu histórico.")
        result?.items?.forEach { Chart(it) }
        if (result?.items?.isNotEmpty() == true) Note("O histórico começa nesta versão e ganha um ponto por dia em que você sincroniza ou abre esta tela.")
    }
}

/** Linha simples do menor ao maior valor do período. */
@Composable
private fun Chart(series: ScoreSeries) {
    val color = MaterialTheme.colorScheme.primary
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(series.store.shortTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Hint(series.summary)
            val values = series.points.map { it.value }
            val low = values.min()
            val range = (values.max() - low).coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(96.dp).padding(6.dp)) {
                val points = values.mapIndexed { index, value ->
                    val x = if (values.size == 1) size.width / 2 else size.width * index / (values.size - 1)
                    Offset(x, size.height - size.height * (value - low) / range)
                }
                points.zipWithNext().forEach { (from, to) -> drawLine(color, from, to, 3.dp.toPx(), StrokeCap.Round) }
                points.forEach { drawCircle(color, 4.dp.toPx(), it) }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Hint(series.points.first().date)
                if (series.points.size > 1) Hint(series.points.last().date)
            }
        }
    }
}
