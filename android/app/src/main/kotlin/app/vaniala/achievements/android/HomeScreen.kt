package app.vaniala.achievements.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.Connection
import app.vaniala.achievements.GameStatus
import app.vaniala.achievements.Library
import app.vaniala.achievements.Store

@Composable
private fun Stat(value: String, name: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Hint(name)
    }
}

@Composable
private fun Stats(vararg values: Pair<String, String>) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.SpaceEvenly) {
            values.forEach { (value, name) -> Stat(value, name, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Header(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

@Composable
fun HomeScreen(session: Session, onOpen: (Connection) -> Unit, onGame: (Int) -> Unit, onWishlist: () -> Unit, onCalendar: () -> Unit, go: (String) -> Unit) {
    val refresh = rememberAction()
    val load = { refresh.run { session.refresh() ?: session.refreshProgress() } }
    LaunchedEffect(Unit) { load() }
    Screen(
        "Oi, ${session.user?.name.orEmpty()}!",
        refreshing = refresh.busy,
        onRefresh = load,
        actions = {
            IconButton(onCalendar) { Icon(Icons.Default.DateRange, "Calendário") }
            IconButton(onWishlist) { Icon(Icons.Default.Favorite, "Lista de desejos") }
        },
    ) {
        val result = session.connections
        if (result == null && refresh.error == null) CircularProgressIndicator()
        ErrorText(refresh.error)
        if (refresh.error != null) MainButton("Tentar de novo", onClick = load)
        session.progress?.let { LevelCard(it) { go("quests") } }
        val games = session.library?.items.orEmpty()
        if (result != null && result.items.any { it.connected }) {
            Stats(result.items.sumOf { it.achievements }.toString() to "conquistas", Library.completed(games).toString() to "jogos 100%")
        }
        Item("Metas de platina", { Text("🎯") }, { go("goals") }) { Hint("Jogos que você quer completar") }
        Item("O que jogar agora?", { Text("🎮") }, { go("suggestions") }) { Hint("Os mais perto de 100%") }
        Item("Platinas rápidas", { Text("⚡") }, { go("quick") }) { Hint("Jogos curtos para subir de nível") }
        Item("Diário", { Text("📓") }, { go("diary") }) { Hint("Sua nota e comentário de cada jogo") }
        Item("Retrospectiva", { Text("📊") }, { go("recap") }) { Hint("Seu mês e seu ano, para compartilhar") }
        Item("Evolução", { Text("📈") }, { go("evolution") }) { Hint("Gamerscore, troféus e pontos no tempo") }
        Item("Calendário", { Icon(Icons.Default.DateRange, null) }, onCalendar) { Hint("Os dias em que você jogou") }
        val playing = Library.filter(games, "", null, GameStatus.PLAYING).take(3)
        if (playing.isNotEmpty()) {
            Header("Continuar jogando")
            playing.forEach { game -> GameItem(game) { onGame(game.copies.first { it.status == GameStatus.PLAYING }.id) } }
        }
        if (result != null) Header("Suas contas")
        result?.items?.forEach { connection ->
            Item(connection.store.title, { StoreBadge(connection.store) }, { onOpen(connection) }) {
                Column {
                    Hint(connection.details)
                    if (connection.unofficial) Tag("Beta não oficial")
                }
            }
        }
    }
}

/** Conta conectada: números e jogos dessa plataforma. */
@Composable
fun AccountScreen(session: Session, store: Store, onBack: () -> Unit, onManage: () -> Unit, onGame: (Int) -> Unit) {
    val action = rememberAction()
    LaunchedEffect(store) { action.run { session.refresh() } }
    val connection = session.connections?.items?.firstOrNull { it.store == store }
    // Só a cópia desta plataforma de cada jogo.
    val games = session.library?.items.orEmpty().mapNotNull { game ->
        game.copies.firstOrNull { it.store == store }?.let { game.copy(copies = listOf(it)) }
    }
    val sync = { action.run { session.stores.sync(store) ?: session.refresh() } }
    Screen(
        if (store == Store.NINTENDO) "Switch importado" else "${store.shortTitle} conectado",
        onBack,
        refreshing = action.busy,
        onRefresh = if (store == Store.NINTENDO) null else sync,
    ) {
        if (connection != null) {
            Stats(games.size.toString() to "jogos", connection.achievements.toString() to "conquistas", Library.completed(games).toString() to "100%")
        }
        connection?.score?.takeIf { it.isNotEmpty() }?.let { Note(it) }
        ErrorText(action.error ?: session.library?.error)
        if (store == Store.NINTENDO) {
            MainButton("Importar ou adicionar jogo", onClick = onManage)
        } else {
            Hint("Puxe para baixo para atualizar.")
        }
        if (session.library?.error == null && games.isEmpty() && !action.busy) Note("Nenhum jogo por aqui ainda.")
        games.forEach { game -> GameItem(game) { onGame(game.copies.first().id) } }
        if (store != Store.NINTENDO) Link(if (store == Store.STEAM) "Trocar o perfil" else "Trocar a chave", onManage)
        Link("Desconectar") { action.run(onSuccess = onBack) { session.stores.disconnect(store) ?: session.refresh() } }
    }
}
