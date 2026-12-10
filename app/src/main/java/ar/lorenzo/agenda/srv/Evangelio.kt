package ar.lorenzo.agenda.srv

import java.time.LocalDate

/** El evangelio de un día, sacado de la página "Evangelio de hoy" de Vatican News. */
data class Evangelio(
    /** Fecha ISO ("2026-12-10"). */
    val fecha: String,
    /** "Jueves de la segunda semana de Adviento"; null si la página no lo trae. */
    val diaLiturgico: String?,
    /** "Lectura del santo evangelio según san Mateo"; algunos días no viene. */
    val encabezado: String?,
    /** "Mateo 11, 11-15". */
    val cita: String?,
    val parrafos: List<String>,
) {
    val url: String get() = LectorEvangelio.url(LocalDate.parse(fecha))
}

/**
 * Lee el HTML de `vaticannews.va/es/evangelio-de-hoy/AAAA/MM/DD.html`. Kotlin puro (sin Android) para
 * testearlo en JVM. La página tiene secciones con `<h2>` ("Lectura del Día", "Evangelio del Día",
 * "Las palabras de los Papas"); el texto va en el `div.section__content` que sigue al título.
 */
object LectorEvangelio {
    private const val BASE = "https://www.vaticannews.va/es/evangelio-de-hoy"

    fun url(dia: LocalDate): String =
        "%s/%04d/%02d/%02d.html".format(BASE, dia.year, dia.monthValue, dia.dayOfMonth)

    private val TITULO = Regex("""<h2[^>]*>\s*Evangelio del D(?:í|&iacute;)a\s*</h2>""", RegexOption.IGNORE_CASE)
    private val LITURGICO = Regex("""class="indicazioneLiturgica"[^>]*>\s*<span[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
    private val DOBLE_BR = Regex("""<br\s*/?>\s*(?:&nbsp;|\s)*<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val BR = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val FIN_PARRAFO = Regex("""</p\s*>|<p(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
    private val ETIQUETA = Regex("""<[^>]+>""")
    private val ESPACIOS = Regex("""[ \t ]+""")

    /** Cita bíblica corta: "Mateo 11, 11-15", "Juan 1, 6-8. 19-28", "1 Juan 2, 3". */
    private val CITA = Regex("""^(?:[1-3]\s?)?\p{Lu}[\p{L}.]*(?:\s\p{L}+)?\s+\d+\s*,\s*\d.*$""")

    /** Devuelve null si la página no tiene la sección del evangelio (o vino vacía). */
    fun leer(html: String, dia: LocalDate): Evangelio? {
        val titulo = TITULO.find(html) ?: return null
        val inicio = html.indexOf("section__content", titulo.range.last).takeIf { it >= 0 } ?: return null
        val abre = html.indexOf('>', inicio).takeIf { it >= 0 } ?: return null
        val fin = html.indexOf("</section>", abre).let { if (it < 0) html.length else it }
        val parrafos = parrafos(html.substring(abre + 1, fin))
        if (parrafos.isEmpty()) return null

        var resto = parrafos
        val encabezado = resto.firstOrNull()?.takeIf { it.startsWith("Lectura del", ignoreCase = true) || it.startsWith("Evangelio según", ignoreCase = true) }
        if (encabezado != null) resto = resto.drop(1)
        val cita = resto.firstOrNull()?.takeIf { it.length <= 60 && CITA.matches(it) }
        if (cita != null) resto = resto.drop(1)
        if (resto.isEmpty()) return null

        val liturgico = LITURGICO.find(html)?.groupValues?.get(1)?.let { limpiar(it) }?.takeIf { it.isNotBlank() }
        return Evangelio(dia.toString(), liturgico, encabezado, cita, resto)
    }

    /** Separa en párrafos: `<p>` y dos `<br>` seguidos cortan párrafo; un `<br>` solo es un salto de renglón. */
    private fun parrafos(fragmento: String): List<String> =
        fragmento.replace(DOBLE_BR, "\u0000").replace(FIN_PARRAFO, "\u0000").replace(BR, "\n")
            .split('\u0000')
            .map { p -> p.lines().joinToString("\n") { limpiar(it) }.trim('\n', ' ') }
            .map { it.replace(Regex("\n{2,}"), "\n") }
            .filter { it.isNotBlank() }

    private fun limpiar(s: String): String =
        decodificar(s.replace(ETIQUETA, "")).replace(ESPACIOS, " ").trim()

    private val ENTIDADES = mapOf(
        "aacute" to "á", "eacute" to "é", "iacute" to "í", "oacute" to "ó", "uacute" to "ú",
        "Aacute" to "Á", "Eacute" to "É", "Iacute" to "Í", "Oacute" to "Ó", "Uacute" to "Ú",
        "ntilde" to "ñ", "Ntilde" to "Ñ", "uuml" to "ü", "Uuml" to "Ü",
        "iquest" to "¿", "iexcl" to "¡", "laquo" to "«", "raquo" to "»",
        "ldquo" to "“", "rdquo" to "”", "lsquo" to "‘", "rsquo" to "’", "hellip" to "…",
        "ndash" to "–", "mdash" to "—", "quot" to "\"", "apos" to "'", "amp" to "&", "lt" to "<", "gt" to ">",
        "nbsp" to " ", "copy" to "©", "middot" to "·",
    )
    private val ENTIDAD = Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")

    fun decodificar(s: String): String = ENTIDAD.replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") || e.startsWith("#X") -> e.drop(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
            e.startsWith("#") -> e.drop(1).toIntOrNull()?.let { String(Character.toChars(it)) }
            else -> ENTIDADES[e]
        } ?: m.value
    }

    // ------------------------------------------------------------ Caché en disco (texto plano)

    /** Una línea por campo y los párrafos al final, separados por una línea vacía. */
    fun guardar(e: Evangelio): String = buildString {
        appendLine("evangelio 1")
        appendLine(e.fecha)
        appendLine(e.diaLiturgico.orEmpty())
        appendLine(e.encabezado.orEmpty())
        appendLine(e.cita.orEmpty())
        append(e.parrafos.joinToString("\n\n"))
    }

    fun cargar(texto: String): Evangelio? {
        val lineas = texto.split('\n')
        if (lineas.size < 6 || lineas[0] != "evangelio 1") return null
        val parrafos = lineas.drop(5).joinToString("\n").split("\n\n").filter { it.isNotBlank() }
        if (parrafos.isEmpty()) return null
        return Evangelio(
            fecha = lineas[1],
            diaLiturgico = lineas[2].ifBlank { null },
            encabezado = lineas[3].ifBlank { null },
            cita = lineas[4].ifBlank { null },
            parrafos = parrafos,
        )
    }
}
