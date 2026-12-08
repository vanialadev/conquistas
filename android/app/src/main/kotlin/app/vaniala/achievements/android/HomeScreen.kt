package app.vaniala.achievements.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vaniala.achievements.Connection
import app.vaniala.achievements.ConnectionsResult
import app.vaniala.achievements.GamesResult
import app.vaniala.achievements.Store

@Composable
fun HomeScreen(session: Session, onOpen: (Connection) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var confirming by remember { mutableStateOf(false) }
    val action = rememberAction()
    val data by produceState<ConnectionsResult?>(null, attempt) { value = null; value = session.stores.connections() }
    Screen("Oi, ${session.user?.name.orEmpty()}!") {
        val result = data
        if (result == null) CircularProgressIndicator()
        result?.error?.let {
            ErrorText(it)
            MainButton("Tentar de novo") { attempt++ }
        }
        result?.items?.forEach { connection ->
            Card(
                onClick = { onOpen(connection) },
                colors = CardDefaults.cardColors(containerColor = Soft),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(connection.store.colorHex)))
                    Column {
                        Text(connection.store.title, fontWeight = FontWeight.Bold)
                        Hint(connection.status)
                    }
                }
            }
        }
        ErrorText(action.error)
        Link("Sair") { session.logout() }
        Link("Excluir minha conta") { confirming = true }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Excluir conta?") },
            text = { Text("Apaga sua conta, as chaves das lojas e a lista de jogos. Não dá para desfazer.") },
            confirmButton = {
                TextButton({
                    confirming = false
                    action.run(onSuccess = { session.user = null }) { session.auth.deleteAccount() }
                }) { Text("Excluir") }
            },
            dismissButton = { TextButton({ confirming = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun GamesScreen(session: Session, store: Store, onBack: () -> Unit, onManage: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    val action = rememberAction()
    val data by produceState<Pair<Connection?, GamesResult>?>(null, version) {
        value = session.stores.connections().items.firstOrNull { it.store == store } to session.achievements.games(store)
    }
    Screen(store.title, onBack) {
        val current = data
        if (current == null) {
            CircularProgressIndicator()
            return@Screen
        }
        val (connection, result) = current
        connection?.let { Hint("${it.achievements} conquistas · ${it.platinums} platinas") }
        ErrorText(result.error ?: action.error)
        if (result.error == null && result.items.isEmpty()) Note("Nenhum jogo por aqui ainda.")
        result.items.forEach { game ->
            Card(colors = CardDefaults.cardColors(containerColor = Soft), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFFD6D2D3)), Alignment.Center) {
                        Text(game.title.take(1), style = MaterialTheme.typography.titleLarge)
                    }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        Text(game.title, fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(
                            progress = { game.progress },
                            color = Success,
                            trackColor = Color.White,
                            drawStopIndicator = {},
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Hint(game.label)
                    }
                }
            }
        }
        if (store == Store.NINTENDO) {
            Link("Importar ou adicionar jogo", onManage)
        } else {
            MainButton(if (action.busy) "Atualizando…" else "Atualizar", enabled = !action.busy) {
                action.run(onSuccess = { version++ }) { session.stores.sync(store) }
            }
            Link("Trocar a chave", onManage)
        }
        Link("Desconectar") { action.run(onSuccess = onBack) { session.stores.disconnect(store) } }
    }
}
