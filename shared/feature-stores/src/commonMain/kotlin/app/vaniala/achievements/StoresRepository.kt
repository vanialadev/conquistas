package app.vaniala.achievements

data class ConnectionsResult(val items: List<Connection>, val error: String?)

/** As funções que devolvem String? retornam a mensagem de erro, ou null em caso de sucesso. */
class StoresRepository(private val api: Api) {
    suspend fun connections(): ConnectionsResult {
        var items = emptyList<Connection>()
        val error = errorOf { items = api.connections() }
        return ConnectionsResult(items, error)
    }

    suspend fun connectXbox(apiKey: String): String? =
        if (apiKey.isBlank()) "Cole a chave da API do OpenXBL."
        else errorOf { api.connect(Store.XBOX, ConnectRequest(apiKey.trim())) }

    suspend fun connectPlayStation(npsso: String): String? =
        if (npsso.isBlank()) "Cole o token npsso."
        else errorOf { api.connect(Store.PLAYSTATION, ConnectRequest(npsso.trim())) }

    suspend fun connectRetroArch(username: String, apiKey: String): String? =
        if (username.isBlank() || apiKey.isBlank()) "Preencha o usuário e a chave de API."
        else errorOf { api.connect(Store.RETROARCH, ConnectRequest(apiKey.trim(), username.trim())) }

    /** Só o link ou o ID do perfil: a chave da Steam fica no servidor. */
    suspend fun connectSteam(profile: String): String? =
        if (profile.isBlank()) "Cole o link do seu perfil da Steam."
        else errorOf { api.connect(Store.STEAM, ConnectRequest(profile.trim())) }

    suspend fun importSwitch(content: String): String? = when {
        content.isBlank() -> "Não consegui ler esse arquivo."
        content.length > 1_000_000 -> "Arquivo grande demais para ser do TrophyNX."
        else -> errorOf { api.importSwitch(content) }
    }

    suspend fun addManualGame(title: String, unlocked: String, total: String): String? {
        val done = unlocked.trim().toIntOrNull()
        val all = total.trim().toIntOrNull()
        if (done == null || all == null) return "Use só números."
        return Validators.manualGame(title, done, all) ?: errorOf { api.addGame(Game(title.trim(), done, all)) }
    }

    suspend fun sync(store: Store): String? = errorOf { api.sync(store) }

    suspend fun disconnect(store: Store): String? = errorOf { api.disconnect(store) }
}
