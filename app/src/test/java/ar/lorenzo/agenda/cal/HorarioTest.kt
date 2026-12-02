package ar.lorenzo.agenda.cal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class HorarioTest {
    private val zona = ZoneId.of("America/Argentina/Cordoba")
    private val martes = LocalDate.of(2026, 12, 1).toEpochDay()

    private fun ms(d: LocalDate, h: Int, m: Int = 0) = ZonedDateTime.of(d.atTime(h, m), zona).toInstant().toEpochMilli()
    private fun utc(d: LocalDate) = d.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    private val d = LocalDate.of(2026, 12, 1)

    @Test
    fun sinHoraEsTodoElDia() {
        val h = Horario.de(martes, null, null, null, zona)
        assertTrue(h.todoElDia)
        assertEquals("UTC", h.zona)
        assertEquals(utc(d), h.inicioMs)
        assertEquals(utc(d.plusDays(1)), h.finMs)
    }

    @Test
    fun variosDiasSinHoraIncluyeElUltimo() {
        val h = Horario.de(martes, null, martes + 2, null, zona)
        assertEquals(utc(d.plusDays(3)), h.finMs)
    }

    @Test
    fun conHoraSinFinDuraUnaHora() {
        val h = Horario.de(martes, 10 * 60, null, null, zona)
        assertFalse(h.todoElDia)
        assertEquals(zona.id, h.zona)
        assertEquals(ms(d, 10), h.inicioMs)
        assertEquals(ms(d, 11), h.finMs)
    }

    @Test
    fun rangoElMismoDia() {
        val h = Horario.de(martes, 15 * 60, martes, 17 * 60 + 30, zona)
        assertEquals(ms(d, 15), h.inicioMs)
        assertEquals(ms(d, 17, 30), h.finMs)
    }

    @Test
    fun finAntesDelInicioPasaAlDiaSiguiente() {
        // "de 22 a 2" guardado sin el día siguiente
        val h = Horario.de(martes, 22 * 60, martes, 2 * 60, zona)
        assertEquals(ms(d.plusDays(1), 2), h.finMs)
    }

    @Test
    fun finConDiaSinHoraTerminaAlFinalDeEseDia() {
        val h = Horario.de(martes, 9 * 60, martes + 1, null, zona)
        assertEquals(ms(d.plusDays(2), 0), h.finMs)
    }

    @Test
    fun diaFinAnteriorSeIgnora() {
        val h = Horario.de(martes, null, martes - 3, null, zona)
        assertEquals(utc(d.plusDays(1)), h.finMs)
    }
}
