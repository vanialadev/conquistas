package app.vaniala.achievements

data class CalendarResult(val days: List<PlayDay>, val error: String?)
data class FriendsResult(val data: Friends, val error: String?)
data class FriendPageResult(val page: FriendPage?, val error: String?)
data class RankingResult(val entries: List<RankEntry>, val error: String?)

/** Calendário, amigos e ranking. As funções que devolvem String? retornam a mensagem de erro, ou null. */
class CommunityRepository(private val api: Api) {
    suspend fun calendar(month: CalendarMonth): CalendarResult {
        var days = emptyList<PlayDay>()
        val error = errorOf { days = api.calendar(month.key) }
        return CalendarResult(days, error)
    }

    suspend fun markPlayed(gameId: Int): String? = errorOf { api.markPlayed(gameId) }

    suspend fun friends(): FriendsResult {
        var data = Friends()
        val error = errorOf { data = api.friends() }
        return FriendsResult(data, error)
    }

    suspend fun addFriend(code: String): String? =
        if (code.isBlank()) "Digite o código do seu amigo."
        else errorOf { api.addFriend(FriendRequest(code.trim().uppercase())) }

    suspend fun accept(id: Int): String? = errorOf { api.acceptFriend(id) }
    suspend fun remove(id: Int): String? = errorOf { api.removeFriend(id) }

    suspend fun friend(id: Int): FriendPageResult {
        var page: FriendPage? = null
        val error = errorOf { page = api.friend(id) }
        return FriendPageResult(page, error)
    }

    suspend fun ranking(): RankingResult {
        var entries = emptyList<RankEntry>()
        val error = errorOf { entries = api.ranking() }
        return RankingResult(entries, error)
    }
}
