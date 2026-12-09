package app.vaniala.achievements.android

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.FeedResult
import app.vaniala.achievements.FriendPageResult
import app.vaniala.achievements.FriendsResult
import app.vaniala.achievements.RankMetric
import app.vaniala.achievements.Ranked
import app.vaniala.achievements.Ranking
import app.vaniala.achievements.RankingResult

@Composable
fun FriendsScreen(session: Session, onFriend: (Int) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var code by rememberSaveable { mutableStateOf("") }
    var metric by rememberSaveable { mutableStateOf(RankMetric.ACHIEVEMENTS) }
    var friends by remember { mutableStateOf<FriendsResult?>(null) }
    var ranking by remember { mutableStateOf<RankingResult?>(null) }
    var feed by remember { mutableStateOf<FeedResult?>(null) }
    val action = rememberAction()
    val context = LocalContext.current
    suspend fun reload(): String? {
        friends = session.community.friends()
        ranking = session.community.ranking()
        feed = session.game.feed()
        return friends?.error ?: ranking?.error ?: feed?.error
    }
    val load = { action.run { reload() } }
    LaunchedEffect(Unit) { load() }
    Screen("Amigos", refreshing = action.busy, onRefresh = load) {
        TabRow(tab) {
            listOf("Amigos", "Ranking", "Mural").forEachIndexed { index, title -> Tab(tab == index, { tab = index }, text = { Text(title) }) }
        }
        ErrorText(action.error)
        if (friends == null && action.busy) CircularProgressIndicator()
        if (tab == 0) {
            val data = friends?.data ?: return@Screen
            if (data.code.isNotEmpty()) {
                Item(
                    data.code,
                    { Icon(Icons.Default.Share, null) },
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "Me adiciona no app Conquistas com o código ${data.code}")
                        context.startActivity(Intent.createChooser(send, "Enviar meu código"))
                    },
                ) { Hint("Seu código. Toque para enviar a um amigo.") }
            }
            Field("Código do amigo", code, { code = it.take(8) })
            MainButton("Enviar convite", enabled = !action.busy) {
                action.run(onSuccess = { code = "" }) { session.community.addFriend(code) ?: reload() }
            }
            data.requests.forEach { person ->
                Item(
                    person.name,
                    { AvatarImage(person.avatar, person.photo, 44.dp) },
                    trailing = {
                        Row {
                            IconButton({ action.run { session.community.accept(person.id) ?: reload() } }) { Icon(Icons.Default.Check, "Aceitar") }
                            IconButton({ action.run { session.community.remove(person.id) ?: reload() } }) { Icon(Icons.Default.Close, "Recusar") }
                        }
                    },
                ) { Hint("Quer ser seu amigo") }
            }
            if (data.friends.isEmpty()) Note("Você ainda não tem amigos aqui. Envie seu código!")
            data.friends.forEach { person ->
                Item(person.name, { AvatarImage(person.avatar, person.photo, 44.dp) }, { onFriend(person.id) }) { Hint(person.playingText) }
            }
        } else if (tab == 2) {
            val items = feed?.items.orEmpty()
            if (feed != null && feed?.error == null && items.isEmpty()) Note("Quando você ou um amigo desbloquear algo, aparece aqui.")
            items.forEach { item ->
                Item(if (item.me) "Você" else item.person.name, { AvatarImage(item.person.avatar, item.person.photo, 44.dp) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Hint("${item.text} · ${item.date}")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item.reactions.forEach { (reaction, count) ->
                                FilterChip(
                                    selected = item.mine == reaction,
                                    enabled = !item.me,
                                    onClick = { action.run { session.game.react(item, reaction) ?: reload() } },
                                    label = { Text(if (count > 0) "${reaction.emoji} $count" else reaction.emoji) },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Chips(RankMetric.entries, metric, { it.title }) { metric = it }
            val ranked = Ranking.by(metric, ranking?.entries.orEmpty())
            if (ranked.size >= 2) Podium(ranked.take(3), metric)
            ranked.forEach { (position, entry) ->
                Item(
                    if (entry.me) "${entry.name} (você)" else entry.name,
                    {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("$position", fontWeight = FontWeight.Bold)
                            AvatarImage(entry.avatar, entry.photo, 40.dp)
                        }
                    },
                    onClick = if (entry.me) null else ({ onFriend(entry.id) }),
                    trailing = { Text(metric.label(entry), style = MaterialTheme.typography.titleMedium) },
                )
            }
        }
    }
}

/** Os três primeiros: o primeiro no meio e mais alto. */
@Composable
private fun Podium(top: List<Ranked>, metric: RankMetric) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        listOfNotNull(top.getOrNull(1), top.getOrNull(0), top.getOrNull(2)).forEach { (position, entry) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                AvatarImage(entry.avatar, entry.photo, 52.dp)
                Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Hint(metric.label(entry))
                Box(
                    Modifier.fillMaxWidth().height((110 - 25 * (minOf(position, 3) - 1)).dp)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    Alignment.Center,
                ) { Text("$position", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary) }
            }
        }
    }
}

@Composable
fun FriendScreen(session: Session, friendId: Int, onBack: () -> Unit) {
    val action = rememberAction()
    val result by produceState<FriendPageResult?>(null, friendId) { value = session.community.friend(friendId) }
    val page = result?.page
    Screen(page?.person?.name ?: "Perfil", onBack) {
        ErrorText(result?.error ?: action.error)
        if (result == null) CircularProgressIndicator()
        if (page == null) return@Screen
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            AvatarImage(page.person.avatar, page.person.photo, 96.dp)
            Text("Nível ${page.person.level}", style = MaterialTheme.typography.titleMedium)
            Hint(page.person.playingText)
        }
        var notify by remember(page) { mutableStateOf(page.notify) }
        Item(
            "Avisar quando desbloquear",
            leading = {},
            trailing = {
                Switch(notify, { on -> action.run(onSuccess = { notify = on }) { session.game.setFriendNotify(friendId, on) } })
            },
        )
        val stats = page.stats
        Item("${stats.achievements} conquistas", {}) {
            Hint("${stats.games} jogos · ${stats.completed} em 100% · ${stats.platinums} platinas")
        }
        Item("Por plataforma", {}) {
            Hint("Xbox ${stats.xbox} · PlayStation ${stats.playstation} · Switch ${stats.nintendo} · RetroArch ${stats.retroarch} · Steam ${stats.steam}")
        }
        page.games.forEach { game ->
            Item(game.title, { Cover(game.image, game.title) }) {
                Column(Modifier.padding(top = 2.dp), Arrangement.spacedBy(4.dp)) {
                    Hint(game.summary)
                    if (game.total > 0) Progress(game.progress)
                }
            }
        }
        Link("Desfazer amizade") { action.run(onSuccess = onBack) { session.community.remove(friendId) } }
    }
}
