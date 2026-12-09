package app.vaniala.achievements

import kotlinx.serialization.Serializable

@Serializable
data class PlayedGame(val store: Store, val title: String)

@Serializable
data class PlayDay(val day: String, val games: List<PlayedGame>) {
    val dayOfMonth: Int get() = day.takeLast(2).toInt()
    /** Plataformas do dia, sem repetir, na ordem fixa da legenda. */
    val stores: List<Store> get() = Store.entries.filter { store -> games.any { it.store == store } }
    val several: Boolean get() = stores.size > 1
}

/** Um mês do calendário. A semana começa no domingo. */
data class CalendarMonth(val year: Int, val month: Int) {
    val key: String get() = "$year-${month.toString().padStart(2, '0')}"
    val title: String get() = "${names[month - 1]} de $year"

    val days: Int
        get() = when (month) {
            2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

    /** Espaços vazios antes do dia 1 (0 = o mês começa no domingo). Método de Sakamoto. */
    val leadingBlanks: Int
        get() {
            val offsets = intArrayOf(0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4)
            val y = if (month < 3) year - 1 else year
            return (y + y / 4 - y / 100 + y / 400 + offsets[month - 1] + 1) % 7
        }

    fun previous(): CalendarMonth = if (month == 1) CalendarMonth(year - 1, 12) else CalendarMonth(year, month - 1)
    fun next(): CalendarMonth = if (month == 12) CalendarMonth(year + 1, 1) else CalendarMonth(year, month + 1)

    private companion object {
        val names = listOf(
            "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
            "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro",
        )
    }
}

@Serializable
data class Friend(
    val id: Int,
    val name: String,
    val avatar: String = "",
    val photo: String = "",
    val playing: PlayedGame? = null,
    val level: Int = 1,
) {
    val playingText: String get() = playing?.let { "Jogando ${it.title} · ${it.store.shortTitle}" } ?: "Sem jogo recente"
}

@Serializable
data class Friends(val code: String = "", val friends: List<Friend> = emptyList(), val requests: List<Friend> = emptyList())

@Serializable
data class PlayerStats(
    val achievements: Int = 0,
    val games: Int = 0,
    val completed: Int = 0,
    val platinums: Int = 0,
    val xbox: Int = 0,
    val playstation: Int = 0,
    val nintendo: Int = 0,
    val retroarch: Int = 0,
    val steam: Int = 0,
    val daysThisMonth: Int = 0,
    val playMinutes: Int? = null,
)

@Serializable
data class FriendGame(
    val store: Store,
    val title: String,
    val unlocked: Int,
    val total: Int,
    val image: String = "",
    val status: GameStatus,
) {
    val progress: Float get() = if (total > 0) unlocked.toFloat() / total else 0f
    val summary: String get() = "${store.shortTitle} · ${status.title} · " + if (total > 0) "$unlocked/$total" else "$unlocked"
}

@Serializable
data class FriendPage(
    val person: Friend,
    val stats: PlayerStats,
    val games: List<FriendGame>,
    /** Avisar quando essa pessoa desbloquear algo. */
    val notify: Boolean = true,
)

@Serializable
data class RankEntry(
    val id: Int,
    val me: Boolean = false,
    val name: String,
    val avatar: String = "",
    val photo: String = "",
    val level: Int = 1,
    val achievements: Int = 0,
    val games: Int = 0,
    val completed: Int = 0,
    val platinums: Int = 0,
    val xbox: Int = 0,
    val playstation: Int = 0,
    val nintendo: Int = 0,
    val retroarch: Int = 0,
    val steam: Int = 0,
    val daysThisMonth: Int = 0,
    val playMinutes: Int? = null,
)

/** O que dá para comparar no ranking. */
enum class RankMetric(val title: String) {
    LEVEL("Nível"),
    ACHIEVEMENTS("Conquistas"),
    COMPLETED("Jogos 100%"),
    PLATINUMS("Platinas"),
    GAMES("Quantidade de jogos"),
    DAYS("Dias jogados no mês"),
    TIME("Tempo de jogo (PS)"),
    XBOX("Conquistas no Xbox"),
    PLAYSTATION("Troféus no PlayStation"),
    NINTENDO("Conquistas no Switch"),
    RETROARCH("Conquistas no RetroArch"),
    STEAM("Conquistas na Steam");

    /** null quando não há como saber (ex.: tempo de jogo sem PlayStation conectado). */
    fun value(entry: RankEntry): Int? = when (this) {
        LEVEL -> entry.level
        ACHIEVEMENTS -> entry.achievements
        COMPLETED -> entry.completed
        PLATINUMS -> entry.platinums
        GAMES -> entry.games
        DAYS -> entry.daysThisMonth
        TIME -> entry.playMinutes
        XBOX -> entry.xbox
        PLAYSTATION -> entry.playstation
        NINTENDO -> entry.nintendo
        RETROARCH -> entry.retroarch
        STEAM -> entry.steam
    }

    fun label(entry: RankEntry): String {
        val value = value(entry) ?: return "—"
        return if (this == TIME) "${value / 60} h" else value.toString()
    }
}

data class Ranked(val position: Int, val entry: RankEntry)

object Ranking {
    /** Ordena do maior para o menor; quem empata fica na mesma posição e quem não tem dado vai para o fim. */
    fun by(metric: RankMetric, entries: List<RankEntry>): List<Ranked> {
        val sorted = entries.sortedWith(compareByDescending<RankEntry> { metric.value(it) ?: -1 }.thenBy { it.name.lowercase() })
        var position = 0
        return sorted.mapIndexed { index, entry ->
            if (index == 0 || metric.value(entry) != metric.value(sorted[index - 1])) position = index + 1
            Ranked(position, entry)
        }
    }
}
