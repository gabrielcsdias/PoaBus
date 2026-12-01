package dev.poabus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeEtaTest {

    private val now = 1_700_000_000_000L

    @Test
    fun `usa a previsao da propria api para veiculos MESSAGE`() {
        // Números reais da linha 343, carro 78, parada R. Silva Só 355.
        val service = StopService(
            serviceId = "343",
            vehicles = listOf(
                VehicleLite(prefix = "78", lastUpdate = now - 5_000, prediction = 225, type = "MESSAGE"),
                VehicleLite(prediction = 945, type = "SCHEDULE"),
                VehicleLite(prefix = "41", lastUpdate = now - 9_000, prediction = -30, type = "MESSAGE"),
            ),
        )

        val arrivals = service.realTimeArrivals(now)

        assertEquals(1, arrivals.size)
        assertEquals("78", arrivals[0].vehicleLabel)
        assertEquals(4, arrivals[0].minutes) // 225 s => 3,75 min, arredonda para cima
        assertEquals(now + 225_000, arrivals[0].etaMs)
        assertEquals(5L, arrivals[0].ageSeconds)
    }

    @Test
    fun `grade nao vira tempo real`() {
        val service = StopService(
            vehicles = listOf(VehicleLite(prediction = 900, type = "SCHEDULE")),
        )

        assertTrue(service.realTimeArrivals(now).isEmpty())
    }

    @Test
    fun `onibus que ja passou fica de fora`() {
        val service = StopService(
            vehicles = listOf(VehicleLite(prefix = "1", prediction = 0, type = "MESSAGE")),
        )

        assertTrue(service.realTimeArrivals(now).isEmpty())
    }

    @Test
    fun `varios veiculos vem ordenados pelo mais proximo`() {
        val service = StopService(
            vehicles = listOf(
                VehicleLite(prefix = "b", prediction = 600, type = "MESSAGE"),
                VehicleLite(prefix = "a", prediction = 120, type = "MESSAGE"),
            ),
        )

        val arrivals = service.realTimeArrivals(now)

        assertEquals(listOf("a", "b"), arrivals.map { it.vehicleLabel })
    }
}
