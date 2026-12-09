package app.vaniala.achievements

data class LibraryResult(val items: List<LibraryGame>, val error: String?)
data class AchievementsResult(val items: List<Achievement>, val note: String?, val error: String?)
data class WishlistResult(val items: List<Wish>, val error: String?)

/** As funções que devolvem String? retornam a mensagem de erro, ou null em caso de sucesso. */
class AchievementsRepository(private val api: Api) {
    suspend fun library(): LibraryResult {
        var items = emptyList<LibraryGame>()
        val error = errorOf { items = api.library() }
        return LibraryResult(items, error)
    }

    suspend fun achievements(gameId: Int): AchievementsResult {
        var list = AchievementList()
        val error = errorOf { list = api.achievements(gameId) }
        return AchievementsResult(list.items, list.note, error)
    }

    suspend fun setStatus(gameId: Int, status: StatusChoice): String? = errorOf { api.setStatus(gameId, status) }

    suspend fun wishlist(): WishlistResult {
        var items = emptyList<Wish>()
        val error = errorOf { items = api.wishlist() }
        return WishlistResult(items, error)
    }

    suspend fun addWish(title: String, store: Store): String? =
        if (title.isBlank()) "Digite o nome do jogo."
        else errorOf { api.addWish(WishRequest(title.trim(), store)) }

    suspend fun removeWish(id: Int): String? = errorOf { api.removeWish(id) }
}
