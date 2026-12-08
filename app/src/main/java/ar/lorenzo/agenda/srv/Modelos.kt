package ar.lorenzo.agenda.srv

import java.text.NumberFormat
import java.util.Locale

/**
 * Lo que manda el servidor casero en `GET /hoy` (ver `servidor/README.md`).
 * Kotlin puro, sin Android: el texto que se muestra se arma acá y se testea en JVM.
 */
data class PromoDia(
    val id: String,
    val marca: String,
    val nombreMarca: String,
    val rubro: String?,
    val titulo: String,
    val descripcion: String,
    val porcentaje: Double?,
    val montoFijo: Double?,
    val tope: Double?,
    /** por_compra, diario, semanal o mensual. */
    val topePeriodo: String?,
    /** 0 = lunes … 6 = domingo; vacía = todos los días. */
    val diasSemana: List<Int>,
    /** "HH:MM". */
    val horaDesde: String?,
    val horaHasta: String?,
    val medioPago: String?,
    val condicion: String?,
    val paqueteAndroid: String?,
    /** "oficial", el medio de la guía ("iProfesional") o "manual". */
    val fuente: String?,
    val fuenteUrl: String?,
)

data class FuenteNoticia(val medio: String, val url: String)

data class NoticiaDia(
    val id: String,
    val titulo: String,
    val resumen: String,
    /** argentina, economia o internacional. */
    val categoria: String,
    val nombreCategoria: String,
    val puntaje: Int,
    /** Cuántos medios distintos la publicaron. */
    val cobertura: Int,
    val fuentes: List<FuenteNoticia>,
)

data class DatosHoy(
    /** AAAA-MM-DD según el servidor: las promos valen para ese día. */
    val fecha: String,
    val promos: List<PromoDia>,
    val noticias: List<NoticiaDia>,
)

/** Textos de una promo para las tarjetas: "20%", "Tope $10.000 por semana", "Miércoles", … */
object TextoPromo {
    private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val CORTOS = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
    private val pesos = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-AR"))

    fun pesos(monto: Double): String = "$" + pesos.format(Math.round(monto))

    /** El número grande de la tarjeta. */
    fun valor(p: PromoDia): String = when {
        p.porcentaje != null -> {
            val n = p.porcentaje
            (if (n % 1.0 == 0.0) n.toLong().toString() else n.toString().replace('.', ',')) + "%"
        }
        p.montoFijo != null -> pesos(p.montoFijo)
        else -> ""
    }

    fun tope(p: PromoDia): String? {
        val t = p.tope ?: return if (p.porcentaje != null) "Sin tope" else null
        val periodo = when (p.topePeriodo) {
            "por_compra" -> " por compra"
            "diario" -> " por día"
            "semanal" -> " por semana"
            "mensual" -> " por mes"
            else -> ""
        }
        return "Tope ${pesos(t)}$periodo"
    }

    /** "Todos los días", "Miércoles", "Lunes a viernes", "Sáb y dom", "Lun, mié y vie". */
    fun dias(d: List<Int>): String {
        val s = d.distinct().sorted()
        return when {
            s.isEmpty() || s.size == 7 -> "Todos los días"
            s.size == 1 -> DIAS[s[0]].replaceFirstChar { it.uppercase() }
            s == listOf(0, 1, 2, 3, 4) -> "Lunes a viernes"
            s.zipWithNext().all { (a, b) -> b == a + 1 } && s.size > 2 ->
                "${DIAS[s.first()].replaceFirstChar { it.uppercase() }} a ${DIAS[s.last()]}"
            else -> {
                val cortos = s.map { CORTOS[it] }
                (cortos.dropLast(1).joinToString(", ") + " y " + cortos.last()).replaceFirstChar { it.uppercase() }
            }
        }
    }

    /** "De 00:00 a 06:00" o null. */
    fun franja(p: PromoDia): String? =
        if (p.horaDesde != null && p.horaHasta != null) "De ${p.horaDesde} a ${p.horaHasta}" else null

    /** "Miércoles, de 00:00 a 06:00" */
    fun cuando(p: PromoDia): String = listOfNotNull(dias(p.diasSemana), franja(p)?.lowercase()).joinToString(", ")

    /** De dónde salió, para el pie de la tarjeta. */
    fun fuente(p: PromoDia): String? = when (p.fuente) {
        null, "" -> null
        "oficial" -> "Página oficial"
        "manual" -> "Cargada a mano"
        else -> "Según ${p.fuente}"
    }
}

/** Arma la URL base a partir de lo que se escribió en Ajustes ("192.168.0.24:8077" → "http://192.168.0.24:8077"). */
fun normalizarUrl(texto: String): String {
    val t = texto.trim().trimEnd('/')
    if (t.isEmpty()) return ""
    return if (t.startsWith("http://") || t.startsWith("https://")) t else "http://$t"
}
