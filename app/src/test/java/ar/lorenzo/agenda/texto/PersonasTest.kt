package ar.lorenzo.agenda.texto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonasTest {
    private val cata = Persona(1, "Cata", listOf("Catalina", "mi novia"), ColorPersona.UVA)
    private val juan = Persona(2, "Juan", listOf("mi hermano"), ColorPersona.MAR)
    private val novia = Persona(3, "Novia", color = ColorPersona.SALVIA)
    private val todas = listOf(cata, juan)

    @Test
    fun detectaPorNombreSinImportarMayusculasNiTildes() {
        assertEquals(cata, Personas.detectar("cumple de Cata el 18 de diciembre", todas))
        assertEquals(cata, Personas.detectar("CATA tiene dentista mañana a las 10", todas))
        assertEquals(cata, Personas.detectar("turno de catá el jueves", todas))
        assertEquals(cata, Personas.detectar("Recordame que Cata rinde.", todas))
    }

    @Test
    fun detectaPorApodo() {
        assertEquals(cata, Personas.detectar("examen de Catalina el lunes", todas))
        assertEquals(cata, Personas.detectar("mi novia tiene recibida el viernes", todas))
        assertEquals(juan, Personas.detectar("partido de mi hermano el sábado a las 18", todas))
    }

    @Test
    fun soloPalabrasEnteras() {
        assertNull(Personas.detectar("catamarca el finde", todas))
        assertNull(Personas.detectar("comprar catalejo", todas))
        assertNull(Personas.detectar("reunión en lo de juana", todas))
        assertNull(Personas.detectar("dentista mañana a las 10", todas))
    }

    @Test
    fun ganaLaFormaMasLarga() {
        // "mi novia" (Cata) es más específico que "novia" (otra persona).
        assertEquals(cata, Personas.detectar("cena con mi novia el sábado", listOf(novia, cata)))
        // A igual largo, la que aparece primero.
        assertEquals(juan, Personas.detectar("juan y cata van al cine", listOf(cata, juan)))
    }

    @Test
    fun sinPersonasNoDetecta() {
        assertNull(Personas.detectar("cumple de cata", emptyList()))
    }

    @Test
    fun guardaYLee() {
        val lista = listOf(cata, juan, Persona(7, "Mamá", emptyList(), ColorPersona.MOSTAZA))
        assertEquals(lista, Personas.leer(Personas.serializar(lista)))
        assertEquals(emptyList<Persona>(), Personas.leer(null))
        assertEquals(emptyList<Persona>(), Personas.leer(""))
    }

    @Test
    fun apodosConComas() {
        assertEquals(listOf("cata", "Catalina", "mi novia"), Personas.apodosDe(" cata, Catalina,, mi novia, Cata "))
    }

    @Test
    fun colorLibre() {
        assertEquals(ColorPersona.SALVIA, Personas.colorLibre(emptyList()))
        assertEquals(ColorPersona.SALVIA, Personas.colorLibre(todas))
        assertEquals(ColorPersona.MOSTAZA, Personas.colorLibre(todas + novia))
    }
}
