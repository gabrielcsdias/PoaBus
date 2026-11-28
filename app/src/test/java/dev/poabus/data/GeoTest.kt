package dev.poabus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GeoTest {

    /** Exemplo oficial do formato polyline (Google Encoded Polyline Algorithm). */
    @Test
    fun `decodifica polyline conhecido`() {
        val points = decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")

        assertEquals(3, points.size)
        assertEquals(38.5, points[0].lat, 1e-5)
        assertEquals(-120.2, points[0].lng, 1e-5)
        assertEquals(40.7, points[1].lat, 1e-5)
        assertEquals(-120.95, points[1].lng, 1e-5)
        assertEquals(43.252, points[2].lat, 1e-5)
        assertEquals(-126.453, points[2].lng, 1e-5)
    }

    @Test
    fun `polyline vazio ou invalido nao quebra`() {
        assertTrue(decodePolyline("").isEmpty())
        assertTrue(decodePolyline("   ").isEmpty())
    }

    @Test
    fun `distancia de um milesimo de grau em latitude`() {
        val a = Point(-30.0000, -51.0000)
        val b = Point(-30.0010, -51.0000)
        val d = distanceMeters(a, b)
        // 0.001 grau de latitude ~ 111,2 m
        assertTrue("esperado ~111m, veio $d", abs(d - 111.2) < 2.0)
    }

    @Test
    fun `distancia de um ponto a ele mesmo e zero`() {
        val p = Point(-30.0277, -51.2287)
        assertEquals(0.0, distanceMeters(p, p), 1e-9)
    }
}
