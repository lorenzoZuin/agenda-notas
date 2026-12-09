package ar.lorenzo.agenda.texto

import java.time.LocalDate

/** Un renglón de una nota tipo lista (lista del súper): texto y si está tildado. */
data class Renglon(val texto: String, val hecho: Boolean = false)

/**
 * Lógica de las notas estilo Keep, en Kotlin puro (se testea en JVM).
 *
 * Una nota de texto guarda el cuerpo tal cual. Una nota tipo lista guarda un renglón por línea:
 * "[ ] leche" pendiente y "[x] pan" tildado. Así no hace falta otra tabla y se puede pasar de una
 * forma a la otra sin perder nada.
 */
object Notas {
    const val TITULO_GENERAL = "General"

    private val MARCA = Regex("""^\[( |x|X)]\s?""")
    private val VINETA = Regex("""^\s*(?:[-*•]|\d+[.)])\s+""")

    /** Lee el cuerpo de una nota tipo lista. Una línea sin marca cuenta como pendiente. */
    fun leer(cuerpo: String): List<Renglon> = cuerpo.lines().filter { it.isNotBlank() }.map { l ->
        val m = MARCA.find(l)
        if (m == null) Renglon(l.trim()) else Renglon(l.substring(m.range.last + 1).trim(), m.groupValues[1] != " ")
    }

    fun escribir(renglones: List<Renglon>): String =
        renglones.filter { it.texto.isNotBlank() }.joinToString("\n") { (if (it.hecho) "[x] " else "[ ] ") + it.texto.trim() }

    /** Pendientes arriba y tildados abajo, cada grupo en su orden. */
    fun ordenar(renglones: List<Renglon>): List<Renglon> = renglones.filter { !it.hecho } + renglones.filter { it.hecho }

    /** Texto → lista: cada línea con algo es un renglón (se sacan viñetas como "- " o "1."). */
    fun aLista(cuerpo: String): String = escribir(
        cuerpo.lines().filter { it.isNotBlank() }.map { l ->
            val m = MARCA.find(l)
            if (m != null) Renglon(l.substring(m.range.last + 1).trim(), m.groupValues[1] != " ")
            else Renglon(l.replace(VINETA, "").trim())
        }
    )

    /** Lista → texto: un renglón por línea, sin las marcas. */
    fun aTexto(cuerpo: String): String = leer(cuerpo).joinToString("\n") { it.texto }

    /** Lo que se anota en la General por cada frase dictada: el texto y, si hay, el lugar. */
    fun renglon(texto: String, lugar: String?): String =
        if (lugar.isNullOrBlank()) texto.trim() else "${texto.trim()} (en ${lugar.trim()})"

    /** Agrega un renglón al final del cuerpo (en una lista, como pendiente). */
    fun agregar(cuerpo: String, renglon: String, lista: Boolean): String {
        val linea = if (lista) escribir(listOf(Renglon(renglon))) else renglon.trim()
        return if (cuerpo.isBlank()) linea else cuerpo.trimEnd() + "\n" + linea
    }

    /**
     * Saca el último renglón igual a [renglon] (al deshacer o convertir una frase dictada).
     * Si ya no está (lo editaste a mano), el cuerpo queda igual.
     */
    fun quitar(cuerpo: String, renglon: String): String {
        val lineas = cuerpo.lines()
        val buscado = renglon.trim()
        val i = lineas.indexOfLast { l ->
            val m = MARCA.find(l)
            (if (m != null) l.substring(m.range.last + 1) else l).trim() == buscado
        }
        if (i < 0) return cuerpo
        return (lineas.take(i) + lineas.drop(i + 1)).joinToString("\n").trim('\n')
    }

    /**
     * Las notas de antes estaban atadas a un día. Al pasar al estilo Keep se juntan en la General,
     * una por renglón con su fecha al frente: "7 dic: corrí 5 km (en Parque Sarmiento)".
     */
    fun deDias(viejas: List<Triple<LocalDate, String, String?>>, hoy: LocalDate): String =
        viejas.sortedBy { it.first }.joinToString("\n") { (d, texto, lugar) ->
            val fecha = "${d.dayOfMonth} ${MESES[d.monthValue - 1]}" + if (d.year != hoy.year) " ${d.year}" else ""
            "$fecha: ${renglon(texto, lugar)}"
        }

    /** Primeras líneas de una nota para la tarjeta (en una lista, solo los pendientes). */
    fun vistaPrevia(cuerpo: String, lista: Boolean, max: Int): List<String> =
        if (lista) leer(cuerpo).filter { !it.hecho }.take(max).map { it.texto }
        else cuerpo.lines().filter { it.isNotBlank() }.take(max)

    /** Para buscar: sin tildes ni mayúsculas, ¿el título o el cuerpo contienen lo buscado? */
    fun coincide(titulo: String, cuerpo: String, busqueda: String): Boolean {
        val q = DateParser.normalizar(busqueda).trim()
        if (q.isEmpty()) return true
        return DateParser.normalizar("$titulo\n$cuerpo").contains(q)
    }

    private val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
}
