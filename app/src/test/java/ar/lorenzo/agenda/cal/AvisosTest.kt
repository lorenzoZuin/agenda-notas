package ar.lorenzo.agenda.cal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AvisosTest {
    private val zona = ZoneId.of("America/Argentina/Cordoba")
    private val d = LocalDate.of(2026, 12, 1)
    private val martes = d.toEpochDay()

    private fun ms(d: LocalDate, h: Int, m: Int = 0) = ZonedDateTime.of(d.atTime(h, m), zona).toInstant().toEpochMilli()

    @Test
    fun avisaAntesDelInicio() {
        val a = Avisos.de(7, martes, 15 * 60, 30, zona)!!
        assertEquals(ms(d, 14, 30), a.avisoMs)
        assertEquals(ms(d, 15), a.inicioMs)
    }

    @Test
    fun sinHoraOApagadoNoAvisa() {
        assertNull(Avisos.de(1, martes, null, 30, zona))
        assertNull(Avisos.de(1, martes, 15 * 60, 0, zona))
    }

    @Test
    fun eventoDeMadrugadaAvisaElDiaAnterior() {
        val a = Avisos.de(1, martes + 1, 15, 30, zona)!!
        assertEquals(ms(d, 23, 45), a.avisoMs)
    }

    @Test
    fun proximoEsElPrimeroQueFalta() {
        val avisos = listOf(
            Avisos.de(1, martes, 9 * 60, 30, zona)!!,
            Avisos.de(2, martes, 18 * 60, 30, zona)!!,
            Avisos.de(3, martes, 12 * 60, 30, zona)!!,
        )
        assertEquals(ms(d, 11, 30), Avisos.proximo(avisos, ms(d, 10)))
        assertNull(Avisos.proximo(avisos, ms(d, 19)))
    }

    @Test
    fun alSonarMuestraLosDeEsaHoraYLosAtrasados() {
        val avisos = listOf(
            Avisos.de(1, martes, 12 * 60, 30, zona)!!,
            Avisos.de(2, martes, 12 * 60, 30, zona)!!,
            Avisos.de(3, martes, 12 * 60 + 10, 30, zona)!!,
            Avisos.de(4, martes, 13 * 60, 30, zona)!!,
        )
        // La alarma era para las 11:30 y llegó a las 11:41 (sin alarma exacta).
        val ids = Avisos.aMostrar(avisos, ms(d, 11, 30), ms(d, 11, 41)).map { it.eventoId }
        assertEquals(listOf(1L, 2L, 3L), ids)
    }

    @Test
    fun noAvisaDeEventosQueYaEmpezaron() {
        val avisos = listOf(Avisos.de(1, martes, 12 * 60, 30, zona)!!)
        assertEquals(emptyList<Aviso>(), Avisos.aMostrar(avisos, ms(d, 11, 30), ms(d, 12, 20)))
    }

    @Test
    fun textos() {
        assertEquals("En 30 min", Avisos.cuantoFalta(ms(d, 15), ms(d, 14, 30)))
        assertEquals("En 1 hora", Avisos.cuantoFalta(ms(d, 15), ms(d, 14)))
        assertEquals("En 1 h 15 min", Avisos.cuantoFalta(ms(d, 15), ms(d, 13, 45)))
        assertEquals("Ahora", Avisos.cuantoFalta(ms(d, 15), ms(d, 15, 1)))
        assertEquals(listOf("No", "10 min", "30 min", "1 hora"), Avisos.OPCIONES.map { Avisos.etiqueta(it) })
    }
}
