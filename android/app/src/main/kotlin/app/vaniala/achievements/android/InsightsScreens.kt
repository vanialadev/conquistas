package app.vaniala.achievements.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.AchievementsResult
import app.vaniala.achievements.DiaryResult
import app.vaniala.achievements.FlagKind
import app.vaniala.achievements.Flagged
import app.vaniala.achievements.InsightsResult
import app.vaniala.achievements.PartnersResult
import app.vaniala.achievements.QuickResult
import app.vaniala.achievements.Review
import app.vaniala.achievements.Stars
import app.vaniala.achievements.thousands

private val grades: List<Int?> = (0..Stars.MAX).toList()

/** Aviso ao abrir o jogo: conquistas que podem ficar impossíveis, com o ponto sem retorno e a fonte. */
@Composable
private fun AlertsCard(alerts: List<Flagged>) {
    if (alerts.isEmpty()) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp)) {
            Text("⚠️ Cuidado: pode ficar impossível", fontWeight = FontWeight.Bold)
            alerts.forEach { alert ->
                Column {
                    Text(alert.achievement, fontWeight = FontWeight.SemiBold)
                    Text("Ponto sem retorno: ${alert.note}")
                    Text("Fonte: ${alert.source}", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** Tudo o que a tela do jogo ganhou: alerta, tempo estimado, parceiro de multiplayer, diário e sugestão. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameExtras(session: Session, gameId: Int, loaded: AchievementsResult?) {
    val insights by produceState<InsightsResult?>(null, gameId) {
        value = null
        value = session.achievements.insights(gameId)
    }
    var partnerFor by remember(gameId) { mutableStateOf<Flagged?>(null) }
    var suggesting by rememberSaveable(gameId) { mutableStateOf(false) }

    loaded?.let { AlertsCard(it.alerts) }
    insights?.takeIf { it.error == null }?.let { result ->
        Hint(
            result.insights.estimate?.let { "Tempo estimado para completar: ${it.label}. É uma estimativa, não uma garantia." }
                ?: "Ainda há poucos jogadores para estimar o tempo deste jogo.",
        )
    }
    loaded?.multiplayer?.forEach { entry ->
        Item("👥 ${entry.achievement}", { Text("👥") }, trailing = { TextButton({ partnerFor = entry }) { Text("Procurar parceiro") } }) {
            Column {
                Hint(entry.note.ifEmpty { "Exige mais de um jogador." })
                Hint("Fonte: ${entry.source}")
            }
        }
    }
    insights?.takeIf { it.error == null }?.let { ReviewCard(session, gameId, it.insights.review) }
    TextButton({ suggesting = true }, Modifier.fillMaxWidth()) { Text("Sugerir marcação (perdível ou multiplayer)") }

    partnerFor?.let { PartnerSheet(session, gameId, it) { partnerFor = null } }
    if (suggesting) SuggestSheet(session, gameId) { suggesting = false }
}

@Composable
private fun ReviewCard(session: Session, gameId: Int, current: Review?) {
    var stars by rememberSaveable(gameId, current) { mutableStateOf(current?.stars) }
    var comment by rememberSaveable(gameId, current) { mutableStateOf(current?.comment.orEmpty()) }
    var saved by remember(gameId, current) { mutableStateOf(current != null) }
    var existing by remember(gameId, current) { mutableStateOf(current != null) }
    val action = rememberAction()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) {
            Text("Meu diário", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Hint("Só você vê. Entra na sua retrospectiva.")
            Chips(grades, stars, { "$it ★" }) { stars = it; saved = false }
            OutlinedTextField(
                value = comment,
                onValueChange = { if (it.length <= 280) { comment = it; saved = false } },
                label = { Text("Comentário curto (opcional)") },
                modifier = Modifier.fillMaxWidth(),
            )
            ErrorText(action.error)
            MainButton(if (saved) "Salvo" else "Salvar", enabled = stars != null && !saved && !action.busy) {
                action.run(onSuccess = { saved = true; existing = true }) { session.achievements.saveReview(gameId, stars ?: 0, comment) }
            }
            if (existing) {
                TextButton({
                    action.run(onSuccess = { stars = null; comment = ""; saved = false; existing = false }) { session.achievements.removeReview(gameId) }
                }, enabled = !action.busy) { Text("Apagar do diário") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartnerSheet(session: Session, gameId: Int, entry: Flagged, onDismiss: () -> Unit) {
    val result by produceState<PartnersResult?>(null, entry) { value = session.achievements.partners(gameId, entry.achievement) }
    var invited by remember { mutableStateOf(setOf<Int>()) }
    val action = rememberAction()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(24.dp).navigationBarsPadding(), Arrangement.spacedBy(12.dp)) {
            Text("Procurar parceiro", style = MaterialTheme.typography.titleLarge)
            Hint(entry.achievement)
            ErrorText(result?.error ?: action.error)
            if (result == null) CircularProgressIndicator()
            result?.takeIf { it.error == null }?.partners?.let { partners ->
                if (partners.friends.isEmpty()) Note("Nenhum amigo com este jogo precisa dessa conquista agora.")
                partners.friends.forEach { friend ->
                    Item(friend.name, { AvatarImage(friend.avatar, friend.photo, 44.dp) }, trailing = {
                        TextButton(enabled = friend.id !in invited && !action.busy, onClick = {
                            action.run(onSuccess = { invited = invited + friend.id }) {
                                session.achievements.invitePartner(gameId, friend.id, entry.achievement)
                            }
                        }) { Text(if (friend.id in invited) "Chamado" else "Chamar") }
                    }) { Hint(friend.summary) }
                }
                if (partners.unchecked > 0) Hint("Não deu para consultar ${partners.unchecked} amigo(s) agora.")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SuggestSheet(session: Session, gameId: Int, onDismiss: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf(FlagKind.MISSABLE) }
    var achievement by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    val action = rememberAction()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(24.dp).navigationBarsPadding(), Arrangement.spacedBy(12.dp)) {
            Text("Sugerir marcação", style = MaterialTheme.typography.titleLarge)
            Hint("Vai para revisão e só aparece para os outros depois de aprovada.")
            Chips(FlagKind.entries, kind, { it.title }) { kind = it }
            Field("Nome exato da conquista", achievement, { achievement = it })
            Field(if (kind == FlagKind.MISSABLE) "Ponto sem retorno (ex.: antes do capítulo 5)" else "O que ela exige (ex.: 2 jogadores)", note, { note = it })
            Field("De onde saiu a informação (guia, wiki, link)", source, { source = it })
            ErrorText(action.error)
            if (sent) Note("Enviado para revisão. Obrigada por ajudar!")
            MainButton(if (sent) "Fechar" else "Enviar para revisão", enabled = !action.busy) {
                if (sent) onDismiss()
                else action.run(onSuccess = { sent = true }) { session.achievements.suggestFlag(gameId, kind, achievement, note, source) }
            }
        }
    }
}

/** Jogos que ainda faltam, do mais curto ao mais longo, com o XP que rendem. */
@Composable
fun QuickScreen(session: Session, onBack: () -> Unit, onGame: (Int) -> Unit) {
    var hours by rememberSaveable { mutableStateOf<Int?>(null) }
    val result by produceState<QuickResult?>(null, hours) {
        value = null
        value = session.achievements.quick(hours)
    }
    Screen("Platinas rápidas", onBack) {
        Chips(listOf<Int?>(null, 5, 10, 20, 50), hours, { it?.let { limit -> "até $limit h" } ?: "Todas" }) { hours = it }
        ErrorText(result?.error)
        if (result == null) CircularProgressIndicator()
        result?.takeIf { it.error == null }?.list?.let { list ->
            if (list.items.isEmpty()) {
                Note("Nenhum jogo com estimativa por aqui. Ela aparece quando pelo menos 5 jogadores do app completam o jogo.")
            } else {
                Hint("Você está no nível ${list.level}. Faltam ${thousands(list.xpToNext)} XP para o próximo.")
            }
            list.items.forEach { game ->
                Item(game.title, { Cover(game.image, game.title) }, { onGame(game.id) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Hint(game.summary)
                        Hint("+${thousands(game.xp)} XP ao completar · ${game.estimate.basis}")
                        Progress(game.unlocked.toFloat() / game.total)
                    }
                }
            }
        }
        Note("O tempo é uma estimativa: a mediana do tempo entre a primeira e a última conquista dos jogadores do app.")
    }
}

/** Nota e comentário de cada jogo. Só você vê. */
@Composable
fun DiaryScreen(session: Session, onBack: () -> Unit) {
    val result by produceState<DiaryResult?>(null) { value = session.achievements.diary() }
    Screen("Diário", onBack) {
        ErrorText(result?.error)
        if (result == null) CircularProgressIndicator()
        if (result?.error == null && result?.items?.isEmpty() == true) {
            Note("Seu diário está vazio. Abra um jogo e dê uma nota com um comentário curto.")
        }
        result?.items?.forEach { entry ->
            Item(entry.title, { Cover(entry.image, entry.title) }) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(Stars.text(entry.stars), color = MaterialTheme.colorScheme.primary)
                    if (entry.comment.isNotEmpty()) Text(entry.comment)
                    Hint(entry.date)
                }
            }
        }
        Note("Privado: só você vê o seu diário.")
    }
}
