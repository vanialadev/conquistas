package app.vaniala.achievements.android

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STORED = "A chave fica guardada cifrada no servidor, só para buscar suas conquistas."

@Composable
fun XboxScreen(session: Session, onBack: () -> Unit, onDone: () -> Unit) {
    var key by rememberSaveable { mutableStateOf("") }
    val action = rememberAction()
    Screen("Xbox", onBack) {
        Hint("Entre em xbl.io com sua conta Microsoft, copie sua chave de API e cole aqui.")
        Field("Chave da API do OpenXBL", key, { key = it }, password = true)
        ErrorText(action.error)
        MainButton("Conectar", !action.busy) {
            action.run(onDone) { session.stores.connectXbox(key) }
        }
        Hint("Plano grátis: 150 requisições por hora.")
        Note(STORED)
    }
}

@Composable
fun PlayStationScreen(session: Session, onBack: () -> Unit, onDone: () -> Unit) {
    var token by rememberSaveable { mutableStateOf("") }
    val action = rememberAction()
    Screen("PlayStation", onBack) {
        Field("Token npsso (cole aqui)", token, { token = it }, password = true)
        ErrorText(action.error)
        MainButton("Conectar", !action.busy) {
            action.run(onDone) { session.stores.connectPlayStation(token) }
        }
        Note(
            "API não oficial. Você pega o token no site da PSN e cola aqui. Dura uns 2 meses, depois repete. " +
                "A Sony não autoriza: há risco de bloqueio da conta.",
        )
        Note(STORED)
    }
}

@Composable
fun RetroArchScreen(session: Session, onBack: () -> Unit, onDone: () -> Unit) {
    var user by rememberSaveable { mutableStateOf("") }
    var key by rememberSaveable { mutableStateOf("") }
    val action = rememberAction()
    Screen("RetroArch", onBack) {
        Hint("Via RetroAchievements (oficial). A chave está em Settings, no campo Web API Key.")
        Field("Usuário RetroAchievements", user, { user = it })
        Field("Chave de API", key, { key = it }, password = true)
        ErrorText(action.error)
        MainButton("Conectar", !action.busy) {
            action.run(onDone) { session.stores.connectRetroArch(user, key) }
        }
        Note(STORED)
    }
}

@Composable
fun SteamScreen(session: Session, onBack: () -> Unit, onDone: () -> Unit) {
    var profile by rememberSaveable { mutableStateOf("") }
    val action = rememberAction()
    Screen("Steam", onBack) {
        Hint("Via API oficial da Steam. Cole o link do seu perfil (steamcommunity.com/id/…) ou o seu ID de 17 números.")
        Field("Link ou ID do perfil", profile, { profile = it })
        ErrorText(action.error)
        MainButton("Conectar", !action.busy) {
            action.run(onDone) { session.stores.connectSteam(profile) }
        }
        Note("Na Steam, deixe o perfil e os \"detalhes dos jogos\" como públicos (Perfil > Editar perfil > Privacidade). Nenhuma senha é pedida.")
    }
}

@Composable
fun SwitchScreen(session: Session, onBack: () -> Unit, onDone: () -> Unit) {
    var manual by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var unlocked by rememberSaveable { mutableStateOf("") }
    var total by rememberSaveable { mutableStateOf("") }
    val action = rememberAction()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) action.run(onDone) {
            val content = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            }
            session.stores.importSwitch(content.orEmpty())
        }
    }
    Screen("Switch", onBack) {
        Hint("A Nintendo não tem conquistas. Com o TrophyNX (Switch modificado), copie o log.txt do cartão SD para o celular.")
        MainButton("Importar log.txt", !action.busy) {
            picker.launch(arrayOf("*/*"))
        }
        Link(if (manual) "Fechar preenchimento manual" else "ou preencher manualmente") { manual = !manual }
        if (manual) {
            Field("Nome do jogo", title, { title = it })
            Field("Conquistas desbloqueadas", unlocked, { unlocked = it }, keyboard = KeyboardType.Number)
            Field("Total de conquistas", total, { total = it }, keyboard = KeyboardType.Number)
            MainButton("Salvar jogo", enabled = !action.busy) {
                action.run(onDone) { session.stores.addManualGame(title, unlocked, total) }
            }
        }
        ErrorText(action.error)
        Note("sdmc:/switch/TrophyNX/log.txt\n(o unlocks/<seu-usuario>.json também serve, mas sem nomes dos jogos)\nUsar homebrew viola os termos da Nintendo e pode banir o console.")
    }
}
