package ar.lorenzo.agenda.spike

import org.json.JSONObject

/** Prompt, gramática y casos de prueba del intérprete de mensajes. */
object Parser {

    val SYSTEM_PROMPT = """
Convertís mensajes en español rioplatense en JSON para una agenda personal.
Campos:
- tipo: "evento" (algo en un día u hora: turnos, reuniones, cumpleaños), "tarea" (algo que hay que hacer, sin hora fija), "nota" (información o registro para guardar), "consulta" (una pregunta sobre la agenda, las tareas o las notas).
- texto: descripción corta, sin la fecha ni la hora.
- fecha: la expresión de fecha tal como aparece ("hoy", "mañana", "el viernes", "12 de marzo") o null.
- hora: HH:MM en formato 24 horas o null. "las 3 de la tarde" = "15:00".
Ejemplos:
Mensaje: el viernes a las 9 de la mañana vacuna del perro
JSON: {"tipo": "evento", "texto": "vacuna del perro", "fecha": "el viernes", "hora": "09:00"}
Mensaje: hay que renovar el seguro del auto
JSON: {"tipo": "tarea", "texto": "renovar el seguro del auto", "fecha": null, "hora": null}
Mensaje: hoy corrí 5 km y me sentí bien
JSON: {"tipo": "nota", "texto": "corrí 5 km y me sentí bien", "fecha": "hoy", "hora": null}
Mensaje: ¿qué eventos tengo esta semana?
JSON: {"tipo": "consulta", "texto": "eventos de esta semana", "fecha": "esta semana", "hora": null}
Respondé solo con el JSON.
""".trim()

    // GBNF: la salida siempre es un JSON con estos 4 campos, en este orden.
    val GRAMMAR = """
root ::= "{\"tipo\": " tipo ", \"texto\": " str ", \"fecha\": " (str | "null") ", \"hora\": " hora "}"
tipo ::= "\"nota\"" | "\"tarea\"" | "\"evento\"" | "\"consulta\""
hora ::= "null" | "\"" [0-2] [0-9] ":" [0-5] [0-9] "\""
str ::= "\"" char{0,80} "\""
char ::= [^"\\\x7F\x00-\x1F] | "\\" ["\\/bfnrt]
""".trim()

    fun userMessage(text: String) = "Mensaje: ${text.trim()}"

    data class Case(val text: String, val tipo: String, val hora: String?, val tieneFecha: Boolean)

    val CASES = listOf(
        Case("Mañana a las 10 tengo turno con el dentista", "evento", "10:00", true),
        Case("Tengo que llamar al plomero", "tarea", null, false),
        Case("Hoy terminé el informe y la reunión salió bien", "nota", null, true),
        Case("¿Qué tengo para el jueves?", "consulta", null, true),
        Case("Reunión con el equipo el martes a las cuatro de la tarde", "evento", "16:00", true),
        Case("Acordate de comprar pan cuando salgas", "tarea", null, false),
        Case("¿Qué tareas tengo pendientes?", "consulta", null, false),
        Case("El cumpleaños de Juan es el 3 de diciembre", "evento", null, true),
        Case("Anotá que la clave del wifi de la oficina la tiene Marta", "nota", null, false),
        Case("Pasado mañana a las 21:30 cena en lo de mis viejos", "evento", "21:30", true),
    )

    data class Result(
        val input: String,
        val output: String,
        val tipo: String?,
        val texto: String?,
        val fecha: String?,
        val hora: String?,
        val validJson: Boolean,
        val nPrompt: Int,
        val nReused: Int,
        val nEval: Int,
        val tPromptMs: Double,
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
            fecha = field("fecha"),
            hora = field("hora"),
            validJson = parsed != null,
            nPrompt = m?.optInt("n_prompt") ?: 0,
            nReused = m?.optInt("n_reused") ?: 0,
            nEval = m?.optInt("n_eval") ?: 0,
            tPromptMs = m?.optDouble("t_prompt_ms") ?: 0.0,
            nGen = m?.optInt("n_gen") ?: 0,
            tGenMs = m?.optDouble("t_gen_ms") ?: 0.0,
            tGrammarMs = m?.optDouble("t_grammar_ms") ?: 0.0,
            tTotalMs = m?.optDouble("t_total_ms") ?: 0.0,
            error = err,
        )
    }

    fun check(c: Case, r: Result): Triple<Boolean, Boolean, Boolean> = Triple(
        r.tipo == c.tipo,
        r.hora == c.hora,
        (r.fecha != null) == c.tieneFecha,
    )
}
