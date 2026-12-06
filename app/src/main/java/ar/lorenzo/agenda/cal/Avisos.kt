package ar.lorenzo.agenda.cal

import java.time.ZoneId

/** Un recordatorio de un evento con hora: cuándo avisar y cuándo empieza (milisegundos). */
data class Aviso(val eventoId: Long, val avisoMs: Long, val inicioMs: Long)

/**
 * Cálculo de los recordatorios por evento. Kotlin puro, sin Android: se testea en JVM.
 *
 * Se programa una sola alarma, la del próximo aviso. Cuando suena se muestran todos los avisos
 * que vencieron desde esa hora (por si hay varios eventos a la misma hora o la alarma llegó tarde)
 * y se programa la siguiente.
 */
object Avisos {
    /** Opciones de Ajustes, en minutos. 0 = sin recordatorios. */
    val OPCIONES = listOf(0, 10, 30, 60)
    const val POR_DEFECTO = 30

    /** Margen para no mostrar el aviso de un evento que ya empezó hace rato (la alarma llegó muy tarde). */
    private const val TOLERANCIA_MS = 5 * 60_000L

    /** Aviso de un evento, o null si no tiene hora (los de todo el día no avisan) o están apagados. */
    fun de(eventoId: Long, dia: Long, horaMin: Int?, anticipacionMin: Int, zona: ZoneId): Aviso? {
        if (horaMin == null || anticipacionMin <= 0) return null
        val inicio = Horario.de(dia, horaMin, null, null, zona).inicioMs
        return Aviso(eventoId, inicio - anticipacionMin * 60_000L, inicio)
    }

    /** Hora del próximo aviso posterior a [ahoraMs], o null si no queda ninguno. */
    fun proximo(avisos: List<Aviso>, ahoraMs: Long): Long? =
        avisos.filter { it.avisoMs > ahoraMs }.minOfOrNull { it.avisoMs }

    /**
     * Avisos a mostrar cuando suena la alarma programada para [desdeMs]: los que vencen entre esa
     * hora y ahora (con 30 s de margen), salvo los de eventos que empezaron hace más de 5 minutos.
     */
    fun aMostrar(avisos: List<Aviso>, desdeMs: Long, ahoraMs: Long): List<Aviso> =
        avisos.filter { it.avisoMs in desdeMs..(ahoraMs + 30_000L) && it.inicioMs > ahoraMs - TOLERANCIA_MS }
            .sortedBy { it.inicioMs }

    /** "En 30 min", "En 1 hora", "En 1 h 15 min", "Ahora". Se calcula con lo que falta de verdad. */
    fun cuantoFalta(inicioMs: Long, ahoraMs: Long): String {
        val min = Math.round((inicioMs - ahoraMs) / 60_000.0).toInt()
        return when {
            min <= 0 -> "Ahora"
            min < 60 -> "En $min min"
            min % 60 == 0 -> if (min == 60) "En 1 hora" else "En ${min / 60} horas"
            else -> "En ${min / 60} h ${min % 60} min"
        }
    }

    /** Etiqueta de la opción en Ajustes. */
    fun etiqueta(min: Int): String = when {
        min <= 0 -> "No"
        min < 60 -> "$min min"
        min == 60 -> "1 hora"
        else -> "${min / 60} horas"
    }
}
