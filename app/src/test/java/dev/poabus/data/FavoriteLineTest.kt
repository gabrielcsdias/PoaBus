package dev.poabus.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteLineTest {

    @Test
    fun `mesma linha em outra direcao continua favorita`() {
        // 343 favoritada na parada Centro/Bairro; na outra direção o serviceId muda.
        val fav = FavLine(
            id = "5adb7cbd-8cbc-11f1-8b2a-0200170a1991",
            code = "343",
            subtitle = "Campus / Ipiranga - Centro/Bairro",
        )

        assertTrue(fav.matches("5adb7ad6-8cbc-11f1-8b2a-0200170a1991", "343"))
    }

    @Test
    fun `outra linha nao herda o favorito`() {
        val fav = FavLine("id-343", "343", "Campus / Ipiranga")

        assertFalse(fav.matches("id-347", "347"))
    }

    @Test
    fun `sem codigo o favorito casa pelo id`() {
        val fav = FavLine("svc-1", "?", "Linha sem código")

        assertTrue(fav.matches("svc-1", "?"))
        assertFalse(fav.matches("svc-2", "?"))
    }
}
