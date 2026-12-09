package app.vaniala.achievements

import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryTest {
    private fun copy(store: Store, status: GameStatus) = GameCopy(1, store, 0, 10, status)

    private val games = listOf(
        LibraryGame("Ação Estelar", copies = listOf(copy(Store.XBOX, GameStatus.NEVER), copy(Store.PLAYSTATION, GameStatus.COMPLETE))),
        LibraryGame("Corrida", copies = listOf(copy(Store.XBOX, GameStatus.PLAYING))),
    )

    private fun titles(query: String = "", store: Store? = null, status: GameStatus? = null) =
        Library.filter(games, query, store, status).map { it.title }

    @Test
    fun buscaSemAcentoEFiltraPorPlataformaEStatus() {
        assertEquals(listOf("Ação Estelar"), titles("acao"))
        assertEquals(listOf("Ação Estelar", "Corrida"), titles(store = Store.XBOX))
        assertEquals(listOf("Ação Estelar"), titles(status = GameStatus.COMPLETE))
        assertEquals(emptyList(), titles(store = Store.XBOX, status = GameStatus.COMPLETE))
        assertEquals(1, Library.completed(games))
    }

    @Test
    fun mostraDataERaridade() {
        val done = Achievement("a", unlocked = true, unlockedAt = "2026-03-09T10:00:00.000Z", rarity = 8.5)
        assertEquals("Desbloqueada em 09/03/2026 · 8,5% têm", done.details)
        assertEquals("Bloqueada · 12% têm", Achievement("b", unlocked = false, rarity = 12.0).details)
    }
}
