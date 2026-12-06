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
import androidx.core.content.ContextCompat
import ar.lorenzo.agenda.AgendaApp
import ar.lorenzo.agenda.R
import ar.lorenzo.agenda.app
import ar.lorenzo.agenda.cal.Aviso
import ar.lorenzo.agenda.cal.Avisos
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Recordatorios por evento: una notificación un rato antes de cada evento con hora
 * (la anticipación se elige en Ajustes). Usa las mismas alarmas exactas que [Resumenes],
 * pero con una sola alarma a la vez: la del próximo aviso.
 *
 * Se reprograma cada vez que cambian los eventos (desde [AgendaApp]), al cambiar el ajuste,
 * después de cada aviso, al reiniciar el celular y al cambiar la hora o la zona horaria.
 */
object Recordatorios {
    private const val ACCION = "ar.lorenzo.agenda.RECORDATORIO"
    private const val EXTRA_DESDE = "desde"
    private const val CODIGO_ALARMA = 12

    /** Cuántos días hacia adelante se miran (alcanza con que haya uno: después se reprograma). */
    private const val HORIZONTE_DIAS = 400L

    /** Avisos de los eventos con hora que empiezan de hoy en adelante, con su evento. */
    private suspend fun avisos(context: Context): Pair<List<Aviso>, Map<Long, Evento>> {
        val anticipacion = context.app.ajustes.anticipacionAviso
        if (anticipacion <= 0) return emptyList<Aviso>() to emptyMap()
        val hoy = LocalDate.now().toEpochDay()
        val eventos = context.app.repo.eventos.enRango(hoy, hoy + HORIZONTE_DIAS).filter { it.dia >= hoy }
        val zona = ZoneId.systemDefault()
        val avisos = eventos.mapNotNull { Avisos.de(it.id, it.dia, it.horaMin, anticipacion, zona) }
        return avisos to eventos.associateBy { it.id }
    }

    suspend fun programar(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pendiente(context, 0L)
        am.cancel(pi)
        val cuando = Avisos.proximo(avisos(context).first, System.currentTimeMillis()) ?: return
        val conHora = pendiente(context, cuando)
        if (am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, conHora)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, conHora)
        }
    }

    /** Mismo request code y acción siempre: así la alarma nueva reemplaza a la anterior. */
    private fun pendiente(context: Context, desde: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        CODIGO_ALARMA,
        Intent(context, RecordatorioReceiver::class.java).setAction(ACCION).putExtra(EXTRA_DESDE, desde),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Muestra los avisos que vencieron desde [desde]. */
    suspend fun avisar(context: Context, desde: Long) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val (avisos, eventos) = avisos(context)
        val ahora = System.currentTimeMillis()
        val nm = context.getSystemService(NotificationManager::class.java)
        for (a in Avisos.aMostrar(avisos, desde, ahora)) {
            val e = eventos[a.eventoId] ?: continue
            nm.notify(ID_BASE + (e.id % 100_000).toInt(), notificacion(context, e, a, ahora))
        }
    }

    private fun notificacion(context: Context, e: Evento, a: Aviso, ahora: Long): Notification {
        val hora = if (e.horaFinMin != null && (e.diaFin == null || e.diaFin == e.dia)) {
            "de ${Formato.hora(e.horaMin)} a ${Formato.hora(e.horaFinMin)}"
        } else {
            "a las ${Formato.hora(e.horaMin)}"
        }
        val texto = "${Avisos.cuantoFalta(a.inicioMs, ahora)}, $hora" + (e.lugar?.let { ", en $it" } ?: "")
        val abrir = PendingIntent.getActivity(
            context, ID_BASE + (e.id % 100_000).toInt(),
            Intent(context, MainActivity::class.java).setAction("ver.evento.${e.id}").putExtra(Resumenes.EXTRA_DIA, e.dia)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(context, AgendaApp.CANAL_RECORDATORIO)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(Color.parseColor("#C2421F"))
            .setContentTitle(e.titulo)
            .setContentText(texto)
            .setCategory(Notification.CATEGORY_EVENT)
            .setWhen(a.inicioMs)
            .setShowWhen(true)
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
    }

    /** Ids de notificación de los recordatorios (los resúmenes usan 100 y 101). */
    private const val ID_BASE = 1000

    fun desdeDe(intent: Intent): Long = intent.getLongExtra(EXTRA_DESDE, 0L)
}

/** Recibe la alarma del próximo recordatorio: avisa y programa el siguiente. */
class RecordatorioReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val desde = Recordatorios.desdeDe(intent)
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (desde > 0) Recordatorios.avisar(context.applicationContext, desde)
            } finally {
                Recordatorios.programar(context.applicationContext)
                pendiente.finish()
            }
        }
    }
}
