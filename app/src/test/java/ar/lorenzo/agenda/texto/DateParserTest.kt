package ar.lorenzo.agenda.texto

import ar.lorenzo.agenda.diag.CASOS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DateParserTest {
    private val hoy = LocalDate.of(2026, 11, 29) // domingo

    @Test
    fun todasLasFrasesDePrueba() {
        val fallas = CASOS.mapNotNull { c ->
            val w = DateParser.parse(c.texto, hoy)
            val ok = w.clave == c.clave && w.hora == c.hora && w.claveFin == c.claveFin && w.horaFin == c.horaFin
            if (ok) null else "${c.texto} -> ${w.clave} ${w.hora} / ${w.claveFin} ${w.horaFin}"
        }
        assertTrue(fallas.joinToString("\n"), fallas.isEmpty())
    }

    @Test
    fun finConSoloHoraEsElMismoDiaOElSiguiente() {
        val mismo = DateParser.parse("el martes de 3 a 5 de la tarde", hoy)
        assertEquals(mismo.fecha, mismo.fechaFin)
        val cruza = DateParser.parse("el viernes de 22 a 2", hoy)
        assertEquals(cruza.fecha!!.plusDays(1), cruza.fechaFin)
    }

    @Test
    fun variosDiasConHora() {
        val w = DateParser.parse("desde el lunes a las 9 hasta el viernes a las 18", hoy)
        assertEquals("09:00", w.hora)
        assertEquals("18:00", w.horaFin)
        assertEquals(LocalDate.of(2026, 11, 30), w.fecha)
        assertEquals(LocalDate.of(2026, 12, 4), w.fechaFin)
    }

    @Test
    fun conflictoEntreDiaYFecha() {
        assertTrue(DateParser.parse("jueves 8 de diciembre reunión", hoy).conflicto) // el 8/12/2026 es martes
        assertFalse(DateParser.parse("martes 8 de diciembre reunión", hoy).conflicto)
    }

    @Test
    fun limpiaFechaHoraYLugarDelTexto() {
        assertEquals("reunión con el equipo", DateParser.limpiarTexto("reunión con el equipo el martes a las cuatro de la tarde", null))
        assertEquals("compromiso", DateParser.limpiarTexto("compromiso de 8 a 9 en la Cristo Redentor", "Cristo Redentor"))
        assertEquals("Una reunión", DateParser.limpiarTexto("Una reunión a las 4 p.m", null))
        assertEquals("cumpleaños de Juan", DateParser.limpiarTexto("cumpleaños de Juan es", null))
    }

    @Test
    fun cuandoTextoSeVuelveALeerIgual() {
        val d = LocalDate.of(2026, 12, 1)
        val casos = listOf(
            listOf(d, 600, d, 660), listOf(d, 600, null, null), listOf(d, null, null, null),
            listOf(d, null, LocalDate.of(2026, 12, 5), null), listOf(d, 1320, d.plusDays(1), 120),
            listOf(LocalDate.of(2026, 3, 10), 540, LocalDate.of(2026, 3, 10), 600),
            listOf(d, 540, LocalDate.of(2026, 12, 5), 1080),
        )
        for (c in casos) {
            val dia = c[0] as LocalDate?
            val h = c[1] as Int?
            val fin = c[2] as LocalDate?
            val hf = c[3] as Int?
            val txt = Formato.cuandoTexto(dia, h, fin, hf)
            val w = DateParser.parse(txt, hoy)
            assertEquals(txt, dia, w.fecha)
            assertEquals(txt, h, w.horaMin)
            assertEquals(txt, hf, w.horaFinMin)
            assertEquals(txt, fin, w.fechaFin)
        }
    }
}
