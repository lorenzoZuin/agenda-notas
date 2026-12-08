package ar.lorenzo.agenda.srv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextoPromoTest {
    private fun promo(
        porcentaje: Double? = 10.0, monto: Double? = null, tope: Double? = null, periodo: String? = null,
        dias: List<Int> = emptyList(), desde: String? = null, hasta: String? = null, fuente: String? = "oficial",
    ) = PromoDia(
        "id", "shell", "Shell", "combustible", "t", "", porcentaje, monto, tope, periodo, dias, desde, hasta,
        "Shell Box", null, null, fuente, null,
    )

    @Test
    fun valor() {
        assertEquals("10%", TextoPromo.valor(promo()))
        assertEquals("7,5%", TextoPromo.valor(promo(porcentaje = 7.5)))
        assertEquals("$5.000", TextoPromo.valor(promo(porcentaje = null, monto = 5000.0)))
    }

    @Test
    fun tope() {
        assertEquals("Tope $10.000 por semana", TextoPromo.tope(promo(tope = 10000.0, periodo = "semanal")))
        assertEquals("Sin tope", TextoPromo.tope(promo()))
        assertNull(TextoPromo.tope(promo(porcentaje = null, monto = 500.0)))
    }

    @Test
    fun dias() {
        assertEquals("Todos los días", TextoPromo.dias(emptyList()))
        assertEquals("Miércoles", TextoPromo.dias(listOf(2)))
        assertEquals("Lunes a viernes", TextoPromo.dias(listOf(4, 0, 1, 2, 3)))
        assertEquals("Jueves a domingo", TextoPromo.dias(listOf(3, 4, 5, 6)))
        assertEquals("Sáb y dom", TextoPromo.dias(listOf(5, 6)))
        assertEquals("Lun, mié y vie", TextoPromo.dias(listOf(0, 2, 4)))
    }

    @Test
    fun cuandoYFuente() {
        assertEquals("Todos los días, de 00:00 a 06:00", TextoPromo.cuando(promo(desde = "00:00", hasta = "06:00")))
        assertEquals("Según iProfesional", TextoPromo.fuente(promo(fuente = "iProfesional")))
        assertEquals("Página oficial", TextoPromo.fuente(promo()))
    }

    @Test
    fun url() {
        assertEquals("http://192.168.0.24:8077", normalizarUrl(" 192.168.0.24:8077/ "))
        assertEquals("https://x.ts.net", normalizarUrl("https://x.ts.net"))
        assertEquals("", normalizarUrl("  "))
    }
}
