package app.vaniala.achievements

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CoreTest {
    @Test
    fun validaCadastro() {
        assertNull(Validators.register("Ana", "ana@exemplo.com", "senha-teste", "senha-teste"))
        assertNotNull(Validators.register("Ana", "ana", "senha-teste", "senha-teste"))
        assertNotNull(Validators.register("Ana", "ana@exemplo.com", "senha-teste", "outra-senha"))
    }

    @Test
    fun rotuloDoProgresso() {
        assertEquals("32/40 · 80%", Game("A", 32, 40).label)
        assertEquals("40/40 · Platina!", Game("B", 40, 40).label)
    }
}
