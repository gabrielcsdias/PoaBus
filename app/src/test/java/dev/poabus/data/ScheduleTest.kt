package dev.poabus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleTest {

    private val min = 60_000L

    @Test
    fun `partida mais percurso vira chegada`() {
        val now = 1_000_000_000L
        // Parte em 5 min e leva 10 min de percurso: chega em 15 min.
        val arrivals = scheduledArrivals(
            departuresMs = listOf(now + 5 * min),
            travelSeconds = 600,
            dayOffset = 0,
            nowMs = now,
        )

        assertEquals(1, arrivals.size)
        assertEquals(15, etaMinutes(arrivals[0].etaMs, now))
        assertEquals(0, arrivals[0].dayOffset)
    }

    @Test
    fun `partida que ja passou da parada e descartada`() {
        val now = 1_000_000_000L
        // Partiu há 5 min e leva 2 min: já passou pela parada.
        val arrivals = scheduledArrivals(
            departuresMs = listOf(now - 5 * min),
            travelSeconds = 120,
            dayOffset = 0,
            nowMs = now,
        )

        assertTrue(arrivals.isEmpty())
    }

    @Test
    fun `grade de amanha vem marcada como dia seguinte`() {
        val now = 1_000_000_000L
        val arrivals = scheduledArrivals(
            departuresMs = listOf(now + 3 * 60 * min),
            travelSeconds = 300,
            dayOffset = 1,
            nowMs = now,
        )

        assertEquals(1, arrivals.size)
        assertEquals(1, arrivals[0].dayOffset)
    }

    @Test
    fun `chegadas no mesmo minuto aparecem uma vez`() {
        val now = 1_000_000_000L
        // Duas partidas 30 s de diferença caem no mesmo minuto de chegada; mostrar
        // o mesmo minuto duas vezes não informa nada.
        val arrivals = scheduledArrivals(
            departuresMs = listOf(now + 4 * min + 10_000, now + 4 * min + 40_000),
            travelSeconds = 300,
            dayOffset = 0,
            nowMs = now,
        )

        assertEquals(1, arrivals.size)
        assertEquals(10, etaMinutes(arrivals[0].etaMs, now))
    }

    @Test
    fun `percurso nulo usa a partida como chegada`() {
        val now = 1_000_000_000L
        val arrivals = scheduledArrivals(
            departuresMs = listOf(now + 7 * min),
            travelSeconds = null,
            dayOffset = 0,
            nowMs = now,
        )

        assertEquals(7, etaMinutes(arrivals[0].etaMs, now))
    }

    @Test
    fun `grade vazia nao inventa previsao`() {
        assertTrue(
            scheduledArrivals(emptyList(), 600, 0, 1_000_000_000L).isEmpty(),
        )
    }

    @Test
    fun `caso da linha 343 - partida em 4 min mais percurso de 352 s da 10 min`() {
        val now = 1_000_000_000L
        // Parada Av. Osvaldo Aranha 1272 (Centro/Bairro): partida 18:54 e
        // percurso de 352 s. Às 18:50 o painel mostrava 10 min e a lista, o
        // percurso (6 min). Agora as duas telas usam esta conta.
        val arrivals = scheduledArrivals(
            departuresMs = listOf(now + 4 * min),
            travelSeconds = 352,
            dayOffset = 0,
            nowMs = now,
        )

        assertEquals(1, arrivals.size)
        assertEquals(10, etaMinutes(arrivals[0].etaMs, now))
    }

    @Test
    fun `etaMinutes arredonda para cima e nunca fica negativo`() {
        val now = 1_000_000_000L
        assertEquals(10, etaMinutes(now + 9 * min + 59_000, now))
        assertEquals(0, etaMinutes(now - 30_000, now))
    }
}
