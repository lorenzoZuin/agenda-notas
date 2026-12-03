package ar.lorenzo.agenda.texto

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Inicio y fin resueltos a partir del texto. Si el fin trae solo hora, es el mismo día que el inicio
 * (o el día siguiente si la hora de fin es anterior, ej. "de 22 a 2").
 *
 * [clave]/[claveFin] describen la regla aplicada (para testear): "+0", "+1", "+2", "dow:N" (1=lunes),
 * "dm:D-M", "d:N", "semana", "semana+1", "finde"; [claveFin] = "sig" cuando el fin pasa al día siguiente.
 */
data class Cuando(
    val clave: String?,
    val fecha: LocalDate?,
    val hora: String?,
    val claveFin: String? = null,
    val fechaFin: LocalDate? = null,
    val horaFin: String? = null,
    /** Día de la semana mencionado junto a una fecha explícita ("jueves 8 de diciembre"). */
    val diaDicho: DayOfWeek? = null,
) {
    /** true si el día de la semana dicho no coincide con la fecha (ej. el 8/12/2026 es martes, no jueves). */
    val conflicto: Boolean get() = diaDicho != null && fecha != null && fecha.dayOfWeek != diaDicho

    /** Minutos desde medianoche, o null. */
    val horaMin: Int? get() = hora?.let { aMin(it) }
    val horaFinMin: Int? get() = horaFin?.let { aMin(it) }

    private fun aMin(h: String) = h.substring(0, 2).toInt() * 60 + h.substring(3, 5).toInt()
}

/** Extrae fecha y hora (inicio y fin) de frases en español con reglas deterministas, sin IA. */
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
    private val PAL = NUMEROS.keys.joinToString("|")
    private val MES = "(" + MESES.keys.joinToString("|") + ")"
    private val DIA = "(" + DIAS.keys.joinToString("|") + ")"

    // Una hora: "8", "8:30", "8.30", "ocho", con "y media"/"y cuarto" opcional. Grupos: número, fracción.
    private val HM = "(\\d{1,2}(?:[:.]\\d{2})?|$PAL)(?: y (media|cuarto))?"
    private const val FR = "(?: de la (manana|tarde|noche|madrugada))?"
    private const val UNIDAD = "(?: ?(?:hs|horas|h))?"
    private const val ART = "(?: las| la)?"

    private val RANGO_HORAS = listOf(
        Regex("\\b(?:de|desde)$ART $HM$UNIDAD$FR (?:a|hasta)$ART $HM$UNIDAD$FR\\b"),
        Regex("\\bentre$ART $HM$UNIDAD$FR y$ART $HM$UNIDAD$FR\\b"),
    )
    private val HORA_CON_PREFIJO =
        Regex("\\b(?:a las|de las|las|a la|tipo|como a las|desde las|desde la) $HM( menos cuarto)?$UNIDAD$FR\\b")
    private val HORA_CON_FRANJA = Regex("\\b$HM( menos cuarto)?$UNIDAD de la (manana|tarde|noche|madrugada)\\b")
    private val HORA_DIGITOS = Regex("\\b(\\d{1,2})[:.](\\d{2})\\b$UNIDAD$FR")
    private val HASTA_HORA = Regex("\\bhasta$ART $HM$UNIDAD$FR\\b")

    /** Minúsculas, sin tildes, sin signos; convierte "4 p.m." en "4 de la tarde". */
    fun normalizar(s: String): String = ampm(base(s))
        .replace(Regex("[¿?¡!,;]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    // Mismo largo que la entrada (para poder recortar el texto original por posiciones).
    private fun base(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val n = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            sb.append(if (n.length == 1) n[0].lowercaseChar() else ch.lowercaseChar())
        }
        return sb.toString()
    }

    private fun ampm(s: String) = s
        .replace(Regex("(\\d)\\s?p\\.?\\s?m\\b\\.?")) { "${it.groupValues[1]} de la tarde" }
        .replace(Regex("(\\d)\\s?a\\.?\\s?m\\b\\.?")) { "${it.groupValues[1]} de la manana" }

    fun parse(texto: String, hoy: LocalDate): Cuando {
        val t = " " + normalizar(texto) + " "

        // ----- Fechas (posible rango) -----
        var clave: String? = null
        var fecha: LocalDate? = null
        var claveFin: String? = null
        var fechaFin: LocalDate? = null
        var inicioTxt: String? = null
        var finTxt: String? = null

        val rangoDosMeses = Regex(
            "\\b(?:del|desde el|entre el) (\\d{1,2}) de $MES (?:al|hasta el|y el) (\\d{1,2}) de $MES\\b"
        ).find(t)
        val rangoDm = Regex("\\b(?:del|desde el|entre el) (\\d{1,2}) (?:al|hasta el|y el) (\\d{1,2}) de $MES\\b").find(t)
        val rangoDias = Regex("\\b(?:del|desde el|entre el) $DIA (?:al|hasta el|y el) $DIA\\b").find(t)
        val hastaFecha = Regex("\\bhasta el ").find(t)
        when {
            rangoDosMeses != null -> {
                val g = rangoDosMeses.groupValues
                val d1 = g[1].toInt(); val m1 = MESES.getValue(g[2])
                val d2 = g[3].toInt(); val m2 = MESES.getValue(g[4])
                clave = "dm:$d1-$m1"; fecha = proximaFecha(hoy, d1, m1, null)
                claveFin = "dm:$d2-$m2"
                fechaFin = proximaFecha(hoy, d2, m2, null).let { f ->
                    val ini = fecha
                    if (ini != null && f != null && f.isBefore(ini)) f.plusYears(1) else f
                }
            }
            rangoDm != null -> {
                val mes = MESES.getValue(rangoDm.groupValues[3])
                val d1 = rangoDm.groupValues[1].toInt()
                val d2 = rangoDm.groupValues[2].toInt()
                clave = "dm:$d1-$mes"; fecha = proximaFecha(hoy, d1, mes, null)
                claveFin = "dm:$d2-$mes"; fechaFin = proximaFecha(hoy, d2, mes, null)
            }
            rangoDias != null -> {
                val d1 = DIAS.getValue(rangoDias.groupValues[1])
                val d2 = DIAS.getValue(rangoDias.groupValues[2])
                val ini = hoy.with(TemporalAdjusters.next(DayOfWeek.of(d1)))
                clave = "dow:$d1"; fecha = ini
                claveFin = "dow:$d2"; fechaFin = ini.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(d2)))
            }
            hastaFecha != null && fecha(" " + t.substring(hastaFecha.range.last + 1), hoy) != null -> {
                inicioTxt = t.substring(0, hastaFecha.range.first) + " "
                finTxt = " " + t.substring(hastaFecha.range.last + 1)
                fecha(inicioTxt, hoy)?.let { (c, f) -> clave = c; fecha = f }
                fecha(finTxt, hoy)?.let { (c, f) -> claveFin = c; fechaFin = f }
            }
            else -> fecha(t, hoy)?.let { (c, f) -> clave = c; fecha = f }
        }

        // ----- Horas (posible rango) -----
        var hora: Int? = null
        var horaFin: Int? = null
        var finDiaSiguiente = false
        val rango = RANGO_HORAS.firstNotNullOfOrNull { it.find(t) }
        if (finTxt != null && inicioTxt != null) {
            // "desde el lunes a las 9 hasta el viernes a las 18": cada fecha con su hora.
            hora = horaSimple(inicioTxt)
            horaFin = horaSimple(finTxt)
        } else if (rango != null) {
            val g = rango.groupValues
            // g: 1 número, 2 fracción, 3 franja, 4 número, 5 fracción, 6 franja
            val fr1 = g[3].ifEmpty { g[6] }
            val fr2 = g[6].ifEmpty { g[3] }
            val ini = hm(g[1], g[2]) ?: return Cuando(clave, fecha, null, claveFin, fechaFin, null)
            val fin = hm(g[4], g[5])
            hora = ajustar(ini.first, fr1, ini.third) * 60 + ini.second
            if (fin != null) {
                var f = ajustar(fin.first, fr2, fin.third) * 60 + fin.second
                if (f <= hora) {
                    val crudo = fin.first * 60 + fin.second
                    when {
                        fin.first < 12 && crudo + 720 > hora && crudo + 720 < 1440 -> f = crudo + 720
                        else -> { f = crudo; finDiaSiguiente = true }
                    }
                }
                horaFin = f
            }
        } else {
            hora = horaSimple(t)
            HASTA_HORA.find(t)?.let { m ->
                val fin = hm(m.groupValues[1], m.groupValues[2]) ?: return@let
                var f = ajustar(fin.first, m.groupValues[3], fin.third) * 60 + fin.second
                if (hora != null && f <= hora) {
                    if (fin.first < 12 && fin.first * 60 + fin.second + 720 > hora) f = (fin.first + 12) * 60 + fin.second
                    else finDiaSiguiente = true
                }
                horaFin = f
            }
        }

        // El fin con solo hora es el mismo día del inicio (o el siguiente si cruza la medianoche).
        if (horaFin != null && fechaFin == null) {
            if (finDiaSiguiente) {
                claveFin = "sig"
                fechaFin = (fecha ?: hoy).plusDays(1)
            } else {
                fechaFin = fecha
            }
        }
        // Día de la semana dicho junto a una fecha explícita, para avisar si no coinciden.
        val diaDicho = if (clave?.startsWith("dm:") == true || clave?.startsWith("d:") == true) {
            Regex("\\b$DIA\\b").find(t)?.let { DayOfWeek.of(DIAS.getValue(it.groupValues[1])) }
        } else null
        return Cuando(clave, fecha, hora?.let(::fmt), claveFin, fechaFin, horaFin?.let(::fmt), diaDicho)
    }

    /** (hora, minutos, traíaMinutosExplícitos) */
    private fun hm(numero: String, fraccion: String): Triple<Int, Int, Boolean>? {
        val partes = numero.split(':', '.')
        val h = partes[0].toIntOrNull() ?: NUMEROS[partes[0]] ?: return null
        var min = partes.getOrNull(1)?.toIntOrNull() ?: 0
        if (fraccion == "media") min = 30
        if (fraccion == "cuarto") min = 15
        if (h !in 0..24 || min !in 0..59) return null
        return Triple(h % 24, min, partes.size > 1)
    }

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
        // "el martes", "este viernes", "el jueves que viene", "el viernes 12"
        Regex("\\b$DIA\\b(?: (\\d{1,2})\\b(?! ?(?:hs|horas|h)\\b))?").find(t)?.let { m ->
            val dow = DIAS.getValue(m.groupValues[1])
            val dia = m.groupValues[2].toIntOrNull()
            if (dia != null && dia in 1..31) return "d:$dia" to proximoDiaDelMes(hoy, dia)
            return "dow:$dow" to hoy.with(TemporalAdjusters.next(DayOfWeek.of(dow)))
        }
        // "el 20", "antes del 15" (día del mes, si no es una hora)
        Regex("\\b(?:el|del) (\\d{1,2})\\b(?! de )(?! ?(?:hs|horas|h)\\b)").find(t)?.let { m ->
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

    /** Hora única en minutos desde medianoche, o null. */
    private fun horaSimple(t: String): Int? {
        if (t.contains(" mediodia ")) return 12 * 60
        if (t.contains(" medianoche ")) return 0

        HORA_DIGITOS.find(t)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (h in 0..23 && min in 0..59) return ajustar(h, m.groupValues[3], true) * 60 + min
        }
        // grupos: 1 número, 2 fracción, 3 "menos cuarto", 4 franja
        val m = HORA_CON_PREFIJO.find(t) ?: HORA_CON_FRANJA.find(t) ?: return null
        val x = hm(m.groupValues[1], m.groupValues[2]) ?: return null
        var h = x.first
        var min = x.second
        if (m.groupValues[3].isNotEmpty()) { h = (h + 23) % 24; min = 45 }
        return ajustar(h, m.groupValues[4], x.third) * 60 + min
    }

    /** Pasa a 24 h según la franja; sin franja ni minutos, de 1 a 7 se asume de la tarde. */
    private fun ajustar(h: Int, franja: String, tieneMinutos: Boolean): Int = when {
        h > 12 -> h
        franja == "tarde" -> if (h < 12) h + 12 else h
        franja == "noche" -> when (h) { 12 -> 0; in 6..11 -> h + 12; else -> h }
        franja == "manana" || franja == "madrugada" -> if (h == 12) 0 else h
        tieneMinutos -> h
        h in 1..7 -> h + 12
        else -> h
    }

    private fun fmt(minutos: Int) = String.format(java.util.Locale.US, "%02d:%02d", minutos / 60 % 24, minutos % 60)

    // ---------------- Limpieza del texto que devuelve la IA ----------------

    private val QUITAR = listOf(
        RANGO_HORAS[0], RANGO_HORAS[1], HASTA_HORA,
        Regex("\\b(?:a las|de las|las|a la|tipo|como a las|desde las|desde la) $HM( menos cuarto)?$UNIDAD$FR\\b"),
        HORA_CON_FRANJA,
        Regex("\\b(?:a las |a la )?(\\d{1,2})[:.](\\d{2})\\b$UNIDAD$FR"),
        Regex("\\b(?:(?:del|desde el) )?\\d{1,2} (?:al|hasta el) \\d{1,2} de $MES\\b"),
        Regex("\\b(?:(?:del|desde el) )?$DIA (?:al|hasta el) $DIA\\b"),
        Regex("\\b(?:(?:para|desde|hasta) )?(?:el |del |este |esta )?(?:proximo )?$DIA(?: que viene| proximo)?(?: \\d{1,2}(?! ?(?:hs|horas|h)\\b))?(?: de $MES)?\\b"),
        Regex("\\b(?:(?:para|desde|hasta) )?(?:el |del )?\\d{1,2} de $MES(?: de \\d{4})?\\b"),
        Regex("\\b(?:para |de )?(?:pasado )?(?<!la )manana\\b"),
        Regex("\\b(?:para )?(?:hoy|esta noche|esta tarde|esta manana)\\b"),
        Regex("\\b(?:para |este |el )?fin de semana\\b|\\b(?:la )?(?:semana que viene|proxima semana)\\b"),
        Regex("\\b(?:a la |al )?(?:mediodia|medianoche)\\b"),
    )

    /** Quita del texto las fechas/horas (y el lugar, si se indica). Conserva tildes y mayúsculas del original. */
    fun limpiarTexto(texto: String, lugar: String?): String {
        // "4 p.m." pasa a "4 de la tarde" para que lo quiten las reglas de hora.
        var s = texto
            .replace(Regex("(\\d)\\s?[pP]\\.?\\s?[mM]\\b\\.?")) { "${it.groupValues[1]} de la tarde" }
            .replace(Regex("(\\d)\\s?[aA]\\.?\\s?[mM]\\b\\.?")) { "${it.groupValues[1]} de la mañana" }
        for (re in QUITAR) {
            val n = base(s)
            s = re.findAll(n).toList().asReversed().fold(s) { acc, m -> acc.removeRange(m.range) }
        }
        if (!lugar.isNullOrBlank()) {
            val n = base(s)
            val l = Regex.escape(base(lugar.trim()))
            Regex("\\b(?:en |a )?(?:el |la |los |las |lo de )?$l\\b").find(n)?.let { s = s.removeRange(it.range) }
        }
        s = s.replace(Regex("\\s+"), " ").trim()
        // Preposiciones que quedan colgando en los extremos.
        val colgantes = Regex("^(?:el|la|a|para|de|del|desde|hasta|en|y)\\s+|\\s+(?:el|la|a|para|de|del|desde|hasta|en|y|es|son|que)$", RegexOption.IGNORE_CASE)
        repeat(3) { s = s.replace(colgantes, "").trim() }
        return s.ifEmpty { texto.trim() }
    }
}
