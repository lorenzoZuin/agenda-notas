package ar.lorenzo.agenda.proc

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import androidx.core.content.ContextCompat
import ar.lorenzo.agenda.AgendaApp
import ar.lorenzo.agenda.R
import ar.lorenzo.agenda.app
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.data.Tarea
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Resúmenes diarios: a la mañana, lo que tenés hoy; a la noche, lo que tenés mañana.
 * Se programan con alarmas exactas y se reprograman después de cada aviso, al reiniciar el
 * celular y al cambiar la hora o la zona horaria.
 */
object Resumenes {
    const val MANANA = "manana"
    const val NOCHE = "noche"
    val TIPOS = listOf(MANANA, NOCHE)

    private const val ACCION = "ar.lorenzo.agenda.RESUMEN"
    private const val EXTRA_TIPO = "tipo"
    const val EXTRA_DIA = "dia"

    fun programar(context: Context) {
        val ajustes = context.app.ajustes
        val am = context.getSystemService(AlarmManager::class.java)
        for (tipo in TIPOS) {
            val pi = pendiente(context, tipo)
            am.cancel(pi)
            if (!ajustes.resumenActivo(tipo)) continue
            val cuando = proximaVez(ajustes.horaResumen(tipo))
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, pi)
            } else {
                // Sin permiso de alarma exacta: llega con unos minutos de margen.
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, pi)
            }
        }
    }

    /** Próxima ocurrencia de esa hora (hoy si todavía no pasó, si no mañana), en milisegundos. */
    private fun proximaVez(minutos: Int): Long {
        val zona = ZoneId.systemDefault()
        val ahora = LocalDateTime.now(zona)
        var t = ahora.toLocalDate().atTime(minutos / 60, minutos % 60)
        if (!t.isAfter(ahora.plusSeconds(30))) t = t.plusDays(1)
        return t.atZone(zona).toInstant().toEpochMilli()
    }

    private fun pendiente(context: Context, tipo: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        if (tipo == MANANA) 10 else 11,
        Intent(context, ResumenReceiver::class.java).setAction("$ACCION.$tipo").putExtra(EXTRA_TIPO, tipo),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Arma y muestra el resumen ya mismo (lo usan la alarma y el botón "Probar" de Ajustes). */
    suspend fun mostrar(context: Context, tipo: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val repo = context.app.repo
        val hoy = LocalDate.now()
        val dia = if (tipo == MANANA) hoy else hoy.plusDays(1)
        val d = dia.toEpochDay()
        val eventos = repo.eventos.enRango(d, d)
        val pendientes = repo.tareas.pendientesLista()
        val tareas = pendientes.filter { t -> t.dia != null && (t.dia == d || (tipo == MANANA && t.dia < d)) }
        val sinFecha = if (tipo == MANANA) pendientes.count { it.dia == null } else 0
        val (titulo, lineas) = armar(tipo, dia, eventos, tareas, sinFecha)

        val abrir = PendingIntent.getActivity(
            context, if (tipo == MANANA) 20 else 21,
            Intent(context, MainActivity::class.java).setAction("ver.$tipo").putExtra(EXTRA_DIA, d)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val estilo = Notification.InboxStyle().setBigContentTitle(titulo)
        lineas.forEach { estilo.addLine(it) }
        val n = Notification.Builder(context, AgendaApp.CANAL_RESUMEN)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(Color.parseColor("#C2421F"))
            .setContentTitle(titulo)
            .setContentText(lineas.firstOrNull() ?: "")
            .setStyle(if (lineas.size > 1) estilo else null)
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(if (tipo == MANANA) 100 else 101, n)
    }

    /** Título y líneas del resumen. Público para poder probarlo sin Android. */
    fun armar(tipo: String, dia: LocalDate, eventos: List<Evento>, tareas: List<Tarea>, sinFecha: Int): Pair<String, List<String>> {
        val cuando = if (tipo == MANANA) "Hoy" else "Mañana"
        if (eventos.isEmpty() && tareas.isEmpty()) {
            val extra = if (sinFecha > 0) listOf("Tenés ${plural(sinFecha, "tarea", "tareas")} sin fecha.") else emptyList()
            return "$cuando no tenés nada agendado" to extra.ifEmpty { listOf("Día libre.") }
        }
        val partes = listOfNotNull(
            eventos.size.takeIf { it > 0 }?.let { plural(it, "evento", "eventos") },
            tareas.size.takeIf { it > 0 }?.let { plural(it, "tarea", "tareas") },
        )
        val titulo = "$cuando: ${partes.joinToString(" y ")}"
        val lineas = mutableListOf<String>()
        eventos.sortedWith(compareBy({ it.dia >= dia.toEpochDay() }, { it.horaMin == null }, { it.horaMin })).forEach { e ->
            val hora = when {
                e.dia < dia.toEpochDay() -> "Sigue"
                e.horaMin != null && e.horaFinMin != null && (e.diaFin == null || e.diaFin == e.dia) ->
                    "${Formato.hora(e.horaMin)} a ${Formato.hora(e.horaFinMin)}"
                e.horaMin != null -> Formato.hora(e.horaMin)!!
                else -> "Todo el día"
            }
            lineas += "$hora  ${e.titulo}" + (e.lugar?.let { ", en $it" } ?: "")
        }
        tareas.forEach { t ->
            val vencida = t.dia != null && t.dia < dia.toEpochDay()
            lineas += (if (vencida) "Vencida: " else "Tarea: ") + t.texto
        }
        if (sinFecha > 0) lineas += "Además, ${plural(sinFecha, "tarea", "tareas")} sin fecha"
        val max = 7
        return titulo to if (lineas.size > max) lineas.take(max - 1) + "y ${lineas.size - (max - 1)} más" else lineas
    }

    private fun plural(n: Int, uno: String, varios: String) = "$n ${if (n == 1) uno else varios}"

    fun tipoDe(intent: Intent): String? = intent.getStringExtra(EXTRA_TIPO)
}

/** Recibe las alarmas de los resúmenes y los eventos que obligan a reprogramarlas. */
class ResumenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val tipo = Resumenes.tipoDe(intent)
        if (tipo == null) {
            // Reinicio, cambio de hora o actualización de la app.
            Resumenes.programar(context)
            val pendiente = goAsync()
            CoroutineScope(Dispatchers.Default).launch {
                try {
                    runCatching { Recordatorios.programar(context.applicationContext) }
                } finally {
                    pendiente.finish()
                }
            }
            return
        }
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Resumenes.mostrar(context.applicationContext, tipo)
                runCatching { ar.lorenzo.agenda.widget.PendientesWidget.actualizar(context.applicationContext) }
            } finally {
                Resumenes.programar(context.applicationContext)
                pendiente.finish()
            }
        }
    }
}
