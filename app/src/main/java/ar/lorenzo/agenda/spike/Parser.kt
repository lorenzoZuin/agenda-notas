package ar.lorenzo.agenda.spike

import org.json.JSONObject

/** Prompt, gramática y casos de prueba del intérprete de mensajes. */
object Parser {

    val SYSTEM_PROMPT = """
Clasificás mensajes en español rioplatense para una agenda personal y respondés solo JSON.
- tipo:
  "evento": algo que pasa en un día u hora (turno, reunión, cumpleaños, partido).
  "tarea": algo que hay que hacer, sin hora fija.
  "nota": información o un registro para guardar.
  "consulta": la persona quiere saber algo de su agenda, tareas o notas, aunque no haya signos de pregunta ("qué tengo", "me gustaría saber", "decime si").
- texto: resumen corto del mensaje actual, sin fecha, hora ni lugar. Nunca copies texto de los ejemplos.
- lugar: dónde ocurre, si se menciona (local, dirección, consultorio, casa de alguien), sin "en"; si no, null.
Ejemplos:
Mensaje: el viernes a las 9 vacuna del perro en la veterinaria San Roque
JSON: {"tipo": "evento", "texto": "vacuna del perro", "lugar": "veterinaria San Roque"}
Mensaje: hay que renovar el seguro del auto
JSON: {"tipo": "tarea", "texto": "renovar el seguro del auto", "lugar": null}
Mensaje: hoy corrí 5 km en el Parque Sarmiento y me sentí bien
JSON: {"tipo": "nota", "texto": "corrí 5 km y me sentí bien", "lugar": "Parque Sarmiento"}
Mensaje: qué tengo el sábado
JSON: {"tipo": "consulta", "texto": "agenda del sábado", "lugar": null}
Mensaje: me quedó algo pendiente
JSON: {"tipo": "consulta", "texto": "tareas pendientes", "lugar": null}
Mensaje: anotá que el auto hace un ruido raro
JSON: {"tipo": "nota", "texto": "el auto hace un ruido raro", "lugar": null}
Mensaje: el 20 de 15 a 16 turno con el traumatólogo en el Hospital Privado
JSON: {"tipo": "evento", "texto": "turno con el traumatólogo", "lugar": "Hospital Privado"}
Mensaje: acordate de mandarle el presupuesto a Carlos
JSON: {"tipo": "tarea", "texto": "mandarle el presupuesto a Carlos", "lugar": null}
Mensaje: cena el sábado en lo de Ana
JSON: {"tipo": "evento", "texto": "cena", "lugar": "lo de Ana"}
""".trim()

    // GBNF: la salida siempre es {"tipo", "texto", "lugar"}. Fecha y hora las resuelve DateParser.
    val GRAMMAR = """
root ::= "{\"tipo\": " tipo ", \"texto\": " str ", \"lugar\": " (str | "null") "}"
tipo ::= "\"nota\"" | "\"tarea\"" | "\"evento\"" | "\"consulta\""
str ::= "\"" char{0,80} "\""
char ::= [^"\\\x7F\x00-\x1F] | "\\" ["\\/bfnrt]
""".trim()

    fun userMessage(text: String) = "Mensaje: ${text.trim()}"

    data class Result(
        val input: String,
        val output: String,
        val tipo: String?,
        val texto: String?,
        val lugar: String?,
        val validJson: Boolean,
        val nPrompt: Int,
        val nReused: Int,
        val nEval: Int,
        val tPromptMs: Double,
        val tRestoreMs: Double,
        val stateKb: Int,
        val nGen: Int,
        val tGenMs: Double,
        val tGrammarMs: Double,
        val tTotalMs: Double,
        val error: String?,
    ) {
        val genTokPerSec get() = if (tGenMs > 0) nGen * 1000.0 / tGenMs else 0.0
        val promptTokPerSec get() = if (tPromptMs > 0) nEval * 1000.0 / tPromptMs else 0.0
    }

    fun parseRun(input: String, raw: String): Result {
        val m = runCatching { JSONObject(raw) }.getOrNull()
        val err = m?.optString("error")?.takeIf { it.isNotEmpty() } ?: if (m == null) "respuesta nativa inválida" else null
        val out = m?.optString("output") ?: ""
        val parsed = runCatching { JSONObject(out) }.getOrNull()
        fun field(k: String) = parsed?.let { if (it.isNull(k)) null else it.optString(k) }
        return Result(
            input = input,
            output = out,
            tipo = field("tipo"),
            texto = field("texto"),
            lugar = field("lugar"),
            validJson = parsed != null,
            nPrompt = m?.optInt("n_prompt") ?: 0,
            nReused = m?.optInt("n_reused") ?: 0,
            nEval = m?.optInt("n_eval") ?: 0,
            tPromptMs = m?.optDouble("t_prompt_ms") ?: 0.0,
            tRestoreMs = m?.optDouble("t_restore_ms") ?: 0.0,
            stateKb = m?.optInt("state_kb") ?: 0,
            nGen = m?.optInt("n_gen") ?: 0,
            tGenMs = m?.optDouble("t_gen_ms") ?: 0.0,
            tGrammarMs = m?.optDouble("t_grammar_ms") ?: 0.0,
            tTotalMs = m?.optDouble("t_total_ms") ?: 0.0,
            error = err,
        )
    }

    data class Aciertos(val tipo: Boolean, val fecha: Boolean, val hora: Boolean, val lugar: Boolean)

    /** tipo y lugar los decide la IA; fecha y hora (inicio y fin), el DateParser. */
    fun check(c: Caso, r: Result, w: Cuando) = Aciertos(
        tipo = r.tipo == c.tipo,
        fecha = w.clave == c.clave && w.claveFin == c.claveFin,
        hora = w.hora == c.hora && w.horaFin == c.horaFin,
        lugar = if (c.lugar == null) r.lugar == null
        else r.lugar?.let { DateParser.normalizar(it).contains(c.lugar) } == true,
    )
}

/** Resultado completo de interpretar una frase. */
data class Interpretacion(val r: Parser.Result, val w: Cuando) {
    /** Texto sin fecha/hora/lugar (en consultas se deja como vino). */
    val texto: String? get() = r.texto?.let { if (r.tipo == "consulta") it else DateParser.limpiarTexto(it, r.lugar) }

    fun resumen(): String = buildString {
        append(r.tipo ?: "?")
        append(" · \"").append(texto ?: "").append("\"")
        r.lugar?.let { append(" · en ").append(it) }
        if (w.fecha != null || w.hora != null) append(" · ").append(w.fecha ?: "").append(" ").append(w.hora ?: "")
        if (w.fechaFin != null || w.horaFin != null) append(" → ").append(w.fechaFin ?: "").append(" ").append(w.horaFin ?: "")
        if (w.fecha == null && w.clave != null) append(" (").append(w.clave).append(")")
    }.replace(Regex(" +"), " ")
}
