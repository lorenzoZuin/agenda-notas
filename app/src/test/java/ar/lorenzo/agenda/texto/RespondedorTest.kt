package ar.lorenzo.agenda.texto

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Respuestas en texto a consultas abiertas, calculadas con reglas. */
class RespondedorTest {
    private val hoy = LocalDate.of(2026, 12, 3) // jueves
    private fun d(dia: Int, mes: Int = 12) = LocalDate.of(2026, mes, dia)

    private val eventos = listOf(
        Item(Tipo.EVENTO, "reunión con Pedro", d(12), horaMin = 600),
        Item(Tipo.EVENTO, "congreso", d(15), diaFin = d(16), lugar = "Hotel Quinto Centenario"),
        Item(Tipo.EVENTO, "recibida de Rochi", d(18)),
        Item(Tipo.EVENTO, "cena", d(18), horaMin = 1290),
    )
    private val tareas = listOf(Item(Tipo.TAREA, "pagar la luz", d(15)), Item(Tipo.TAREA, "llamar al plomero", null))

    private fun responder(frase: String, ahora: Int = 720): String? {
        val q = Consultas.resolver(frase, DateParser.parse(frase, hoy), hoy)
        val d1 = q.desde; val d2 = q.hasta
        val ev = if (q.intencion == Intencion.CUANDO || q.intencion == Intencion.PROXIMO) eventos
        else eventos.filter { !it.dia!!.isAfter(d2) && !(it.diaFin ?: it.dia).isBefore(d1) }
        return Respondedor.responder(q, ev, tareas, emptyList(), hoy, ahora)
    }

    @Test
    fun diasLibres() {
        // El congreso ocupa el 15 y el 16; la recibida y la cena, el 18.
        assertEquals(
            "Del sábado 12 al viernes 18 de diciembre tenés 3 días libres: domingo 13, lunes 14 y jueves 17 de diciembre.",
            responder("que dias estan sin actividades desde el 12 al 18 de diciembre"),
        )
        assertEquals(
            "Del sábado 12 al viernes 18 de diciembre tenés 3 días libres: domingo 13, lunes 14 y jueves 17 de diciembre.",
            responder("entre el 12 y el 18 de diciembre qué días tengo libres"),
        )
        assertEquals("El sábado 19 de diciembre lo tenés libre, sin eventos.", responder("estoy libre el 19 de diciembre"))
        assertEquals(
            "Del lunes 7 al domingo 13 de diciembre tenés 6 días libres: del lunes 7 al viernes 11 y domingo 13 de diciembre.",
            responder("cuándo estoy libre la semana que viene"),
        )
    }

    @Test
    fun diasOcupados() {
        assertEquals(
            "Del sábado 12 al viernes 18 de diciembre tenés algo 4 días: sábado 12, martes 15, miércoles 16 y viernes 18 de diciembre (2 eventos).",
            responder("qué días tengo algo del 12 al 18 de diciembre"),
        )
    }

    @Test
    fun cuandoEs() {
        assertEquals("Recibida de Rochi es el viernes 18 de diciembre.", responder("cuándo es la recibida de rochi"))
        assertEquals("Pagar la luz vence el martes 15 de diciembre.", responder("para cuándo tengo que pagar la luz"))
        assertEquals("Congreso es del martes 15 al miércoles 16 de diciembre, en Hotel Quinto Centenario.", responder("cuando es el congreso"))
        assertEquals("No encontré nada sobre «el casamiento de ana».", responder("cuándo es el casamiento de Ana"))
    }

    @Test
    fun contarYProximo() {
        assertEquals(
            "Del martes 15 al jueves 17 de diciembre tenés un evento.",
            responder("cuántos eventos tengo del 15 al 17 de diciembre"),
        )
        assertEquals("Tenés 2 tareas pendientes.", responder("cuántas tareas tengo pendientes"))
        assertEquals("Lo próximo es reunión con Pedro: el sábado 12 de diciembre a las 10:00.", responder("cuál es mi próximo evento"))
    }

    @Test
    fun mesEntero() {
        val q = Consultas.resolver("qué días tengo libres en enero", DateParser.parse("qué días tengo libres en enero", hoy), hoy)
        assertEquals(LocalDate.of(2027, 1, 1), q.desde)
        assertEquals(LocalDate.of(2027, 1, 31), q.hasta)
    }
}
