package ar.lorenzo.agenda.ui

import android.widget.Toast
import android.app.ActivityManager
import android.app.Application
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ar.lorenzo.agenda.AgendaApp
import ar.lorenzo.agenda.act.Actualizador
import ar.lorenzo.agenda.act.EstadoActualizacion
import ar.lorenzo.agenda.act.Version
import ar.lorenzo.agenda.cal.CalendarioDisponible
import ar.lorenzo.agenda.data.Campos
import ar.lorenzo.agenda.data.Captura
import ar.lorenzo.agenda.data.Nota
import ar.lorenzo.agenda.data.RespuestaConsulta
import ar.lorenzo.agenda.data.Tarea
import ar.lorenzo.agenda.diag.CASOS
import ar.lorenzo.agenda.ia.MODELO
import ar.lorenzo.agenda.ia.Modelo
import ar.lorenzo.agenda.proc.ProcesadorService
import ar.lorenzo.agenda.proc.Recordatorios
import ar.lorenzo.agenda.proc.Resumenes
import ar.lorenzo.agenda.texto.Consultas
import ar.lorenzo.agenda.texto.DateParser
import ar.lorenzo.agenda.texto.Persona
import ar.lorenzo.agenda.texto.Tipo
import ar.lorenzo.agenda.voz.Dictado
import ar.lorenzo.agenda.widget.CapturaWidget
import ar.lorenzo.agenda.widget.PendientesWidget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * Ítem abierto en el editor. Con [id] = [NUEVO] el editor crea uno en vez de editar;
 * [dia] precarga la fecha de uno nuevo (el día que se está mirando en Hoy).
 * Las notas se abren en su propio editor a pantalla completa; [lista] crea una nota tipo lista.
 */
data class Edicion(val tipo: Tipo, val id: Long, val dia: LocalDate? = null, val lista: Boolean = false) {
    val esNueva get() = id == NUEVO

    companion object {
        const val NUEVO = 0L
        fun nueva(tipo: Tipo, dia: LocalDate? = null) = Edicion(tipo, NUEVO, dia)
        fun nuevaLista() = Edicion(Tipo.NOTA, NUEVO, lista = true)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AgendaViewModel(application: Application) : AndroidViewModel(application) {
    private val a = application as AgendaApp
    val repo = a.repo
    val motor = a.motor
    val ajustes = a.ajustes
    val dictado = Dictado(application)
    /** Promos y noticias del servidor casero. */
    val servidor = a.servidor
    /** Evangelio del día elegido (Vatican News). */
    val evangelios = a.evangelios

    private val compartir = SharingStarted.WhileSubscribed(5_000)

    private val _dia = MutableStateFlow(LocalDate.now())
    val dia: StateFlow<LocalDate> = _dia

    val eventosDia = _dia.flatMapLatest { repo.eventos.delDia(it.toEpochDay()) }.stateIn(viewModelScope, compartir, emptyList())
    /** La nota General (la de Hoy) y todas las notas, para la pestaña Notas. */
    val general = repo.notas.generalFlow().stateIn(viewModelScope, compartir, null)
    val notas = repo.notas.todasFlow().stateIn(viewModelScope, compartir, emptyList())
    val pendientes = repo.tareas.pendientes().stateIn(viewModelScope, compartir, emptyList())
    val hechas = repo.tareas.hechas().stateIn(viewModelScope, compartir, emptyList())
    val proximos = repo.eventos.proximos(LocalDate.now().toEpochDay()).stateIn(viewModelScope, compartir, emptyList())
    val recientes = repo.capturas.recientes(System.currentTimeMillis() - 12 * 3_600_000L)
        .stateIn(viewModelScope, compartir, emptyList())

    var texto by mutableStateOf("")
    var editando by mutableStateOf<Edicion?>(null)
    var pedirFoco by mutableStateOf(0)
    /** Acción pedida desde el widget, que se ejecuta cuando la UI está lista. */
    var accionPendiente by mutableStateOf<String?>(null)

    // Ajustes (espejados para que la UI se recomponga)
    var hilos by mutableStateOf(ajustes.hilos)
        private set
    var idioma by mutableStateOf(ajustes.idiomaVoz)
        private set
    var vozOffline by mutableStateOf(ajustes.vozOffline)
        private set
    var mensajeAjustes by mutableStateOf("")
    var resumenManana by mutableStateOf(ajustes.resumenActivo(Resumenes.MANANA))
        private set
    var resumenNoche by mutableStateOf(ajustes.resumenActivo(Resumenes.NOCHE))
        private set
    var horaManana by mutableStateOf(ajustes.horaResumen(Resumenes.MANANA))
        private set
    var horaNoche by mutableStateOf(ajustes.horaResumen(Resumenes.NOCHE))
        private set
    var anticipacionAviso by mutableStateOf(ajustes.anticipacionAviso)
        private set

    var tema by mutableStateOf(ModoTema.de(ajustes.tema))
        private set

    var vistaAgenda by mutableStateOf(VistaAgenda.de(ajustes.vistaAgenda))
        private set

    // Google Calendar
    var calendarioId by mutableStateOf(ajustes.calendarioId)
        private set
    var calendarios by mutableStateOf<List<CalendarioDisponible>>(emptyList())
        private set
    var permisoCalendario by mutableStateOf(a.calendario.permiso())
        private set
    var mensajeCalendario by mutableStateOf("")
    var sincronizando by mutableStateOf(false)
        private set

    // Personas (eventos de otros, con su color)
    var personas by mutableStateOf(ajustes.personas)
        private set
    var mensajePersonas by mutableStateOf("")

    var diagnostico by mutableStateOf("")
    var diagnosticando by mutableStateOf<String?>(null)

    fun irA(d: LocalDate) { _dia.value = d }

    // ---------- Captura ----------
    fun enviarTexto() {
        val t = texto.trim()
        if (t.isEmpty()) return
        texto = ""
        capturar(t)
    }

    /** Baja promos y noticias si hace falta (al abrir la app); con [forzar], siempre. */
    fun actualizarServidor(forzar: Boolean = false) = viewModelScope.launch { servidor.actualizar(forzar) }

    fun cargarEvangelio(dia: LocalDate, forzar: Boolean = false) = viewModelScope.launch { evangelios.cargar(dia, forzar) }

    /** Guarda la dirección y el token del servidor y vuelve a bajar todo. */
    fun guardarServidor(url: String, token: String) {
        ajustes.servidorUrl = url
        ajustes.servidorToken = token
        actualizarServidor(forzar = true)
    }

    suspend fun probarServidor(url: String, token: String): String = servidor.probar(url, token)

    fun capturar(t: String) = viewModelScope.launch {
        repo.capturar(t)
        ProcesadorService.iniciar(getApplication())
    }

    fun dictar() {
        motor.precargar()
        dictado.empezar(ajustes.idiomaVoz, ajustes.vozOffline) { capturar(it) }
    }

    fun reanudarPendientes() = viewModelScope.launch {
        repo.capturas.reiniciarColgadas()
        if (repo.capturas.porProcesar().isNotEmpty()) ProcesadorService.iniciar(getApplication())
    }

    fun descartar(c: Captura) = viewModelScope.launch { repo.capturas.descartar(c.id) }
    fun deshacer(c: Captura) = viewModelScope.launch { repo.deshacer(c) }
    fun convertir(c: Captura, t: Tipo) = viewModelScope.launch { repo.convertir(c, t) }
    fun reintentar(c: Captura) = viewModelScope.launch {
        repo.capturas.update(c.copy(estado = Captura.PENDIENTE, aviso = null))
        ProcesadorService.iniciar(getApplication())
    }

    suspend fun campos(tipo: Tipo?, id: Long?): Campos? = repo.campos(tipo, id)
    suspend fun camposDe(c: Captura): Campos? = repo.camposDe(c)

    suspend fun responder(c: Captura): Pair<String, RespuestaConsulta> {
        val hoy = LocalDate.ofEpochDay(c.diaBase)
        val q = Consultas.resolver(c.texto, DateParser.parse(c.texto, hoy), hoy)
        val ahora = if (hoy == LocalDate.now()) java.time.LocalTime.now().let { it.hour * 60 + it.minute } else 0
        return q.titulo to repo.consultar(q, hoy, ahora)
    }

    // ---------- Ítems ----------
    fun marcar(t: Tarea, hecha: Boolean) = viewModelScope.launch { repo.marcar(t, hecha) }

    fun guardarEdicion(e: Edicion, nuevo: Tipo, c: Campos) = viewModelScope.launch {
        if (e.esNueva) repo.crear(nuevo, c, LocalDate.now())
        else repo.guardarEdicion(e.tipo, e.id, nuevo, c, LocalDate.now())
        editando = null
    }

    fun borrar(e: Edicion) = viewModelScope.launch {
        repo.borrar(e.tipo, e.id)
        editando = null
    }

    // ---------- Notas ----------
    suspend fun nota(id: Long): Nota? = repo.notas.get(id)

    /** Guarda sin cerrar el editor (se llama al salir y mientras se escribe). Devuelve el id (el de una nueva, al crearla). */
    suspend fun guardarNota(n: Nota): Long? = repo.guardarNota(n)

    fun cerrarNota(n: Nota) = viewModelScope.launch {
        repo.guardarNota(n)
        editando = null
    }

    fun borrarNota(id: Long) = viewModelScope.launch {
        repo.borrarNota(id)
        editando = null
    }

    /** Tilda o destilda un renglón de una lista desde la tarjeta, sin abrir la nota. */
    fun guardarNotaYa(n: Nota) = viewModelScope.launch { repo.guardarNota(n) }

    // ---------- Actualizar app ----------
    var actualizacion by mutableStateOf<EstadoActualizacion>(EstadoActualizacion.Inactivo)
        private set

    fun buscarActualizacion() = viewModelScope.launch {
        actualizacion = EstadoActualizacion.Buscando
        actualizacion = runCatching { Actualizador.buscar() }.fold(
            { v -> if (v.build > Actualizador.buildActual) EstadoActualizacion.Disponible(v) else EstadoActualizacion.AlDia(v.build) },
            { EstadoActualizacion.Error(mensajeDe(it)) },
        )
    }

    /** Baja el APK y, si Android ya permite instalar desde la app, abre el instalador. */
    fun descargarActualizacion(v: Version) = viewModelScope.launch {
        actualizacion = EstadoActualizacion.Descargando(0f)
        actualizacion = runCatching {
            Actualizador.descargar(getApplication(), v) { f -> actualizacion = EstadoActualizacion.Descargando(f) }
        }.fold({ EstadoActualizacion.Lista(it, v.build) }, { EstadoActualizacion.Error(mensajeDe(it)) })
        (actualizacion as? EstadoActualizacion.Lista)?.let { instalarActualizacion(it) }
    }

    fun instalarActualizacion(l: EstadoActualizacion.Lista) {
        val ctx = getApplication<Application>()
        if (Actualizador.puedeInstalar(ctx)) Actualizador.instalar(ctx, l.apk) else Actualizador.pedirPermisoInstalar(ctx)
    }

    private fun mensajeDe(t: Throwable) = when (t) {
        is java.io.IOException -> "No hay conexión con GitHub. Revisá internet y reintentá."
        else -> t.message ?: "Algo falló"
    }

    // ---------- Ajustes ----------
    fun ponerVistaAgenda(v: VistaAgenda) { ajustes.vistaAgenda = v.clave; vistaAgenda = v }
    fun ponerTema(m: ModoTema) {
        ajustes.tema = m.clave
        tema = m
        // Los widgets usan el mismo tema que la app.
        viewModelScope.launch {
            runCatching { CapturaWidget.actualizar(getApplication()) }
            runCatching { PendientesWidget.actualizar(getApplication()) }
        }
    }
    fun ponerHilos(n: Int) { ajustes.hilos = n; hilos = n }
    fun ponerIdioma(l: String) { ajustes.idiomaVoz = l; idioma = l }
    fun ponerVozOffline(b: Boolean) { ajustes.vozOffline = b; vozOffline = b }
    fun descargar(m: Modelo) = motor.descargar(m)
    fun borrarModelo(m: Modelo) = motor.borrar(m)
    fun bajarIdiomaVoz() { mensajeAjustes = dictado.bajarIdioma(ajustes.idiomaVoz) }
    val modelo = MODELO

    fun ponerResumen(tipo: String, activo: Boolean) {
        ajustes.ponerResumenActivo(tipo, activo)
        if (tipo == Resumenes.MANANA) resumenManana = activo else resumenNoche = activo
        Resumenes.programar(getApplication())
    }

    fun ponerAnticipacionAviso(min: Int) {
        ajustes.anticipacionAviso = min
        anticipacionAviso = min
        viewModelScope.launch { Recordatorios.programar(getApplication()) }
    }

    fun ponerHoraResumen(tipo: String, min: Int) {
        ajustes.ponerHoraResumen(tipo, min)
        if (tipo == Resumenes.MANANA) horaManana = min else horaNoche = min
        Resumenes.programar(getApplication())
    }

    /** Relee el permiso y la lista de calendarios (al abrir Ajustes o volver de pedir el permiso). */
    fun refrescarCalendarios(elegirPrincipal: Boolean = false) = viewModelScope.launch {
        permisoCalendario = a.calendario.permiso()
        calendarios = a.calendario.disponibles()
        // Recién dado el permiso: activar con el calendario principal de Google.
        if (elegirPrincipal && calendarioId < 0) {
            (calendarios.firstOrNull { it.deGoogle && it.principal } ?: calendarios.firstOrNull())?.let { elegirCalendario(it.id) }
        }
    }

    /** Elige el calendario (o -1 para dejar de sincronizar) y copia ahí todos los eventos. */
    fun elegirCalendario(id: Long) {
        ajustes.calendarioId = id
        calendarioId = id
        mensajeCalendario = ""
        if (id >= 0) sincronizarCalendario()
    }

    fun sincronizarCalendario() = viewModelScope.launch {
        if (sincronizando) return@launch
        sincronizando = true
        val total = repo.eventos.todos().size
        val n = repo.reflejarTodos()
        mensajeCalendario = when {
            total == 0 -> "Todavía no hay eventos para copiar."
            n == total -> if (n == 1) "Se copió el evento." else "Se copiaron los $n eventos."
            else -> "Se copiaron $n de $total eventos. Revisá el permiso del calendario."
        }
        sincronizando = false
    }

    /**
     * Crea o actualiza una persona. Los eventos sin dueño que ya la nombraban pasan a ser suyos, y si le
     * cambió el color se recopian a Google Calendar.
     */
    fun guardarPersona(p: Persona) = viewModelScope.launch {
        val nueva = p.id == 0L
        val guardada = if (nueva) p.copy(id = ajustes.nuevoIdPersona()) else p
        val antes = personas.firstOrNull { it.id == guardada.id }
        val lista = if (nueva) personas + guardada else personas.map { if (it.id == guardada.id) guardada else it }
        ajustes.personas = lista
        personas = lista
        if (antes != null && antes.color != guardada.color) repo.reflejarPersona(guardada.id)
        val n = repo.asignarPersona(guardada)
        mensajePersonas = when (n) {
            0 -> ""
            1 -> "Un evento que ya nombraba a ${guardada.nombre} quedó a su nombre."
            else -> "$n eventos que ya nombraban a ${guardada.nombre} quedaron a su nombre."
        }
        runCatching { PendientesWidget.actualizar(getApplication()) }
    }

    /** Borra la persona; sus eventos quedan como tuyos. */
    fun borrarPersona(p: Persona) = viewModelScope.launch {
        val lista = personas.filter { it.id != p.id }
        ajustes.personas = lista
        personas = lista
        repo.soltarPersona(p.id)
        mensajePersonas = ""
        runCatching { PendientesWidget.actualizar(getApplication()) }
    }

    fun probarResumen(tipo: String) = viewModelScope.launch {
        if (!Resumenes.mostrar(getApplication(), tipo)) {
            val dia = if (tipo == Resumenes.MANANA) "hoy" else "mañana"
            Toast.makeText(getApplication(), "No hay nada para $dia: no se notifica", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Diagnóstico ----------
    fun correrDiagnostico() = viewModelScope.launch {
        val hoy = LocalDate.now()
        val sb = StringBuilder()
        val am = getApplication<Application>().getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        sb.appendLine("=== Agenda · Diagnóstico ===")
        sb.appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · RAM libre ${mi.availMem / 1048576} MB")
        sb.appendLine("Modelo: ${motor.modelo.nombre}, ${ajustes.hilos} hilos, estado: ${motor.estadoDescarga(motor.modelo)}")
        sb.appendLine("Archivo: ${motor.archivo().absolutePath} (${motor.archivo().length() / 1048576} MB)")
        var ok = IntArray(4)
        val tiempos = mutableListOf<Long>()
        CASOS.forEachIndexed { i, c ->
            diagnosticando = "Frase ${i + 1}/${CASOS.size}…"
            val r = a.procesador.interpretar(c.texto, hoy)
            tiempos += r.ms
            val t = r.tipo.clave == c.tipo
            val f = r.cuando.clave == c.clave && r.cuando.claveFin == c.claveFin
            val h = r.cuando.hora == c.hora && r.cuando.horaFin == c.horaFin
            val l = if (c.lugar == null) r.lugar == null else r.lugar?.let { DateParser.normalizar(it).contains(c.lugar) } == true
            listOf(t, f, h, l).forEachIndexed { k, b -> if (b) ok[k]++ }
            sb.appendLine(
                String.format(
                    Locale.US, "%d) %s%s%s%s %d ms · %s|%s|%s", i + 1, if (t) "T" else "t", if (f) "F" else "f",
                    if (h) "H" else "h", if (l) "L" else "l", r.ms, r.tipo.clave, r.texto, r.lugar ?: "-",
                )
            )
        }
        val ord = tiempos.sorted()
        sb.appendLine(
            "Aciertos: tipo ${ok[0]}/${CASOS.size}, fecha ${ok[1]}/${CASOS.size}, hora ${ok[2]}/${CASOS.size}, " +
                "lugar ${ok[3]}/${CASOS.size} · mediana ${ord[ord.size / 2]} ms · máx ${ord.last()} ms"
        )
        diagnostico = sb.toString()
        diagnosticando = null
    }
}
