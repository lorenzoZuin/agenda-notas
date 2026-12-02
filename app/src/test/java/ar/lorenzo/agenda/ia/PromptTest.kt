package ar.lorenzo.agenda.ia

import ar.lorenzo.agenda.texto.Tipo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PromptTest {
    @Test
    fun leeLaRespuestaCorta() {
        val s = Prompt.leer("evento|cena|lo de Ana")
        assertEquals(Tipo.EVENTO, s.tipo)
        assertEquals("cena", s.texto)
        assertEquals("lo de Ana", s.lugar)
        assertNull(Prompt.leer("tarea|comprar pan|-").lugar)
        assertNull(Prompt.leer("cualquier cosa").tipo)
    }
}
