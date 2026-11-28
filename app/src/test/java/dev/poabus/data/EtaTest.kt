package dev.poabus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EtaTest {

    private fun stops(vararg lat: Double): List<LineStop> =
        lat.mapIndexed { i, la ->
            LineStop(
                id = "stop-$i",
                mnemonic = "Parada $i",
                location = Point(la, -51.0),
            )
        }

    private fun vehicle(seq: Int, lat: Double, speed: Double = 7.0) = Vehicle(
        id = "v",
        prefix = "10",
        lat = lat,
        lng = -51.0,
        averageSpeed = speed,
        lastUpdate = System.currentTimeMillis(),
        transitServiceStopSequence = seq,
    )

    @Test
    fun `veiculo antes do alvo gera previsao`() {
        val s = stops(-30.000, -30.002, -30.004)
        val v = vehicle(seq = 0, lat = -30.000)

        val arrivals = arrivalsFor(2, listOf(v), s)

        assertEquals(1, arrivals.size)
        assertTrue("minutos deveriam ser >= 0", arrivals[0].minutes >= 0)
        assertTrue("distancia deveria ser > 0", arrivals[0].distanceMeters > 0)
    }

    @Test
    fun `veiculo que ja passou do alvo e ignorado`() {
        val s = stops(-30.000, -30.002, -30.004)
        val v = vehicle(seq = 2, lat = -30.004)

        assertTrue(arrivalsFor(1, listOf(v), s).isEmpty())
    }

    @Test
    fun `alvo na primeira parada nao tem previsao`() {
        val s = stops(-30.000, -30.002)
        val v = vehicle(seq = 1, lat = -30.002)

        assertTrue(arrivalsFor(0, listOf(v), s).isEmpty())
    }

    @Test
    fun `sem paradas ou indice invalido retorna vazio`() {
        val v = vehicle(seq = 0, lat = -30.0)
        assertTrue(arrivalsFor(0, listOf(v), emptyList()).isEmpty())
        assertTrue(arrivalsFor(99, listOf(v), stops(-30.0, -30.001)).isEmpty())
    }

    @Test
    fun `velocidade irreal cai no piso e nao explode o eta`() {
        val s = stops(-30.000, -30.050)          // ~5,5 km
        val slow = vehicle(seq = 0, lat = -30.000, speed = 0.1)

        val minutes = arrivalsFor(1, listOf(slow), s).first().minutes

        // 5,5 km na velocidade padrao (7 m/s) ~ 13 min; o que importa e nao explodir nem dar zero
        assertTrue("eta absurdo: $minutes", minutes in 12..16)
    }

    @Test
    fun `previsoes vem ordenadas por tempo`() {
        val s = stops(-30.000, -30.020, -30.040)
        val perto = vehicle(seq = 1, lat = -30.020).copy(id = "perto", prefix = "1")
        val longe = vehicle(seq = 0, lat = -30.000).copy(id = "longe", prefix = "2")

        val arrivals = arrivalsFor(2, listOf(longe, perto), s)

        assertEquals(2, arrivals.size)
        assertTrue(arrivals[0].minutes <= arrivals[1].minutes)
    }

    // --- arrivalsForAllStops: consistência entre paradas vizinhas ---

    @Test
    fun `eta nao decresce entre paradas consecutivas com multiplos veiculos`() {
        // Caso do bug: um veículo longe dita as paradas 0 e 1, mas outro já encostado
        // na parada 2 daria 0 min e faria o ETA cair. A regra impede essa queda.
        val s = stops(-30.000, -30.020, -30.040)
        val longe = vehicle(seq = 0, lat = -30.000).copy(id = "longe", prefix = "1")
        val perto = vehicle(seq = 2, lat = -30.040).copy(id = "perto", prefix = "2")

        val etas = arrivalsForAllStops(listOf(longe, perto), s)

        assertEquals(3, etas.size)
        etas.forEach { assertNotNull("toda parada deveria ter ETA", it) }
        for (i in 1 until etas.size) {
            assertTrue(
                "ETA caiu da parada ${i - 1} para a $i: $etas",
                etas[i]!! >= etas[i - 1]!!,
            )
        }
        // A parada 2 não pode ser menor que a 1 mesmo com o veículo já em cima dela.
        assertEquals(etas[1], etas[2])
    }

    @Test
    fun `veiculo que ja passou da parada nao gera valor em allStops`() {
        val s = stops(-30.000, -30.002, -30.004)
        val v = vehicle(seq = 2, lat = -30.004)

        val etas = arrivalsForAllStops(listOf(v), s)

        assertEquals(3, etas.size)
        assertNull("parada anterior ao veículo não tem previsão", etas[0])
        assertNull("parada anterior ao veículo não tem previsão", etas[1])
        assertNotNull("a parada em que ele está tem previsão", etas[2])
    }

    @Test
    fun `allStops sem paradas retorna vazio e sem veiculos retorna tudo nulo`() {
        assertTrue(arrivalsForAllStops(emptyList(), emptyList()).isEmpty())

        val etas = arrivalsForAllStops(emptyList(), stops(-30.000, -30.001, -30.002))

        assertEquals(3, etas.size)
        assertTrue("sem veículos tudo deveria ser null: $etas", etas.all { it == null })
    }

    @Test
    fun `veiculo na primeira parada gera eta valido em allStops`() {
        val s = stops(-30.000, -30.002, -30.004)
        val v = vehicle(seq = 0, lat = -30.000)

        val etas = arrivalsForAllStops(listOf(v), s)

        assertEquals(3, etas.size)
        assertNotNull("seq 0 é válido: o veículo está na primeira parada", etas[0])
        assertTrue("ETA da primeira parada deveria ser >= 0", etas[0]!! >= 0)
        assertNotNull(etas[1])
        assertTrue("ETA deveria crescer (ou ficar igual) ao longo da linha", etas[1]!! >= etas[0]!!)
    }

    @Test
    fun `parada mais proxima e escolhida por distancia`() {
        val s = stops(-30.000, -30.010, -30.020)
        val idx = nearestStopIndex(Point(-30.0102, -51.0), s)
        assertEquals(1, idx)
    }
}
