package ar.lorenzo.agenda.texto

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Qué mostrar para una consulta en lenguaje natural. */
data class Consulta(
    val desde: LocalDate,
    val hasta: LocalDate,
    val eventos: Boolean,
    val tareas: Boolean,
    val notas: Boolean,
    /** true si la persona no nombró ningún día (se muestran los próximos eventos y todas las pendientes). */
    val sinFecha: Boolean,
    val titulo: String,
)

object Consultas {
    private val NOTAS = Regex("\\b(nota|notas|anote|anotado|anotaciones|apunte|apuntes)\\b")
    private val TAREAS = Regex("\\b(tarea|tareas|pendiente|pendientes|hacer|quedo|queda)\\b")
    private val EVENTOS = Regex(
        "\\b(evento|eventos|reunion|reuniones|turno|turnos|cita|citas|cumple|cumpleanos|agenda|agendado|planes|" +
            "compromiso|compromisos|ocupado|libre)\\b"
    )

    fun resolver(texto: String, c: Cuando, hoy: LocalDate): Consulta {
        val t = DateParser.normalizar(texto)
        val pideNotas = NOTAS.containsMatchIn(t)
        val pideTareas = TAREAS.containsMatchIn(t)
        val pideEventos = EVENTOS.containsMatchIn(t)
        val ninguno = !pideNotas && !pideTareas && !pideEventos

        val (desde, hasta, titulo) = when {
            c.clave == "semana" -> {
                val lunes = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                Triple(hoy, lunes.plusDays(6), "Esta semana")
            }
            c.clave == "semana+1" -> {
                val lunes = hoy.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                Triple(lunes, lunes.plusDays(6), "La semana que viene")
            }
            c.clave == "finde" && c.fecha != null -> Triple(c.fecha, c.fecha.plusDays(1), "El fin de semana")
            c.fecha != null -> Triple(c.fecha, c.fechaFin ?: c.fecha, null)
            else -> Triple(hoy, hoy.plusDays(30), "Próximos 30 días")
        }
        return Consulta(
            desde = desde,
            hasta = hasta,
            eventos = ninguno || pideEventos,
            tareas = ninguno || pideTareas,
            notas = pideNotas || (ninguno && c.fecha != null && !c.fecha.isAfter(hoy)),
            sinFecha = c.fecha == null && c.clave == null,
            titulo = titulo ?: Formato.rango(desde, hasta, hoy),
        )
    }
}

/** Formatos de fecha y hora en castellano. */
object Formato {
    private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

    fun dia(d: LocalDate, hoy: LocalDate = LocalDate.now()): String = when (d) {
        hoy -> "Hoy"
        hoy.plusDays(1) -> "Mañana"
        hoy.minusDays(1) -> "Ayer"
        else -> {
            val base = "${DIAS[d.dayOfWeek.value - 1].replaceFirstChar { it.uppercase() }} ${d.dayOfMonth} ${MESES[d.monthValue - 1]}"
            if (d.year != hoy.year) "$base ${d.year}" else base
        }
    }

    fun diaLargo(d: LocalDate, hoy: LocalDate = LocalDate.now()): String {
        val nombre = "${DIAS[d.dayOfWeek.value - 1]} ${d.dayOfMonth} de ${mesLargo(d.monthValue)}"
        return when (d) {
            hoy -> "Hoy, $nombre"
            hoy.plusDays(1) -> "Mañana, $nombre"
            hoy.minusDays(1) -> "Ayer, $nombre"
            else -> nombre.replaceFirstChar { it.uppercase() }
        }
    }

    fun nombreDia(d: DayOfWeek) = DIAS[d.value - 1]

    fun rango(desde: LocalDate, hasta: LocalDate, hoy: LocalDate) =
        if (desde == hasta) dia(desde, hoy) else "${dia(desde, hoy)} al ${dia(hasta, hoy)}"

    /**
     * Texto editable que DateParser vuelve a leer igual: "1/12/2026 de 10:00 a 11:00",
     * "desde el 3/12/2026 hasta el 5/12/2026", "1/12/2026 10:00".
     */
    fun cuandoTexto(dia: LocalDate?, horaMin: Int?, diaFin: LocalDate?, horaFinMin: Int?): String {
        fun f(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year}"
        if (dia == null) return horaMin?.let { "a las ${hora(it)}" } ?: ""
        val variosDias = diaFin != null && diaFin != dia && !(horaFinMin != null && horaMin != null &&
            diaFin == dia.plusDays(1) && horaFinMin < horaMin)
        return when {
            variosDias -> "desde el ${f(dia)}${horaMin?.let { " " + hora(it) } ?: ""} hasta el ${f(diaFin!!)}" +
                (horaFinMin?.let { " " + hora(it) } ?: "")
            horaMin != null && horaFinMin != null -> "${f(dia)} de ${hora(horaMin)} a ${hora(horaFinMin)}"
            horaMin != null -> "${f(dia)} ${hora(horaMin)}"
            else -> f(dia)
        }
    }

    fun hora(min: Int?) = min?.let { String.format(java.util.Locale.US, "%02d:%02d", it / 60, it % 60) }

    private fun mesLargo(m: Int) = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre",
        "noviembre", "diciembre",
    )[m - 1]
}
