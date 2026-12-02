package dev.poabus.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {

    @Test
    fun `menos de um minuto avisa que esta chegando`() {
        // Como o arredondamento é para cima, "1" é sempre algo entre 0 e 60 s.
        assertEquals("chegando", etaLabel(1))
    }

    @Test
    fun `zero ou negativo vira agora`() {
        assertEquals("agora", etaLabel(0))
        assertEquals("agora", etaLabel(-1))
    }

    @Test
    fun `acima de um minuto mostra os minutos`() {
        assertEquals("2 min", etaLabel(2))
        assertEquals("15 min", etaLabel(15))
    }

    @Test
    fun `sem previsao vira travessao`() {
        assertEquals("—", etaLabel(null))
    }
}
