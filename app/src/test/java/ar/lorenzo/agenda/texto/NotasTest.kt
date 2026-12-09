package ar.lorenzo.agenda.texto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NotasTest {
    private val hoy = LocalDate.of(2026, 12, 9)

    @Test
    fun leeYEscribeUnaLista() {
        val cuerpo = "[ ] leche\n[x] pan\n[ ] yerba"
        val r = Notas.leer(cuerpo)
        assertEquals(listOf(Renglon("leche"), Renglon("pan", true), Renglon("yerba")), r)
        assertEquals(cuerpo, Notas.escribir(r))
    }

    @Test
    fun ordenaLosTildadosAlFinal() {
        val r = Notas.ordenar(Notas.leer("[x] pan\n[ ] leche\n[x] queso\n[ ] yerba"))
        assertEquals(listOf("leche", "yerba", "pan", "queso"), r.map { it.texto })
    }

    @Test
    fun textoALista() {
        assertEquals("[ ] leche\n[ ] pan\n[ ] yerba", Notas.aLista("- leche\n\n1. pan\nyerba"))
    }

    @Test
    fun listaATexto() {
        assertEquals("leche\npan", Notas.aTexto("[ ] leche\n[x] pan"))
    }

    @Test
    fun agregaYQuitaRenglonesDictados() {
        val r = Notas.renglon("comprar pilas", "el chino")
        assertEquals("comprar pilas (en el chino)", r)
        val cuerpo = Notas.agregar("ideas sueltas", r, lista = false)
        assertEquals("ideas sueltas\ncomprar pilas (en el chino)", cuerpo)
        assertEquals("ideas sueltas", Notas.quitar(cuerpo, r))
    }

    @Test
    fun agregaEnUnaListaComoPendiente() {
        val cuerpo = Notas.agregar("[x] pan", "leche", lista = true)
        assertEquals("[x] pan\n[ ] leche", cuerpo)
        assertEquals("[x] pan", Notas.quitar(cuerpo, "leche"))
    }

    @Test
    fun quitarSinCoincidenciaNoToca() {
        assertEquals("hola\nchau", Notas.quitar("hola\nchau", "otra cosa"))
    }

    @Test
    fun notasViejasConSuFecha() {
        val texto = Notas.deDias(
            listOf(
                Triple(LocalDate.of(2026, 12, 7), "corrí 5 km", "Parque Sarmiento"),
                Triple(LocalDate.of(2025, 11, 2), "el auto hace un ruido", null),
            ),
            hoy,
        )
        assertEquals("2 nov 2025: el auto hace un ruido\n7 dic: corrí 5 km (en Parque Sarmiento)", texto)
    }

    @Test
    fun vistaPreviaDeListaSoloPendientes() {
        assertEquals(listOf("leche", "yerba"), Notas.vistaPrevia("[x] pan\n[ ] leche\n[ ] yerba", lista = true, max = 5))
    }

    @Test
    fun buscaSinTildes() {
        assertTrue(Notas.coincide("Súper", "[ ] leche", "super"))
        assertTrue(Notas.coincide("Ideas", "llamar a la tía", "TIA"))
        assertFalse(Notas.coincide("Súper", "leche", "pan"))
    }
}
