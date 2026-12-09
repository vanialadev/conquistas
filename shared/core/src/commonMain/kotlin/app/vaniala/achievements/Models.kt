package app.vaniala.achievements

import kotlinx.serialization.Serializable

@Serializable
enum class Store(val title: String, val colorHex: Long, val shortTitle: String, val badge: String) {
    XBOX("Xbox", 0xFF107C10, "Xbox", "X"),
    PLAYSTATION("PlayStation", 0xFF0070D1, "PlayStation", "PS"),
    NINTENDO("Switch (TrophyNX)", 0xFFC9000F, "Switch", "SW"),
    RETROARCH("RetroArch", 0xFF6C3BF0, "RetroArch", "RA"),
    STEAM("Steam", 0xFF1B6FA8, "Steam", "ST"),
}

@Serializable
data class User(val name: String, val email: String)

@Serializable
data class Connection(
    val store: Store,
    val connected: Boolean,
    val achievements: Int = 0,
    val platinums: Int = 0,
    /** Pontuação no formato da própria loja ("12.450 G"), quando ela informa. */
    val score: String = "",
) {
    /** Xbox e PlayStation são buscados por APIs não oficiais. */
    val unofficial: Boolean get() = store == Store.XBOX || store == Store.PLAYSTATION
    val details: String get() = listOf(status, score).filter { it.isNotEmpty() }.joinToString(" · ")
    val status: String
        get() = when {
            connected -> "Conectada · $achievements conquistas"
            store == Store.NINTENDO -> "Importar arquivo"
            else -> "Não conectada"
        }
}

@Serializable
data class Game(val title: String, val unlocked: Int, val total: Int) {
    val progress: Float get() = if (total > 0) unlocked.toFloat() / total else 0f
    val label: String
        get() = when {
            // Algumas fontes não informam o total.
            total <= 0 -> "$unlocked desbloqueadas"
            unlocked >= total -> "$unlocked/$total · Platina!"
            else -> "$unlocked/$total · ${unlocked * 100 / total}%"
        }
}
