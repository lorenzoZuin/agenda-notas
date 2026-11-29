package ar.lorenzo.agenda.spike

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Fecha y hora resueltas a partir del texto.
 * [clave] describe qué regla se aplicó (sirve para testear): "+0", "+1", "+2", "dow:N" (1=lunes),
 * "dm:D-M", "d:N", "semana", "semana+1", "finde".
 */
data class Cuando(val clave: String?, val fecha: LocalDate?, val hora: String?)

/** Extrae fecha y hora de frases en español con reglas deterministas (sin IA). */
object DateParser {

    private val MESES = mapOf(
        "enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6, "julio" to 7,
        "agosto" to 8, "septiembre" to 9, "setiembre" to 9, "octubre" to 10, "noviembre" to 11, "diciembre" to 12,
    )
    private val DIAS = mapOf(
        "lunes" to 1, "martes" to 2, "miercoles" to 3, "jueves" to 4, "viernes" to 5, "sabado" to 6, "domingo" to 7,
    )
    private val NUMEROS = mapOf(
        "una" to 1, "uno" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7,
        "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12,
    )
    private val NUM = "(\\d{1,2}|" + NUMEROS.keys.joinToString("|") + ")"
    private val MES = "(" + MESES.keys.joinToString("|") + ")"
    private val DIA = "(" + DIAS.keys.joinToString("|") + ")"

    fun normalizar(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[¿?¡!,;]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun parse(texto: String, hoy: LocalDate): Cuando {
        val t = " " + normalizar(texto) + " "
        val (clave, fecha) = fecha(t, hoy) ?: (null to null)
        return Cuando(clave, fecha, hora(t))
    }

    private fun num(s: String) = s.toIntOrNull() ?: NUMEROS[s]

    private fun fecha(t: String, hoy: LocalDate): Pair<String, LocalDate?>? {
        // "12 de noviembre", "3 de diciembre de 2027"
        Regex("\\b(\\d{1,2}) de $MES(?: de (\\d{4}))?\\b").find(t)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mes = MESES.getValue(m.groupValues[2])
            val anio = m.groupValues[3].toIntOrNull()
            return "dm:$d-$mes" to proximaFecha(hoy, d, mes, anio)
        }
        // "12/11", "12/11/2026"
        Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b").find(t)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mes = m.groupValues[2].toInt()
            val anio = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            return "dm:$d-$mes" to proximaFecha(hoy, d, mes, anio)
        }
        if (t.contains(" pasado manana ")) return "+2" to hoy.plusDays(2)
        // "mañana", pero no "de la mañana" / "a la mañana" / "por la mañana"
        if (Regex("(?<!la )\\bmanana\\b").containsMatchIn(t)) return "+1" to hoy.plusDays(1)
        if (Regex("\\b(hoy|esta noche|esta tarde|esta manana)\\b").containsMatchIn(t)) return "+0" to hoy
        if (Regex("\\bfin de semana\\b|\\bfinde\\b").containsMatchIn(t)) {
            return "finde" to hoy.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        }
        if (Regex("\\b(semana que viene|proxima semana)\\b").containsMatchIn(t)) {
            return "semana+1" to hoy.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        }
        if (Regex("\\besta semana\\b").containsMatchIn(t)) return "semana" to null
        // "el martes", "este viernes", "el jueves que viene"
        Regex("\\b$DIA\\b(?: (\\d{1,2})\\b)?").find(t)?.let { m ->
            val dow = DIAS.getValue(m.groupValues[1])
            val dia = m.groupValues[2].toIntOrNull()
            if (dia != null && dia in 1..31) return "d:$dia" to proximoDiaDelMes(hoy, dia)
            return "dow:$dow" to hoy.with(TemporalAdjusters.next(DayOfWeek.of(dow)))
        }
        // "el 20", "antes del 15" (día del mes, si no es una hora)
        Regex("\\b(?:el|del) (\\d{1,2})\\b(?! de )(?! ?(hs|horas)\\b)").find(t)?.let { m ->
            val d = m.groupValues[1].toInt()
            if (d in 1..31) return "d:$d" to proximoDiaDelMes(hoy, d)
        }
        return null
    }

    private fun proximaFecha(hoy: LocalDate, d: Int, mes: Int, anio: Int?): LocalDate? = runCatching {
        if (anio != null) return@runCatching LocalDate.of(anio, mes, d)
        val f = LocalDate.of(hoy.year, mes, d)
        if (f.isBefore(hoy)) f.plusYears(1) else f
    }.getOrNull()

    private fun proximoDiaDelMes(hoy: LocalDate, d: Int): LocalDate? {
        var m = hoy.withDayOfMonth(1)
        repeat(3) {
            val f = runCatching { m.withDayOfMonth(d) }.getOrNull()
            if (f != null && !f.isBefore(hoy)) return f
            m = m.plusMonths(1)
        }
        return null
    }

    private fun hora(t: String): String? {
        if (t.contains(" mediodia ")) return "12:00"
        if (t.contains(" medianoche ")) return "00:00"

        // 21:30, 9.15
        Regex("\\b(\\d{1,2})[:.](\\d{2})\\b(?: ?(hs|horas|h))?(?: de la (manana|tarde|noche|madrugada))?").find(t)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (h in 0..23 && min in 0..59) return fmt(ajustar(h, m.groupValues[4], tieneMinutos = true), min)
        }

        // "a las 10", "de las cuatro de la tarde", "a la una y media", "las 8 menos cuarto"
        val conPrefijo = Regex(
            "\\b(?:a las|de las|las|a la|tipo|como a las) $NUM(?: y (media|cuarto|\\d{1,2}))?( menos cuarto)?" +
                "(?: ?(?:hs|horas|h))?(?: de la (manana|tarde|noche|madrugada))?\\b"
        )
        // "8 de la noche" sin "a las"
        val conFranja = Regex("\\b$NUM(?: y (media|cuarto))?( menos cuarto)? de la (manana|tarde|noche|madrugada)\\b")

        val m = conPrefijo.find(t) ?: conFranja.find(t) ?: return null
        var h = num(m.groupValues[1]) ?: return null
        if (h !in 0..23) return null
        var min = when (val y = m.groupValues[2]) {
            "media" -> 30
            "cuarto" -> 15
            "" -> 0
            else -> y.toIntOrNull() ?: 0
        }
        if (m.groupValues[3].isNotEmpty()) { h -= 1; min = 45 }
        val franja = m.groupValues[4]
        return fmt(ajustar(if (h < 0) 23 else h, franja, tieneMinutos = false), min)
    }

    /** Pasa a formato 24 h según la franja; sin franja, de 1 a 7 se asume de la tarde. */
    private fun ajustar(h: Int, franja: String, tieneMinutos: Boolean): Int = when {
        h > 12 -> h
        franja == "tarde" -> if (h < 12) h + 12 else h
        franja == "noche" -> when (h) { 12 -> 0; in 6..11 -> h + 12; else -> h }
        franja == "manana" || franja == "madrugada" -> if (h == 12) 0 else h
        tieneMinutos -> h
        h in 1..7 -> h + 12
        else -> h
    }

    private fun fmt(h: Int, m: Int) = String.format(java.util.Locale.US, "%02d:%02d", h % 24, m)
}
