package ar.lorenzo.agenda

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import ar.lorenzo.agenda.data.AgendaDb
import ar.lorenzo.agenda.data.Repositorio
import ar.lorenzo.agenda.ia.Motor
import ar.lorenzo.agenda.proc.Procesador

/** Preferencias simples de la app. */
class Ajustes(context: Context) {
    private val p = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** 2 hilos fue lo más rápido en el Moto G72 (2 núcleos grandes). */
    var hilos: Int
        get() = p.getInt("hilos", 2)
        set(v) = p.edit().putInt("hilos", v).apply()

    var modeloId: String
        get() = p.getString("modelo", "qwen35-2b")!!
        set(v) = p.edit().putString("modelo", v).apply()

    /** es-AR no tiene paquete offline; es-US anduvo bien en las pruebas. */
    var idiomaVoz: String
        get() = p.getString("idioma", "es-US")!!
        set(v) = p.edit().putString("idioma", v).apply()

    var vozOffline: Boolean
        get() = p.getBoolean("vozOffline", true)
        set(v) = p.edit().putBoolean("vozOffline", v).apply()
}

/** Contenedor de dependencias de toda la app. */
class AgendaApp : Application() {
    lateinit var ajustes: Ajustes
        private set
    lateinit var repo: Repositorio
        private set
    lateinit var motor: Motor
        private set
    lateinit var procesador: Procesador
        private set

    override fun onCreate() {
        super.onCreate()
        ajustes = Ajustes(this)
        repo = Repositorio(AgendaDb.crear(this))
        motor = Motor(this, ajustes)
        procesador = Procesador(repo, motor)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CANAL_PROCESO, "Procesando capturas", NotificationManager.IMPORTANCE_LOW)
        )
    }

    companion object {
        const val CANAL_PROCESO = "proceso"
    }
}

val Context.app: AgendaApp get() = applicationContext as AgendaApp
