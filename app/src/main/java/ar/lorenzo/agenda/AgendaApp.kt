package ar.lorenzo.agenda

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import ar.lorenzo.agenda.cal.Avisos
import ar.lorenzo.agenda.cal.Calendario
import ar.lorenzo.agenda.data.AgendaDb
import ar.lorenzo.agenda.data.Repositorio
import ar.lorenzo.agenda.ia.Motor
import ar.lorenzo.agenda.proc.Procesador
import ar.lorenzo.agenda.proc.Recordatorios
import ar.lorenzo.agenda.proc.Resumenes
import ar.lorenzo.agenda.srv.Evangelios
import ar.lorenzo.agenda.srv.Servidor
import ar.lorenzo.agenda.texto.Persona
import ar.lorenzo.agenda.texto.Personas
import ar.lorenzo.agenda.widget.CapturaWidget
import ar.lorenzo.agenda.widget.PendientesWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Preferencias simples de la app. */
class Ajustes(context: Context) {
    private val p = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** 2 hilos fue lo más rápido en el Moto G72 (2 núcleos grandes); en otros celulares se puede cambiar. */
    var hilos: Int
        get() = p.getInt("hilos", 2)
        set(v) = p.edit().putInt("hilos", v).apply()

    /** es-AR no tiene paquete offline; es-US anduvo bien en las pruebas. */
    var idiomaVoz: String
        get() = p.getString("idioma", "es-US")!!
        set(v) = p.edit().putString("idioma", v).apply()

    var vozOffline: Boolean
        get() = p.getBoolean("vozOffline", true)
        set(v) = p.edit().putBoolean("vozOffline", v).apply()

    /** "claro", "oscuro" o "sistema". */
    var tema: String
        get() = p.getString("tema", "sistema")!!
        set(v) = p.edit().putString("tema", v).apply()

    /** Vista de la pestaña Agenda: "lista", "semana" o "mes". */
    var vistaAgenda: String
        get() = p.getString("vistaAgenda", "lista")!!
        set(v) = p.edit().putString("vistaAgenda", v).apply()

    /** Calendario del teléfono donde se copian los eventos; -1 = no sincronizar. */
    var calendarioId: Long
        get() = p.getLong("calendario", -1L)
        set(v) = p.edit().putLong("calendario", v).apply()

    // Resúmenes diarios: activado y hora (minutos desde medianoche).
    fun resumenActivo(tipo: String): Boolean = p.getBoolean("resumen_$tipo", true)
    fun ponerResumenActivo(tipo: String, v: Boolean) = p.edit().putBoolean("resumen_$tipo", v).apply()
    fun horaResumen(tipo: String): Int = p.getInt("hora_$tipo", if (tipo == "manana") 8 * 60 else 20 * 60)
    fun ponerHoraResumen(tipo: String, min: Int) = p.edit().putInt("hora_$tipo", min).apply()

    /** Personas cuyos eventos van con su color (ver [Personas]). */
    var personas: List<Persona>
        get() = Personas.leer(p.getString("personas", null))
        set(v) = p.edit().putString("personas", Personas.serializar(v)).apply()

    /** Id para la próxima persona (nunca se reusa, así un evento viejo no queda de otra). */
    fun nuevoIdPersona(): Long {
        val id = p.getLong("proximaPersona", 1L)
        p.edit().putLong("proximaPersona", id + 1).apply()
        return id
    }

    /** Dirección del servidor casero ("192.168.0.24:8077"); vacía = sin promos ni noticias. */
    var servidorUrl: String
        get() = p.getString("servidorUrl", "")!!
        set(v) = p.edit().putString("servidorUrl", v.trim()).apply()

    /** El API_TOKEN del .env del servidor. */
    var servidorToken: String
        get() = p.getString("servidorToken", "")!!
        set(v) = p.edit().putString("servidorToken", v.trim()).apply()

    /** Marcas de promos a mostrar, separadas por coma ("ypf,shell"); vacío = todas. */
    var marcasPromos: String
        get() = p.getString("marcasPromos", "")!!
        set(v) = p.edit().putString("marcasPromos", v.trim()).apply()

    /** Minutos de anticipación del recordatorio de cada evento con hora; 0 = sin recordatorios. */
    var anticipacionAviso: Int
        get() = p.getInt("anticipacionAviso", Avisos.POR_DEFECTO)
        set(v) = p.edit().putInt("anticipacionAviso", v).apply()
}

/** Contenedor de dependencias de toda la app. */
class AgendaApp : Application() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var ajustes: Ajustes
        private set
    lateinit var repo: Repositorio
        private set
    lateinit var motor: Motor
        private set
    lateinit var procesador: Procesador
        private set
    lateinit var calendario: Calendario
        private set
    /** Servidor casero: promos y noticias del día. */
    lateinit var servidor: Servidor
        private set
    /** Evangelio del día, de Vatican News. */
    lateinit var evangelios: Evangelios
        private set

    override fun onCreate() {
        super.onCreate()
        ajustes = Ajustes(this)
        repo = Repositorio(AgendaDb.crear(this))
        calendario = Calendario(this, ajustes)
        repo.espejo = calendario
        motor = Motor(this, ajustes)
        procesador = Procesador(repo, motor) { ajustes.personas }
        servidor = Servidor(this, ajustes)
        evangelios = Evangelios(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CANAL_PROCESO, "Procesando capturas", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CANAL_RESUMEN, "Resumen del día", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A la mañana, lo que tenés hoy; a la noche, lo que tenés mañana"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CANAL_RECORDATORIO, "Recordatorios de eventos", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Un aviso un rato antes de cada evento con hora"
            }
        )
        Resumenes.programar(this)
        // Las tareas ya no tienen fecha: las viejas pasan la suya al texto (una sola vez).
        ambito.launch { runCatching { repo.quitarFechasDeTareas() } }
        // Notas estilo Keep: crea la General y le pasa las notas de antes, que eran de un día (una sola vez).
        ambito.launch { runCatching { repo.prepararNotas() } }
        actualizarWidgetsAlCambiar()
        reprogramarRecordatoriosAlCambiar()
    }

    /**
     * Reprograma el próximo recordatorio cada vez que se crea, edita o borra un evento.
     * Room emite también al arrancar, así que esto cubre el inicio de la app.
     */
    @OptIn(FlowPreview::class)
    private fun reprogramarRecordatoriosAlCambiar() {
        repo.eventos.proximos(LocalDate.now().minusDays(1).toEpochDay())
            .debounce(400)
            .onEach { runCatching { Recordatorios.programar(this) } }
            .launchIn(ambito)
    }

    /** Redibuja el widget del día cada vez que cambian las tareas, los eventos o la nota General. */
    @OptIn(FlowPreview::class)
    private fun actualizarWidgetsAlCambiar() {
        // El widget de captura no depende de los datos, pero se redibuja al arrancar por si cambió el APK.
        ambito.launch { runCatching { CapturaWidget.actualizar(this@AgendaApp) } }
        val hoy = LocalDate.now().toEpochDay()
        combine(repo.tareas.pendientes(), repo.eventos.enRangoFlow(hoy, hoy + 1), repo.notas.generalFlow()) { _, _, _ -> }
            .debounce(400)
            .onEach { runCatching { PendientesWidget.actualizar(this) } }
            .launchIn(ambito)
    }

    companion object {
        const val CANAL_PROCESO = "proceso"
        const val CANAL_RESUMEN = "resumen"
        const val CANAL_RECORDATORIO = "recordatorio"
    }
}

val Context.app: AgendaApp get() = applicationContext as AgendaApp
