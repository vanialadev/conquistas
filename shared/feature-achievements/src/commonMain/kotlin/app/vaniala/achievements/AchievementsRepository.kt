package app.vaniala.achievements

data class GamesResult(val items: List<Game>, val error: String?)

class AchievementsRepository(private val api: Api) {
    suspend fun games(store: Store): GamesResult {
        var items = emptyList<Game>()
        val error = errorOf { items = api.games(store) }
        return GamesResult(items, error)
    }
}
