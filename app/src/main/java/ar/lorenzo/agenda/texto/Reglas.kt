package ar.lorenzo.agenda.texto

/** Tipos de lo que se captura. */
enum class Tipo(val clave: String, val etiqueta: String) {
    EVENTO("evento", "Evento"),
    TAREA("tarea", "Tarea"),
    NOTA("nota", "Nota"),
    CONSULTA("consulta", "Consulta");

    companion object {
        fun de(clave: String?): Tipo? = entries.firstOrNull { it.clave == clave }
    }
}

/** Reglas deterministas que complementan (o reemplazan, si no hay modelo) a la IA. */
object Reglas {

    private val PREGUNTA = Regex(
        "^(que|cual|cuales|cuando|donde|como|tengo algo|hay algo|me queda|me quedo|decime|mostrame|contame|" +
            "me gustaria saber|quiero saber|necesito saber|sabes)\\b|\\bque tengo\\b|\\btengo (algo|pendiente)"
    )
    private val TAREA = Regex(
        "\\b(tengo que|hay que|acordate|recordame|recorda|no te olvides|no me olvide|comprar|llamar|pagar|mandar|" +
            "enviar|hacer|traer|buscar|pedir|sacar turno|renovar|arreglar|limpiar|terminar|preparar|revisar)\\b"
    )
    private val EVENTO = Regex(
        "\\b(turno|reunion|cumple|cumpleanos|partido|cena|almuerzo|cita|clase|examen|viaje|vuelo|fiesta|" +
            "casamiento|evento|compromiso|entrevista|consulta medica|congreso|vacaciones)\\b"
    )

    /** Clasificación sin IA (se usa si el modelo no está disponible). */
    fun tipoSinIA(texto: String, cuando: Cuando): Tipo {
        val t = DateParser.normalizar(texto)
        return when {
            texto.contains('?') || PREGUNTA.containsMatchIn(t) -> Tipo.CONSULTA
            cuando.hora != null || cuando.fechaFin != null -> Tipo.EVENTO
            cuando.fecha != null && EVENTO.containsMatchIn(t) -> Tipo.EVENTO
            TAREA.containsMatchIn(t) -> Tipo.TAREA
            EVENTO.containsMatchIn(t) -> Tipo.EVENTO
            else -> Tipo.NOTA
        }
    }

    private val PREFIJOS = Regex(
        "^(?:(?:por favor )?(?:anot[aá]r?(?:me)?|agend[aá]r?(?:me)?|guard[aá]r?|record[aá]me|acordate|no te olvides|" +
            "no me olvide|tengo que|hay que|necesito)\\s+(?:(?:de|que|en la agenda|para)\\s+)?)",
        RegexOption.IGNORE_CASE,
    )

    /** Sin IA: saca "anotá que", "acordate de", etc. del comienzo. */
    fun quitarPrefijos(texto: String): String =
        texto.trim().replace(PREFIJOS, "").trim().replaceFirstChar { it.uppercase() }.ifEmpty { texto.trim() }

    /** Corrige la decisión de la IA: lo que tiene hora o fecha de fin es un evento. */
    fun ajustar(tipo: Tipo, cuando: Cuando): Tipo = when {
        tipo == Tipo.CONSULTA -> tipo
        cuando.hora != null || cuando.fechaFin != null -> Tipo.EVENTO
        else -> tipo
    }
}
