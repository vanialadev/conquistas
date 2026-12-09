package app.vaniala.achievements

data class ProgressResult(val progress: PlayerProgress?, val error: String?)
data class GoalsResult(val items: List<Goal>, val error: String?)
data class NoticesResult(val items: List<Notice>, val error: String?)
data class FeedResult(val items: List<FeedItem>, val error: String?)
data class RecapResult(val recap: Recap?, val error: String?)
data class SuggestionsResult(val items: List<Suggestion>, val error: String?)

/** Níveis, metas, notificações, mural, retrospectiva e sugestões. */
class ProgressRepository(private val api: Api) {
    suspend fun progress(): ProgressResult {
        var progress: PlayerProgress? = null
        val error = errorOf { progress = api.progress() }
        return ProgressResult(progress, error)
    }

    suspend fun goals(): GoalsResult {
        var items = emptyList<Goal>()
        val error = errorOf { items = api.goals() }
        return GoalsResult(items, error)
    }

    suspend fun addGoal(gameId: Int, period: GoalPeriod): String? = errorOf { api.addGoal(GoalRequest(gameId, period.days)) }
    suspend fun removeGoal(id: Int): String? = errorOf { api.removeGoal(id) }

    /** Devolve a lista com o que ainda não tinha sido lido e já marca tudo como lido. */
    suspend fun openNotifications(): NoticesResult {
        var items = emptyList<Notice>()
        val error = errorOf {
            items = api.notifications()
            if (items.any { !it.read }) api.readNotifications()
        }
        return NoticesResult(items, error)
    }

    suspend fun feed(): FeedResult {
        var items = emptyList<FeedItem>()
        val error = errorOf { items = api.feed() }
        return FeedResult(items, error)
    }

    /** Tocar de novo na mesma reação tira ela. */
    suspend fun react(item: FeedItem, reaction: Reaction): String? =
        errorOf { api.react(item.id, if (item.mine == reaction) null else reaction) }

    suspend fun recap(period: String): RecapResult {
        var recap: Recap? = null
        val error = errorOf { recap = api.recap(period) }
        return RecapResult(recap, error)
    }

    suspend fun suggestions(): SuggestionsResult {
        var items = emptyList<Suggestion>()
        val error = errorOf { items = api.suggestions() }
        return SuggestionsResult(items, error)
    }
}
