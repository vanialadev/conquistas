package app.vaniala.achievements

import kotlinx.serialization.Serializable

/** Conquista marcada pela curadoria. `note` é o ponto sem retorno (perdível) ou o que ela exige (multiplayer). */
@Serializable
data class Flagged(val achievement: String, val note: String = "", val source: String = "")

/** Tempo estimado para completar, sempre com a base: nunca aparece com poucos dados. */
@Serializable
data class Estimate(val minutes: Int, val sample: Int, val text: String, val basis: String) {
    val label: String get() = "$text ($basis)"
}

/** Nota de 0 a 5 e um comentário curto. Privado. */
@Serializable
data class Review(val stars: Int, val comment: String = "") {
    val starsText: String get() = Stars.text(stars)
}

object Stars {
    const val MAX = 5
    fun text(stars: Int): String = "★".repeat(stars.coerceIn(0, MAX)) + "☆".repeat(MAX - stars.coerceIn(0, MAX))
}

@Serializable
data class GameInsights(val estimate: Estimate? = null, val review: Review? = null)

@Serializable
data class QuickGame(
    val id: Int,
    val store: Store,
    val title: String,
    val unlocked: Int,
    val total: Int,
    val image: String = "",
    val estimate: Estimate,
    val xp: Int,
) {
    val summary: String get() = "${store.shortTitle} · faltam ${total - unlocked} de $total · ${estimate.text}"
}

@Serializable
data class QuickList(val level: Int = 1, val xpToNext: Int = 0, val items: List<QuickGame> = emptyList())

/** Amigos que têm o jogo e ainda não têm a conquista; `unchecked` são os que não deu para consultar agora. */
@Serializable
data class Partners(val friends: List<ComparedFriend> = emptyList(), val unchecked: Int = 0)

@Serializable
data class DiaryEntry(val title: String, val stars: Int, val comment: String = "", val day: String, val image: String = "") {
    val date: String get() = "${day.substring(8, 10)}/${day.substring(5, 7)}/${day.substring(0, 4)}"
}

/** O que a pessoa jogou no período e o que achou, na retrospectiva. */
@Serializable
data class RecapGame(val title: String, val days: Int, val stars: Int? = null, val comment: String = "")

enum class FlagKind(val title: String) {
    MISSABLE("Pode ficar perdida"),
    MULTIPLAYER("Exige mais de um jogador"),
}
