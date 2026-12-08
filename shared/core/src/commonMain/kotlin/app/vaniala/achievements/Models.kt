package app.vaniala.achievements

import kotlinx.serialization.Serializable

@Serializable
enum class Store(val title: String, val colorHex: Long) {
    XBOX("Xbox", 0xFF107C10),
    PLAYSTATION("PlayStation", 0xFF0070D1),
    NINTENDO("Switch (TrophyNX)", 0xFFE60012),
    RETROARCH("RetroArch", 0xFF7C4DFF),
}

@Serializable
data class User(val name: String, val email: String)

@Serializable
data class Connection(
    val store: Store,
    val connected: Boolean,
    val achievements: Int = 0,
    val platinums: Int = 0,
) {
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
