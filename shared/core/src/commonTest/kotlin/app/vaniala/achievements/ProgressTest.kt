package app.vaniala.achievements

import kotlin.test.Test
import kotlin.test.assertEquals

class ProgressTest {
    @Test
    fun raraRecompensaEEvolucao() {
        val rare = Achievement("A", unlocked = true, rarity = 4.9, points = 30)
        assertEquals(true, rare.ultraRare)
        assertEquals("+30 G", rare.reward(Store.XBOX))
        assertEquals("Troféu de ouro", Achievement("B", unlocked = false, trophy = "gold").reward(Store.PLAYSTATION))
        val series = ScoreSeries(Store.XBOX, "Gamerscore", listOf(ScorePoint("2026-01-02", 10), ScorePoint("2026-01-05", 40)))
        assertEquals("12.450", thousands(12450))
        assertEquals("40 Gamerscore · +30 desde 02/01", series.summary)
    }

    @Test
    fun barraDoNivelEPrazoDaMeta() {
        assertEquals(0.5f, PlayerProgress(level = 2, xp = 200, levelXp = 100, nextXp = 300).fraction)
        assertEquals("Falta 1 dia", Goal(1, Store.XBOX, "A", 1, 2, daysLeft = 1).deadlineText)
        assertEquals("09/03 às 10:05", Notice(1, "GOAL", "x", false, "2026-03-09T10:05").date)
        assertEquals("1 dia jogado", Recap("2026", days = 1).lines.first())
    }
}

class InsightsTest {
    @Test
    fun estimativaSempreMostraABase() {
        val estimate = Estimate(720, 320, "cerca de 12 h", "baseado em 320 jogadores")
        assertEquals("cerca de 12 h (baseado em 320 jogadores)", estimate.label)
    }

    @Test
    fun estrelasEDiario() {
        assertEquals("★★★★☆", Stars.text(4))
        assertEquals("☆☆☆☆☆", Stars.text(0))
        assertEquals("★★★★★", Stars.text(9))
        assertEquals("09/03/2026", DiaryEntry("Jogo", 5, day = "2026-03-09").date)
        assertEquals("Nota média dos seus jogos: 4,5 de 5", Recap("2026", averageStars = 4.5).lines.last())
    }

    @Test
    fun alertasVemDaListaDeConquistas() {
        val list = AchievementList(alerts = listOf(Flagged("Chefão", "Antes do capítulo 5", "Wiki")))
        assertEquals("Antes do capítulo 5", list.alerts.single().note)
        assertEquals(false, Achievement("A", unlocked = false).missable)
    }
}
