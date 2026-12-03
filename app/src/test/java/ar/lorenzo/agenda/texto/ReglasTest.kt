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
        assertEquals(Tipo.EVENTO, Reglas.ajustar(Tipo.NOTA, w, "vacaciones del lunes al viernes"))
        val q = "qué tengo mañana a las 10"
        assertEquals(Tipo.CONSULTA, Reglas.ajustar(Tipo.CONSULTA, DateParser.parse(q, hoy), q))
    }

    /** Si la IA dice "consulta" pero la frase es un pedido de guardar, deciden las reglas. */
    @Test
    fun pedidoDeGuardarNoEsConsulta() {
        fun ajustado(f: String) = Reglas.ajustar(Tipo.CONSULTA, DateParser.parse(f, hoy), f)
        assertEquals(Tipo.EVENTO, ajustado("agenda recibida rochi el 18 de diciembre"))
        assertEquals(Tipo.EVENTO, ajustado("agendá la recibida de Rochi el 18 de diciembre"))
        assertEquals(Tipo.TAREA, ajustado("anotá que tengo que llevar el auto al service"))
        assertEquals(Tipo.NOTA, ajustado("guardá que la clave del wifi es pepito"))
        assertEquals(Tipo.CONSULTA, ajustado("me gustaría saber si el jueves tengo planes"))
        assertEquals(Tipo.CONSULTA, ajustado("decime si estoy libre el sábado"))
    }

    @Test
    fun quitaPrefijos() {
        assertEquals("Llamar al plomero", Reglas.quitarPrefijos("tengo que llamar al plomero"))
        assertEquals("Puntada", Reglas.quitarPrefijos("voy a tener una puntada"))
        assertEquals("Clave del wifi", Reglas.quitarPrefijos("anotá que clave del wifi"))
    }
}
