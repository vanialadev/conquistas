package app.vaniala.achievements

import kotlinx.serialization.Serializable

@Serializable
data class Quest(val id: String, val name: String, val xp: Int, val done: Boolean)

/** Nível, título, missões do dia e quantas notificações faltam ler. */
@Serializable
data class PlayerProgress(
    val level: Int = 1,
    val title: String = "Novato",
    val xp: Int = 0,
    val levelXp: Int = 0,
    val nextXp: Int = 100,
    val streak: Int = 0,
    val unread: Int = 0,
    val quests: List<Quest> = emptyList(),
) {
    val fraction: Float get() = if (nextXp > levelXp) ((xp - levelXp).toFloat() / (nextXp - levelXp)).coerceIn(0f, 1f) else 0f
    val headline: String get() = "Nível $level · $title"
    val remaining: String get() = "$xp XP · faltam ${nextXp - xp} para o nível ${level + 1}"
    val streakText: String get() = if (streak == 1) "1 dia seguido" else "$streak dias seguidos"
}

@Serializable
data class Goal(
    val id: Int,
    val store: Store,
    val title: String,
    val unlocked: Int,
    val total: Int,
    val image: String = "",
    val done: Boolean = false,
    val daysLeft: Int = 0,
) {
    val progress: Float get() = if (total > 0) unlocked.toFloat() / total else 0f
    val summary: String get() = "${store.shortTitle} · $unlocked/$total · $deadlineText"
    val deadlineText: String
        get() = when {
            done -> "Cumprida"
            daysLeft < 0 -> "Prazo vencido"
            daysLeft == 0 -> "Vence hoje"
            daysLeft == 1 -> "Falta 1 dia"
            else -> "Faltam $daysLeft dias"
        }
}

/** Prazos oferecidos na hora de criar uma meta. */
enum class GoalPeriod(val days: Int, val title: String) {
    WEEK(7, "1 semana"),
    FORTNIGHT(15, "15 dias"),
    MONTH(30, "1 mês"),
    QUARTER(90, "3 meses"),
}

@Serializable
data class Notice(val id: Int, val type: String, val message: String, val read: Boolean, val createdAt: String) {
    /** "2026-03-09T10:00" vira "09/03 às 10:00". */
    val date: String get() = "${createdAt.substring(8, 10)}/${createdAt.substring(5, 7)} às ${createdAt.substring(11)}"
    val emoji: String
        get() = when (type) {
            "FRIEND" -> "🤝"
            "GOAL" -> "🎯"
            "LEVEL" -> "⭐"
            "REACTION" -> "👏"
            "FRIEND_UNLOCK" -> "🏆"
            else -> "⏰"
        }
}

@Serializable
enum class Reaction(val emoji: String) {
    TROPHY("🏆"),
    FIRE("🔥"),
    CLAP("👏"),
}

@Serializable
data class ReactionCount(val reaction: Reaction, val count: Int)

@Serializable
data class FeedPerson(val id: Int, val name: String, val avatar: String = "", val photo: String = "")

@Serializable
data class FeedItem(
    val id: Int,
    val type: String,
    val store: String = "",
    val title: String = "",
    val amount: Int = 0,
    val day: String,
    val person: FeedPerson,
    val me: Boolean = false,
    val reactions: List<ReactionCount> = emptyList(),
    val mine: Reaction? = null,
) {
    val text: String
        get() = when (type) {
            "UNLOCKED" -> "Desbloqueou $amount ${if (amount == 1) "conquista" else "conquistas"} em $title"
            "COMPLETED" -> "Completou $title em 100%"
            else -> "Subiu para o nível $amount ($title)"
        }
    val date: String get() = "${day.substring(8, 10)}/${day.substring(5, 7)}"
}

@Serializable
data class Recap(
    val period: String,
    val days: Int = 0,
    val streak: Int = 0,
    val games: Int = 0,
    val achievements: Int = 0,
    val completed: Int = 0,
    val topGame: String = "",
    val topGameDays: Int = 0,
    val played: List<RecapGame> = emptyList(),
    val averageStars: Double? = null,
) {
    val lines: List<String>
        get() = listOfNotNull(
            count(days, "dia jogado", "dias jogados"),
            count(streak, "dia seguido", "dias seguidos") + ", no melhor momento",
            count(games, "jogo diferente", "jogos diferentes"),
            count(achievements, "conquista nova", "conquistas novas"),
            count(completed, "jogo completado", "jogos completados"),
            if (topGame.isNotEmpty()) "Mais jogado: $topGame (${count(topGameDays, "dia", "dias")})" else null,
            averageStars?.let { "Nota média dos seus jogos: ${it.toString().replace('.', ',')} de 5" },
        )

    private fun count(value: Int, one: String, many: String) = "$value ${if (value == 1) one else many}"
}

@Serializable
data class Suggestion(val id: Int, val store: Store, val title: String, val unlocked: Int, val total: Int, val image: String = "") {
    val progress: Float get() = if (total > 0) unlocked.toFloat() / total else 0f
    val summary: String get() = "${store.shortTitle} · faltam ${total - unlocked} de $total"
}

@Serializable
data class ComparedFriend(val id: Int, val name: String, val avatar: String = "", val photo: String = "", val unlocked: Int, val total: Int) {
    val summary: String get() = if (total > 0) "$unlocked/$total" else "$unlocked desbloqueadas"
}

@Serializable
data class ComparedAchievement(val name: String, val image: String = "", val mine: Boolean, val theirs: Boolean) {
    val summary: String
        get() = when {
            mine && theirs -> "Os dois têm"
            mine -> "Só você"
            theirs -> "Só quem você compara"
            else -> "Ninguém ainda"
        }
}

@Serializable
data class Comparison(val friend: ComparedFriend, val items: List<ComparedAchievement> = emptyList(), val note: String? = null)

@Serializable
data class ScorePoint(val day: String, val value: Int) {
    val date: String get() = "${day.substring(8, 10)}/${day.substring(5, 7)}"
}

@Serializable
data class ScoreSeries(val store: Store, val unit: String, val points: List<ScorePoint>) {
    val current: Int get() = points.lastOrNull()?.value ?: 0
    val gained: Int get() = current - (points.firstOrNull()?.value ?: 0)
    val summary: String
        get() = "${thousands(current)} $unit" + if (points.size > 1) " · +${thousands(gained)} desde ${points.first().date}" else ""
}

/** 12450 -> "12.450". */
fun thousands(value: Int): String {
    val digits = kotlin.math.abs(value).toString()
    val grouped = digits.reversed().chunked(3).joinToString(".").reversed()
    return if (value < 0) "-$grouped" else grouped
}
