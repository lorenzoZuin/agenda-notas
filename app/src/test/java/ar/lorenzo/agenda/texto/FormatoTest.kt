package ar.lorenzo.agenda.texto

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class FormatoTest {
    private val hoy = LocalDate.of(2026, 12, 7)

    @Test
    fun tareaSinFechaQuedaIgual() {
        assertEquals("llamar al plomero", Formato.textoTarea("llamar al plomero", null, hoy))
    }

    @Test
    fun tareaConFechaLaLlevaEscritaEnElTexto() {
        assertEquals(
            "pagar la luz (para el martes 15 dic)",
            Formato.textoTarea("pagar la luz", LocalDate.of(2026, 12, 15), hoy),
        )
    }

    @Test
    fun laFechaEsCompletaAunqueSeaHoyOManiana() {
        // "mañana" dejaría de ser cierto al día siguiente: va la fecha completa.
        assertEquals("comprar pan (para el martes 8 dic)", Formato.textoTarea("comprar pan", hoy.plusDays(1), hoy))
    }

    @Test
    fun otroAnioLlevaElAnio() {
        assertEquals(
            "renovar el seguro (para el viernes 15 ene 2027)",
            Formato.textoTarea("renovar el seguro", LocalDate.of(2027, 1, 15), hoy),
        )
    }
}
