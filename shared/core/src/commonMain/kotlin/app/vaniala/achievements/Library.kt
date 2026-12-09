package app.vaniala.achievements

import kotlinx.serialization.Serializable

@Serializable
enum class GameStatus(val title: String) {
    PLAYING("Jogando"),
    STOPPED("Parado"),
    NEVER("Nunca jogou"),
    COMPLETE("100%"),
    STARTED("Começado"),
}

/** O que a pessoa pode marcar à mão. AUTO volta para a estimativa do app. */
@Serializable
enum class StatusChoice(val title: String) {
    AUTO("Automático"),
    PLAYING("Jogando"),
    STOPPED("Parei"),
    NEVER("Nunca joguei"),
}

/** Um jogo em uma plataforma. */
@Serializable
data class GameCopy(
    val id: Int,
    val store: Store,
    val unlocked: Int,
    val total: Int,
    val status: GameStatus,
    val marked: Boolean = false,
    val image: String = "",
) {
    val progress: Float get() = Game("", unlocked, total).progress
    val label: String get() = Game("", unlocked, total).label
    val summary: String get() = "${store.shortTitle} · ${status.title}"
}

/** O mesmo jogo, com uma cópia por plataforma em que a pessoa o tem. */
@Serializable
data class LibraryGame(val title: String, val image: String = "", val copies: List<GameCopy>)

@Serializable
data class Achievement(
    val name: String,
    val description: String = "",
    val unlocked: Boolean,
    val unlockedAt: String? = null,
    val rarity: Double? = null,
    val image: String = "",
    val points: Int? = null,
    val trophy: String = "",
    val missable: Boolean = false,
    val multiplayer: Boolean = false,
) {
    /** Menos de 5% dos jogadores têm. */
    val ultraRare: Boolean get() = rarity != null && rarity < 5.0

    /** Quanto vale na loja: "+30 G", "+10 pts" ou o tipo do troféu. */
    fun reward(store: Store?): String = when {
        trophy.isNotEmpty() -> "Troféu de " + mapOf("bronze" to "bronze", "silver" to "prata", "gold" to "ouro", "platinum" to "platina")[trophy]
        points == null -> ""
        store == Store.XBOX -> "+$points G"
        else -> "+$points pts"
    }

    val details: String
        get() = listOfNotNull(
            if (unlocked) unlockedAt?.let { "Desbloqueada em ${shortDate(it)}" } ?: "Desbloqueada" else "Bloqueada",
            rarity?.let { "${it.toString().removeSuffix(".0").replace('.', ',')}% têm" },
        ).joinToString(" · ")
}

/** "2026-03-09T10:00:00.000Z" vira "09/03/2026". */
private fun shortDate(iso: String): String {
    val parts = iso.take(10).split("-")
    return if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else iso
}

@Serializable
data class AchievementList(
    val items: List<Achievement> = emptyList(),
    val note: String? = null,
    /** Perdíveis que a pessoa ainda não tem (todas, quando não dá para ver a lista). */
    val alerts: List<Flagged> = emptyList(),
    val multiplayer: List<Flagged> = emptyList(),
)

@Serializable
data class Wish(val id: Int, val store: Store, val title: String, val image: String = "")

object Library {
    private val accents = "áàâãäéèêëíìîïóòôõöúùûüçñ".zip("aaaaaeeeeiiiiooooouuuucn").toMap()

    private fun plain(text: String) = text.lowercase().map { accents[it] ?: it }.joinToString("")

    /** Busca por nome (sem ligar para acentos), plataforma e status. Plataforma e status valem na mesma cópia. */
    fun filter(games: List<LibraryGame>, query: String, store: Store?, status: GameStatus?): List<LibraryGame> {
        val term = plain(query.trim())
        return games.filter { game ->
            plain(game.title).contains(term) &&
                game.copies.any { (store == null || it.store == store) && (status == null || it.status == status) }
        }
    }

    fun completed(games: List<LibraryGame>): Int = games.sumOf { game -> game.copies.count { it.status == GameStatus.COMPLETE } }
}
