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
        "^(que|cual|cuales|cuando|cuanto|cuantos|cuanta|cuantas|para cuando|donde|como|en que|tengo algo|hay algo|me queda|me quedo|decime|mostrame|contame|" +
            "me gustaria saber|quiero saber|necesito saber|sabes)\\b|\\bque tengo\\b|\\btengo (algo|pendiente)"
    )
    private val TAREA = Regex(
        "\\b(tengo que|hay que|acordate|recordame|recorda|no te olvides|no me olvide|comprar|llamar|pagar|mandar|" +
            "enviar|hacer|traer|buscar|pedir|sacar turno|renovar|arreglar|limpiar|terminar|preparar|revisar)\\b"
    )
    private val EVENTO = Regex(
        "\\b(turno|reunion|cumple|cumpleanos|partido|cena|almuerzo|cita|clase|examen|viaje|vuelo|fiesta|" +
            "casamiento|evento|compromiso|entrevista|consulta medica|congreso|vacaciones|recibida|recibido|graduacion|" +
            "colacion|acto|boda|show|recital|obra|torneo|carrera)\\b"
    )

    /**
     * Pedidos de guardar algo: "agendá", "anotá", "guardá", "recordame"... Nunca son consultas,
     * aunque después venga "que tengo" ("anotá que tengo turno"). La voz los transcribe sin tilde.
     */
    private val ORDEN = Regex(
        "^(?:por favor\\s+)?(?:agend[a-z]*|anot[a-z]*|guard[a-z]*|record[a-z]*|acordate|no te olvides|apunt[a-z]*|" +
            "carg[a-z]*|agreg[a-z]*|pone|pon[eé]me|sum[a-z]*)\\b"
    )

    /** Con "agendá" (y no "anotá"/"guardá") lo que tiene fecha es un evento. */
    private val AGENDAR = Regex("^(?:por favor\\s+)?agend[a-z]*\\b")

    /** Señales de que la frase pregunta algo, aunque falte el signo (la voz no lo pone). */
    private fun pregunta(texto: String, t: String) =
        texto.contains('?') || PREGUNTA.containsMatchIn(t) || OTRAS_PREGUNTAS.containsMatchIn(t)

    private val OTRAS_PREGUNTAS = Regex(
        "\\b(si tengo|estoy (libre|ocupado)|tengo planes|hay algo|que hay|algo pendiente|me falta|mostra|ver (la|mi) agenda)\\b"
    )

    fun esOrden(texto: String) = ORDEN.containsMatchIn(DateParser.normalizar(texto).trim())

    /** Clasificación sin IA (se usa si el modelo no está disponible). */
    fun tipoSinIA(texto: String, cuando: Cuando): Tipo {
        val t = DateParser.normalizar(texto).trim()
        val orden = ORDEN.containsMatchIn(t)
        return when {
            !orden && pregunta(texto, t) -> Tipo.CONSULTA
            cuando.hora != null || cuando.fechaFin != null -> Tipo.EVENTO
            cuando.fecha != null && AGENDAR.containsMatchIn(t) -> Tipo.EVENTO
            PASADO.containsMatchIn(t) -> Tipo.NOTA
            cuando.fecha != null && EVENTO.containsMatchIn(t) -> Tipo.EVENTO
            TAREA.containsMatchIn(t) -> Tipo.TAREA
            EVENTO.containsMatchIn(t) -> Tipo.EVENTO
            else -> Tipo.NOTA
        }
    }

    private val PASADO = Regex(
        "\\b(termine|hice|fui|estuve|tuve|sali|salio|comi|corri|vi|hable|llame|pague|compre|aprendi|" +
            "me senti|me fue|estuvo|anduvo|nos fue|fuimos|hicimos|terminamos)\\b"
    )

    private val PREFIJOS = Regex(
        "^(?:(?:por favor )?(?:anot[aá]r?(?:me)?|agend[aá]r?(?:me)?|guard[aá]r?|record[aá]me|acordate|no te olvides|" +
            "no me olvide|tengo que|hay que|necesito|tengo|voy a tener|vamos a tener|hay)\\s+(?:(?:de|que|en la agenda|para)\\s+)?)" +
            "(?:(?:un|una)\\s+)?",
        RegexOption.IGNORE_CASE,
    )

    /** Sin IA: saca "anotá que", "acordate de", etc. del comienzo. */
    fun quitarPrefijos(texto: String): String =
        texto.trim().replace(PREFIJOS, "").trim()
            .replace(Regex("^(?:un|una)\\s+", RegexOption.IGNORE_CASE), "")
            .replaceFirstChar { it.uppercase() }.ifEmpty { texto.trim() }

    /**
     * Sin IA: toma como lugar lo que sigue a "en" ("en el Sanatorio Allende", "en lo de Nico"),
     * hasta una coma o un " y ". Recibe el texto ya sin fecha ni hora.
     */
    fun lugarSinIA(texto: String): String? {
        val m = Regex("(?:^|\\s)en\\s+(?:(?:la|el|los|las)\\s+)?([^,.;]+?)(?=\\s+y\\s|[,.;]|$)", RegexOption.IGNORE_CASE)
            .findAll(texto).lastOrNull() ?: return null
        val l = m.groupValues[1].trim()
        val palabras = l.split(Regex("\\s+")).size
        if (l.isEmpty() || palabras > 6 || l.first().isDigit()) return null
        if (Regex("^(la |el )?(agenda|calendario|mente|cuenta)$", RegexOption.IGNORE_CASE).matches(l)) return null
        return l
    }

    /**
     * Corrige la decisión de la IA:
     * - lo que tiene hora o fecha de fin es un evento;
     * - "consulta" solo vale si la frase pregunta algo y no es un pedido de guardar
     *   ("agendá recibida de Rochi el 18 de diciembre" no es una consulta); si no, deciden las reglas.
     */
    fun ajustar(tipo: Tipo, cuando: Cuando, texto: String): Tipo {
        val t = DateParser.normalizar(texto).trim()
        if (tipo == Tipo.CONSULTA) {
            return if (!ORDEN.containsMatchIn(t) && pregunta(texto, t)) tipo else tipoSinIA(texto, cuando)
        }
        return when {
            cuando.hora != null || cuando.fechaFin != null -> Tipo.EVENTO
            else -> tipo
        }
    }
}
