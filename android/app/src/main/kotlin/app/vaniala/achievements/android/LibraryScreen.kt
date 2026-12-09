package app.vaniala.achievements.android

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.AchievementsResult
import app.vaniala.achievements.GameStatus
import app.vaniala.achievements.GoalPeriod
import app.vaniala.achievements.Library
import app.vaniala.achievements.StatusChoice
import app.vaniala.achievements.Store

/** Busca por nome, com os chips de plataforma. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(session: Session, onGame: (Int) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var store by rememberSaveable { mutableStateOf<Store?>(null) }
    val action = rememberAction()
    LaunchedEffect(Unit) { action.run { session.refresh() } }
    val result = session.library
    val games = Library.filter(result?.items.orEmpty(), query, store, null)
    Screen("Busca") {
        SearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    query = query,
                    onQueryChange = { query = it },
                    onSearch = {},
                    expanded = false,
                    onExpandedChange = {},
                    placeholder = { Text("Buscar nos seus jogos") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "Limpar") }
                    },
                )
            },
            expanded = false,
            onExpandedChange = {},
            windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
            modifier = Modifier.fillMaxWidth(),
        ) {}
        Chips(listOf(null) + Store.entries, store, { it?.shortTitle ?: "Todas" }) { store = it }
        ErrorText(action.error ?: result?.error)
        if (result == null && action.busy) CircularProgressIndicator()
        if (result != null && result.error == null && games.isEmpty()) {
            Note(if (result.items.isEmpty()) "Conecte uma conta no Início para ver seus jogos." else "Nenhum jogo encontrado.")
        }
        // O filtro de plataforma também escolhe qual cópia abrir.
        games.forEach { game -> GameItem(game) { onGame((game.copies.firstOrNull { it.store == store } ?: game.copies.first()).id) } }
    }
}

/** Seus jogos separados por status. */
@Composable
fun AchievementsScreen(session: Session, onGame: (Int) -> Unit) {
    var status by rememberSaveable { mutableStateOf<GameStatus?>(null) }
    val action = rememberAction()
    val load = { action.run { session.refresh() } }
    LaunchedEffect(Unit) { load() }
    val result = session.library
    val games = Library.filter(result?.items.orEmpty(), "", null, status)
    Screen("Conquistas", refreshing = action.busy, onRefresh = load) {
        Chips(listOf(null) + GameStatus.entries, status, { it?.title ?: "Todos" }) { status = it }
        ErrorText(action.error ?: result?.error)
        if (result != null && result.error == null && games.isEmpty()) {
            Note(if (result.items.isEmpty()) "Conecte uma conta no Início para ver seus jogos." else "Nenhum jogo com esse status.")
        }
        games.forEach { game ->
            GameItem(game) { onGame((game.copies.firstOrNull { it.status == status } ?: game.copies.first()).id) }
        }
    }
}

private enum class Tab(val title: String) { ALL("Todas"), DONE("Feitas"), MISSING("Faltam") }

/** Todas as conquistas de um jogo, com troca de plataforma quando há mais de uma cópia. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(session: Session, gameId: Int, onBack: () -> Unit, onCompare: (Int) -> Unit) {
    var selected by rememberSaveable { mutableStateOf(gameId) }
    var tab by rememberSaveable { mutableStateOf(Tab.ALL) }
    val action = rememberAction()
    val game = session.library?.items?.firstOrNull { group -> group.copies.any { it.id == selected } }
    val copy = game?.copies?.firstOrNull { it.id == selected }
    val loaded by produceState<AchievementsResult?>(null, selected) {
        value = null
        value = session.achievements.achievements(selected)
    }
    val list = loaded?.items.orEmpty().filter { tab == Tab.ALL || (tab == Tab.DONE) == it.unlocked }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    StoreTheme(session, copy?.store) { Screen(game?.title ?: "Jogo", onBack) {
        if (game == null || copy == null) {
            Note("Jogo não encontrado. Volte e atualize a biblioteca.")
            return@Screen
        }
        Cover(game.image, game.title, 96.dp)
        if (game.copies.size > 1) Chips(game.copies, copy, { it.store.shortTitle }) { selected = it.id }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Hint("${copy.summary} · ${copy.label}")
            if (copy.total > 0) Progress(copy.progress)
        }
        if (copy.status != GameStatus.COMPLETE) {
            val choice = if (copy.marked) StatusChoice.entries.firstOrNull { it.name == copy.status.name } else StatusChoice.AUTO
            Chips(StatusChoice.entries, choice, { it?.title.orEmpty() }) { picked ->
                if (picked != null) action.run { session.achievements.setStatus(copy.id, picked) ?: session.refresh() }
            }
        }
        var marked by rememberSaveable(selected) { mutableStateOf(false) }
        MainButton(if (marked) "Marcado no calendário" else "Joguei hoje", enabled = !marked && !action.busy) {
            action.run(onSuccess = { marked = true }) { session.community.markPlayed(copy.id) }
        }
        if (copy.total > 0 && copy.status != GameStatus.COMPLETE) {
            var period by rememberSaveable { mutableStateOf(GoalPeriod.MONTH) }
            var created by rememberSaveable(selected) { mutableStateOf<GoalPeriod?>(null) }
            Hint("Meta: completar em")
            Chips(GoalPeriod.entries, period, { it.title }) { period = it }
            MainButton(if (created == period) "Meta salva" else "Criar meta", enabled = created != period && !action.busy) {
                val chosen = period
                action.run(onSuccess = { created = chosen }) { session.game.addGoal(copy.id, chosen) }
            }
        }
        MainButton("Comparar com um amigo") { onCompare(copy.id) }
        GameExtras(session, selected, loaded)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Tab.entries.forEachIndexed { index, option ->
                SegmentedButton(tab == option, { tab = option }, SegmentedButtonDefaults.itemShape(index, Tab.entries.size)) {
                    Text(option.title)
                }
            }
        }
        ErrorText(action.error ?: loaded?.error)
        if (loaded == null) CircularProgressIndicator()
        loaded?.note?.let { Note(it) }
        list.forEach { achievement ->
            Item(
                achievement.name,
                { Cover(achievement.image, "★", 44.dp) },
                trailing = {
                    if (achievement.unlocked) {
                        IconButton({ scope.launch { shareAchievement(context, game.title, achievement, copy.store) } }) {
                            Icon(Icons.Default.Share, "Compartilhar ${achievement.name}")
                        }
                    } else {
                        Icon(Icons.Default.Lock, "Bloqueada", tint = MaterialTheme.colorScheme.outline)
                    }
                },
            ) {
                Column {
                    if (achievement.ultraRare) Tag("💎 Ultra rara")
                    if (achievement.missable) Tag("⚠️ Pode ficar perdida")
                    if (achievement.multiplayer) Tag("👥 Multiplayer")
                    if (achievement.description.isNotEmpty()) Hint(achievement.description)
                    Hint(listOf(achievement.reward(copy.store), achievement.details).filter { it.isNotEmpty() }.joinToString(" · "))
                }
            }
        }
    } }
}
