package ar.lorenzo.agenda.proc

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.content.ContextCompat
import ar.lorenzo.agenda.AgendaApp
import ar.lorenzo.agenda.R
import ar.lorenzo.agenda.app
import ar.lorenzo.agenda.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Procesa la cola de capturas en primer plano (con notificación), para que Android no frene
 * a la IA cuando la pantalla se apaga o la app pasa a segundo plano.
 */
class ProcesadorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var trabajo: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @Volatile private var ultimoStart = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ultimoStart = startId
        startForeground(NOTIF_ID, notificacion(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (trabajo?.isActive != true) {
            trabajo = scope.launch {
                val app = applicationContext.app
                while (true) {
                    val pendientes = app.repo.capturas.porProcesar()
                    if (pendientes.isNotEmpty()) {
                        for (c in pendientes) app.procesador.procesar(c)
                        continue
                    }
                    // Solo se detiene si no llegó otra captura (otro startId) mientras tanto.
                    if (stopSelfResult(ultimoStart)) break
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun notificacion(): Notification {
        val abrir = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, AgendaApp.CANAL_PROCESO)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Procesando…")
            .setContentText("Interpretando lo que dictaste")
            .setContentIntent(abrir)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_ID = 1

        fun iniciar(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ProcesadorService::class.java))
        }
    }
}
