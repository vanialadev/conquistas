package app.vaniala.achievements

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommunityTest {
    @Test
    fun calendarKnowsWhereEachMonthStarts() {
        // 1º de dezembro de 2026 é uma terça; 1º de fevereiro de 2028 também.
        assertEquals(2, CalendarMonth(2026, 12).leadingBlanks)
        assertEquals(31, CalendarMonth(2026, 12).days)
        assertEquals(2, CalendarMonth(2028, 2).leadingBlanks)
        assertEquals(29, CalendarMonth(2028, 2).days)
        assertEquals(CalendarMonth(2027, 1), CalendarMonth(2026, 12).next())
        assertEquals(CalendarMonth(2025, 12), CalendarMonth(2026, 1).previous())
        assertEquals("2026-03", CalendarMonth(2026, 3).key)
    }

    @Test
    fun dayWithTwoPlatformsIsMarkedAsSeveral() {
        val day = PlayDay("2026-12-08", listOf(PlayedGame(Store.PLAYSTATION, "A"), PlayedGame(Store.XBOX, "B")))
        assertEquals(listOf(Store.XBOX, Store.PLAYSTATION), day.stores)
        assertTrue(day.several)
        assertEquals(8, day.dayOfMonth)
    }

    @Test
    fun rankingHandlesTiesAndMissingData() {
        val ana = RankEntry(id = 1, name = "Ana", achievements = 10, playMinutes = 600)
        val bia = RankEntry(id = 2, name = "Bia", achievements = 10)
        val eva = RankEntry(id = 3, name = "Eva", achievements = 30, playMinutes = 60)
        assertEquals(listOf(1 to "Eva", 2 to "Ana", 2 to "Bia"), Ranking.by(RankMetric.ACHIEVEMENTS, listOf(ana, bia, eva)).map { it.position to it.entry.name })
        assertEquals(listOf("Ana", "Eva", "Bia"), Ranking.by(RankMetric.TIME, listOf(bia, eva, ana)).map { it.entry.name })
        assertEquals("10 h", RankMetric.TIME.label(ana))
        assertEquals("—", RankMetric.TIME.label(bia))
    }
}
