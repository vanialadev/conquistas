package app.vaniala.achievements

data class LibraryResult(val items: List<LibraryGame>, val error: String?)
data class AchievementsResult(
    val items: List<Achievement>,
    val note: String?,
    val error: String?,
    val alerts: List<Flagged> = emptyList(),
    val multiplayer: List<Flagged> = emptyList(),
)
data class InsightsResult(val insights: GameInsights, val error: String?)
data class QuickResult(val list: QuickList, val error: String?)
data class PartnersResult(val partners: Partners, val error: String?)
data class DiaryResult(val items: List<DiaryEntry>, val error: String?)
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
        return AchievementsResult(list.items, list.note, error, list.alerts, list.multiplayer)
    }

    suspend fun insights(gameId: Int): InsightsResult {
        var insights = GameInsights()
        val error = errorOf { insights = api.insights(gameId) }
        return InsightsResult(insights, error)
    }

    suspend fun quick(hours: Int?): QuickResult {
        var list = QuickList()
        val error = errorOf { list = api.quick(hours) }
        return QuickResult(list, error)
    }

    suspend fun partners(gameId: Int, achievement: String): PartnersResult {
        var partners = Partners()
        val error = errorOf { partners = api.partners(gameId, achievement) }
        return PartnersResult(partners, error)
    }

    suspend fun invitePartner(gameId: Int, friendId: Int, achievement: String): String? =
        errorOf { api.invitePartner(gameId, InviteRequest(friendId, achievement)) }

    /** Sugestão para revisão: nada aparece para os outros antes de ser aprovada. */
    suspend fun suggestFlag(gameId: Int, kind: FlagKind, achievement: String, note: String, source: String): String? = when {
        achievement.isBlank() -> "Digite o nome da conquista."
        kind == FlagKind.MISSABLE && note.isBlank() -> "Diga a partir de que ponto ela fica impossível."
        source.isBlank() -> "Diga de onde veio a informação."
        else -> errorOf { api.suggestFlag(SuggestRequest(gameId, kind.name, achievement.trim(), note.trim(), source.trim())) }
    }

    suspend fun saveReview(gameId: Int, stars: Int, comment: String): String? =
        errorOf { api.saveReview(gameId, ReviewRequest(stars.coerceIn(0, Stars.MAX), comment.trim())) }

    suspend fun removeReview(gameId: Int): String? = errorOf { api.removeReview(gameId) }

    suspend fun diary(): DiaryResult {
        var items = emptyList<DiaryEntry>()
        val error = errorOf { items = api.diary() }
        return DiaryResult(items, error)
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
