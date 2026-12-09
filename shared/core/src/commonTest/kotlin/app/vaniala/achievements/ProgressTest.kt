package app.vaniala.achievements

import kotlin.test.Test
import kotlin.test.assertEquals

class ProgressTest {
    @Test
    fun barraDoNivelEPrazoDaMeta() {
        assertEquals(0.5f, PlayerProgress(level = 2, xp = 200, levelXp = 100, nextXp = 300).fraction)
        assertEquals("Falta 1 dia", Goal(1, Store.XBOX, "A", 1, 2, daysLeft = 1).deadlineText)
        assertEquals("09/03 às 10:05", Notice(1, "GOAL", "x", false, "2026-03-09T10:05").date)
        assertEquals("1 dia jogado", Recap("2026", days = 1).lines.first())
    }
}
