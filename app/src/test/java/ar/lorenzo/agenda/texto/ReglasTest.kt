package ar.lorenzo.agenda.texto

import ar.lorenzo.agenda.diag.CASOS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** El camino sin IA (modelo no descargado) tiene que acertar tipo y lugar en todas las frases de prueba. */
class ReglasTest {
    private val hoy = LocalDate.of(2026, 11, 30)

    @Test
    fun tipoYLugarSinIA() {
        val fallas = CASOS.mapNotNull { c ->
            val w = DateParser.parse(c.texto, hoy)
            val tipo = Reglas.tipoSinIA(c.texto, w)
            val base = Reglas.quitarPrefijos(c.texto)
            val lugar = if (tipo == Tipo.CONSULTA) null else Reglas.lugarSinIA(DateParser.limpiarTexto(base, null))
            val okTipo = tipo.clave == c.tipo
            val okLugar = if (c.lugar == null) lugar == null else lugar?.let { DateParser.normalizar(it).contains(c.lugar) } == true
            if (okTipo && okLugar) null else "${c.texto} -> ${tipo.clave} | ${lugar ?: "-"}"
        }
        assertTrue(fallas.joinToString("\n"), fallas.isEmpty())
    }

    @Test
    fun loQueTieneHoraOFinEsEvento() {
        val w = DateParser.parse("vacaciones del lunes al viernes", hoy)
        assertEquals(Tipo.EVENTO, Reglas.ajustar(Tipo.NOTA, w))
        assertEquals(Tipo.CONSULTA, Reglas.ajustar(Tipo.CONSULTA, DateParser.parse("qué tengo mañana a las 10", hoy)))
    }

    @Test
    fun quitaPrefijos() {
        assertEquals("Llamar al plomero", Reglas.quitarPrefijos("tengo que llamar al plomero"))
        assertEquals("Puntada", Reglas.quitarPrefijos("voy a tener una puntada"))
        assertEquals("Clave del wifi", Reglas.quitarPrefijos("anotá que clave del wifi"))
    }
}
