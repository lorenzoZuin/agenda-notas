package ar.lorenzo.agenda.srv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class EvangelioTest {
    private val dia = LocalDate.of(2026, 12, 10)

    /** Recorte fiel del HTML de Vatican News (10/12/2026). */
    private val pagina = """
        <div class="indicazioneLiturgica">
                <span>Jueves de la segunda semana de Adviento</span>
            </div>
        <section class="section section--evidence section--isStatic">
        <div class="section__head">
            <h2>Lectura del Día</h2>
        </div>
        <div class="section__wrapper">
                <div class="section__content">
                    <p>Lectura del libro de Isa&iacute;as&nbsp;</p>
        <p>Isaίas 41, 13-20</p>
        <p>“Yo, el Se&ntilde;or, te tengo asido por la diestra<br /> y yo mismo soy el que te ayuda.</p></div>
            </div>
        </section>
        <section class="section section--evidence section--isStatic">
        <div class="section__head">
            <h2>Evangelio del Día</h2>
        </div>
        <div class="section__wrapper">
                <div class="section__content">
                    <p>Lectura del santo evangelio seg&uacute;n san Mateo&nbsp;</p>
        <p>Mateo 11, 11-15</p>
        <p>En aquel tiempo, Jes&uacute;s dijo a la gente: “Yo les aseguro que no ha surgido ninguno m&aacute;s grande que Juan el Bautista.</p>
        <p>Desde los d&iacute;as de Juan el Bautista hasta ahora, el Reino de los cielos exige esfuerzo.<br /> <br /> El que tenga o&iacute;dos que oiga”.</p></div>
            </div>
        </section>
        <section class="section section--evidence section--isStatic">
        <div class="section__head">
            <h2>Las palabras de los Papas</h2>
        </div>
        <div class="section__wrapper"><div class="section__content"><p>Juan Bautista.</p></div></div>
        </section>
    """.trimIndent()

    @Test
    fun url() {
        assertEquals("https://www.vaticannews.va/es/evangelio-de-hoy/2026/12/10.html", LectorEvangelio.url(dia))
        assertEquals("https://www.vaticannews.va/es/evangelio-de-hoy/2027/01/05.html", LectorEvangelio.url(LocalDate.of(2027, 1, 5)))
    }

    @Test
    fun leeElEvangelioYNoLaPrimeraLectura() {
        val e = LectorEvangelio.leer(pagina, dia)!!
        assertEquals("2026-12-10", e.fecha)
        assertEquals("Jueves de la segunda semana de Adviento", e.diaLiturgico)
        assertEquals("Lectura del santo evangelio según san Mateo", e.encabezado)
        assertEquals("Mateo 11, 11-15", e.cita)
        assertEquals(
            listOf(
                "En aquel tiempo, Jesús dijo a la gente: “Yo les aseguro que no ha surgido ninguno más grande que Juan el Bautista.",
                "Desde los días de Juan el Bautista hasta ahora, el Reino de los cielos exige esfuerzo.",
                "El que tenga oídos que oiga”.",
            ),
            e.parrafos,
        )
    }

    @Test
    fun sinEncabezadoLaCitaVaPrimero() {
        val html = """
            <h2>Evangelio del Día</h2></div><div class="section__wrapper"><div class="section__content">
            <p>Juan 1, 6-8. 19-28</p>
            <p>Hubo un hombre enviado por Dios, que se llamaba Juan. &Eacute;ste vino como testigo.</p></div></div></section>
        """.trimIndent()
        val e = LectorEvangelio.leer(html, dia)!!
        assertNull(e.encabezado)
        assertNull(e.diaLiturgico)
        assertEquals("Juan 1, 6-8. 19-28", e.cita)
        assertEquals(listOf("Hubo un hombre enviado por Dios, que se llamaba Juan. Éste vino como testigo."), e.parrafos)
    }

    @Test
    fun unBrSoloEsSaltoDeRenglon() {
        val html = """<h2>Evangelio del Día</h2><div class="section__content"><p>Lucas 1, 46-48</p><p>Mi alma glorifica al Señor<br /> y mi espíritu se llena de júbilo.</p></div></section>"""
        assertEquals(listOf("Mi alma glorifica al Señor\ny mi espíritu se llena de júbilo."), LectorEvangelio.leer(html, dia)!!.parrafos)
    }

    @Test
    fun paginaSinEvangelio() {
        assertNull(LectorEvangelio.leer("<html><h2>Lectura del Día</h2><p>algo</p></html>", dia))
        assertNull(LectorEvangelio.leer("""<h2>Evangelio del Día</h2><div class="section__content"></div></section>""", dia))
    }

    @Test
    fun entidades() {
        assertEquals("¿Quién eres tú? «sí» & ’", LectorEvangelio.decodificar("&iquest;Qui&eacute;n eres t&uacute;? &laquo;s&iacute;&raquo; &amp; &#8217;"))
        assertEquals("&raro;", LectorEvangelio.decodificar("&raro;"))
    }

    @Test
    fun cacheIdaYVuelta() {
        val e = LectorEvangelio.leer(pagina, dia)!!
        assertEquals(e, LectorEvangelio.cargar(LectorEvangelio.guardar(e)))
        val sinDatos = e.copy(diaLiturgico = null, encabezado = null, cita = null, parrafos = listOf("uno\ndos", "tres"))
        assertEquals(sinDatos, LectorEvangelio.cargar(LectorEvangelio.guardar(sinDatos)))
        assertNull(LectorEvangelio.cargar("otra cosa"))
    }
}
