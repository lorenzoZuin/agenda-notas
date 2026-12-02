package ar.lorenzo.agenda.cal

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Inicio y fin de un evento tal como los pide el calendario de Android (milisegundos UTC).
 * Kotlin puro, sin Android: se testea en JVM.
 */
data class Horario(val inicioMs: Long, val finMs: Long, val todoElDia: Boolean, val zona: String) {
    companion object {
        /** Duración cuando el evento tiene hora de inicio pero no de fin. */
        const val DURACION_POR_DEFECTO_MIN = 60L

        /**
         * - Sin hora de inicio: evento de todo el día (de [dia] a [diaFin], inclusive). El calendario
         *   exige que los de todo el día vayan en UTC, de medianoche a medianoche.
         * - Con hora de fin: fin en [diaFin] (o el mismo día). Si quedara antes del inicio, es al día siguiente.
         * - Con día de fin pero sin hora de fin: termina al final de ese día.
         * - Sin fin: dura una hora.
         */
        fun de(dia: Long, horaMin: Int?, diaFin: Long?, horaFinMin: Int?, zona: ZoneId): Horario {
            val desde = LocalDate.ofEpochDay(dia)
            val hasta = diaFin?.let { LocalDate.ofEpochDay(it) }?.takeIf { !it.isBefore(desde) } ?: desde
            if (horaMin == null) {
                return Horario(
                    inicioMs = desde.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                    finMs = hasta.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                    todoElDia = true,
                    zona = "UTC",
                )
            }
            val inicio = desde.atTime(hora(horaMin)).atZone(zona)
            var fin = when {
                horaFinMin != null -> hasta.atTime(hora(horaFinMin)).atZone(zona)
                diaFin != null && hasta.isAfter(desde) -> hasta.plusDays(1).atStartOfDay(zona)
                else -> inicio.plusMinutes(DURACION_POR_DEFECTO_MIN)
            }
            while (!fin.isAfter(inicio)) fin = fin.plusDays(1)
            return Horario(inicio.toInstant().toEpochMilli(), fin.toInstant().toEpochMilli(), false, zona.id)
        }

        private fun hora(min: Int): LocalTime = LocalTime.of((min / 60).coerceIn(0, 23), min % 60)
    }
}
