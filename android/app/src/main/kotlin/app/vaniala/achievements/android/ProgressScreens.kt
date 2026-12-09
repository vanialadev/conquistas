package app.vaniala.achievements.android

import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.GoalsResult
import app.vaniala.achievements.NoticesResult
import app.vaniala.achievements.PlayerProgress
import app.vaniala.achievements.RecapResult
import app.vaniala.achievements.SuggestionsResult
import java.util.Calendar

/** Nível, título e barra até o próximo nível. */
@Composable
fun LevelCard(progress: PlayerProgress, onClick: () -> Unit = {}) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
            Text(progress.headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Progress(progress.fraction)
            Hint(progress.remaining)
            val done = progress.quests.count { it.done }
            Hint("Missões de hoje: $done de ${progress.quests.size} · 🔥 ${progress.streakText}")
        }
    }
}

@Composable
fun QuestsScreen(session: Session, onBack: () -> Unit) {
    val action = rememberAction()
    val load = { action.run { session.refreshProgress() } }
    LaunchedEffect(Unit) { load() }
    Screen("Nível e missões", onBack, refreshing = action.busy, onRefresh = load) {
        ErrorText(action.error)
        val progress = session.progress ?: return@Screen
        LevelCard(progress)
        Text("Missões de hoje", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        progress.quests.forEach { quest ->
            Item(
                quest.name,
                {
                    Icon(
                        Icons.Default.CheckCircle,
                        if (quest.done) "Feita" else "Pendente",
                        tint = if (quest.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    )
                },
                trailing = { Text("+${quest.xp} XP") },
            )
        }
        Note(
            "Você também ganha XP por conquista (10), jogo em 100% (200), platina (100), dia jogado (15) e meta cumprida (300). " +
                "Jogos preenchidos à mão não pontuam.",
        )
        Note("Títulos: Novato, Explorador (nível 5), Caçador (10), Veterano (20), Mestre (35) e Lenda (50).")
    }
}

@Composable
fun GoalsScreen(session: Session, onBack: () -> Unit, onSuggestions: () -> Unit) {
    val action = rememberAction()
    var result by remember { mutableStateOf<GoalsResult?>(null) }
    suspend fun reload(): String? {
        result = session.game.goals()
        return result?.error
    }
    LaunchedEffect(Unit) { action.run { reload() } }
    Screen("Metas de platina", onBack) {
        ErrorText(action.error)
        if (result == null && action.busy) CircularProgressIndicator()
        val goals = result?.items.orEmpty()
        if (result?.error == null && result != null && goals.isEmpty()) Note("Nenhuma meta ainda. Abra um jogo e escolha um prazo para completar.")
        goals.forEach { goal ->
            Item(
                goal.title,
                { Cover(goal.image, goal.title) },
                trailing = {
                    if (!goal.done) IconButton({ action.run { session.game.removeGoal(goal.id) ?: reload() } }) { Icon(Icons.Default.Close, "Apagar meta") }
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Hint(goal.summary)
                    if (goal.total > 0) Progress(goal.progress)
                }
            }
        }
        MainButton("Escolher um jogo", onClick = onSuggestions)
    }
}

@Composable
fun SuggestionsScreen(session: Session, onBack: () -> Unit, onGame: (Int) -> Unit) {
    val result by produceState<SuggestionsResult?>(null) {
        session.refresh()
        value = session.game.suggestions()
    }
    Screen("O que jogar agora?", onBack) {
        ErrorText(result?.error)
        if (result == null) CircularProgressIndicator()
        if (result?.error == null && result?.items?.isEmpty() == true) Note("Comece um jogo e ele aparece aqui quando estiver a caminho dos 100%.")
        result?.items?.forEach { game ->
            Item(game.title, { Cover(game.image, game.title) }, { onGame(game.id) }) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Hint(game.summary)
                    Progress(game.progress)
                }
            }
        }
    }
}

@Composable
fun RecapScreen(session: Session, onBack: () -> Unit) {
    val now = remember { Calendar.getInstance() }
    val year = remember { now.get(Calendar.YEAR).toString() }
    val month = remember { "$year-${(now.get(Calendar.MONTH) + 1).toString().padStart(2, '0')}" }
    var whole by rememberSaveable { mutableStateOf(false) }
    val result by produceState<RecapResult?>(null, whole) {
        value = null
        value = session.game.recap(if (whole) year else month)
    }
    val context = LocalContext.current
    val title = if (whole) "Meu ano de $year" else "Meu mês de jogos"
    Screen("Retrospectiva", onBack) {
        Chips(listOf(false, true), whole, { if (it) "Este ano" else "Este mês" }) { whole = it }
        ErrorText(result?.error)
        if (result == null) CircularProgressIndicator()
        val recap = result?.recap ?: return@Screen
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                recap.lines.forEach { Text(it, style = MaterialTheme.typography.titleMedium) }
            }
        }
        MainButton("Compartilhar cartão") { shareCard(context, title, recap.lines) }
        if (recap.played.isNotEmpty()) {
            Text("O que você jogou e o que achou", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            recap.played.forEach { game ->
                Item(game.title, { Text("🎮") }) {
                    Column {
                        Hint(if (game.days == 1) "1 dia jogado" else "${game.days} dias jogados")
                        game.stars?.let { Text(app.vaniala.achievements.Stars.text(it), color = MaterialTheme.colorScheme.primary) }
                        if (game.comment.isNotEmpty()) Text(game.comment)
                    }
                }
            }
        }
        Note("Conquistas novas e jogos completados contam a partir das sincronizações feitas depois desta atualização.")
    }
}

@Composable
fun NotificationsScreen(session: Session, onBack: () -> Unit) {
    val context = LocalContext.current
    var reminders by remember { mutableStateOf(Reminders.isOn(context)) }
    val result by produceState<NoticesResult?>(null) {
        value = session.game.openNotifications()
        session.refreshProgress()
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun choose(on: Boolean) {
        reminders = on
        Reminders.choose(context, on)
        scope.launch { if (on) session.registerPush() else session.unregisterPush() }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { choose(it) }
    Screen("Notificações", onBack) {
        Item(
            "Avisos no celular",
            leading = {},
            trailing = {
                Switch(reminders, { on ->
                    val needsPermission = on && Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    if (needsPermission) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else choose(on)
                })
            },
        ) { Hint("Metas para vencer, 3 dias sem abrir o app e novidades de amigos (o celular confere de hora em hora, pode atrasar).") }
        ErrorText(result?.error)
        if (result == null) CircularProgressIndicator()
        if (result?.error == null && result?.items?.isEmpty() == true) Note("Nenhuma notificação por enquanto.")
        result?.items?.forEach { notice ->
            Item(
                notice.message,
                { Text(notice.emoji, style = MaterialTheme.typography.headlineSmall) },
                trailing = if (notice.read) null else ({ Text("Nova", color = MaterialTheme.colorScheme.primary) }),
            ) { Hint(notice.date) }
        }
    }
}
