package ar.lorenzo.agenda.ia

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import ar.lorenzo.agenda.Ajustes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class Modelo(val id: String, val nombre: String, val url: String, val mb: Int, val nota: String) {
    val archivo: String get() = url.substringAfterLast('/')
}

/** El único modelo: acertó 18/18 en tipo (el 0.8B, 9/10 y copiaba los ejemplos del prompt). */
val MODELO = Modelo(
    "qwen35-2b", "Qwen3.5 2B", "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q4_K_M.gguf",
    1280, "Necesita unos 3 GB de RAM libres mientras piensa",
)

sealed interface EstadoModelo {
    data object NoDescargado : EstadoModelo
    data class Descargando(val hecho: Long, val total: Long) : EstadoModelo
    data class FalloDescarga(val motivo: String) : EstadoModelo
    data object Descargado : EstadoModelo
    data object Cargando : EstadoModelo
    data object Cargado : EstadoModelo
}

/** Ejecuta el LLM local. Se carga cuando hace falta y se libera tras unos minutos sin uso. */
class Motor(private val context: Context, private val ajustes: Ajustes) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private val dm = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences("descargas", Context.MODE_PRIVATE)

    private var handle = 0L
    private var cargadoId: String? = null
    private var liberar: Job? = null

    private val _estado = MutableStateFlow<EstadoModelo>(EstadoModelo.NoDescargado)
    val estado: StateFlow<EstadoModelo> = _estado

    /** Métricas de la última ejecución, para Ajustes → Diagnóstico. */
    var ultimaMs: Long = 0
        private set

    val modelo: Modelo get() = MODELO

    private val dir: File get() = File(context.getExternalFilesDir(null), "models").apply { mkdirs() }
    fun archivo(m: Modelo = modelo) = File(dir, m.archivo)

    init {
        scope.launch {
            limpiarViejos()
            while (true) {
                refrescar()
                delay(if (_estado.value is EstadoModelo.Descargando) 1000 else 5000)
            }
        }
    }

    /** Borra modelos de versiones anteriores de la app (y sus prefijos) para no ocupar lugar. */
    private fun limpiarViejos() {
        dir.listFiles()?.filter { it.name.endsWith(".gguf") && it.name != modelo.archivo }?.forEach { f ->
            prefs.getLong(f.name, -1).takeIf { it >= 0 }?.let { dm.remove(it) }
            prefs.edit().remove(f.name).apply()
            f.delete()
        }
        File(context.filesDir, "prefijos").listFiles()?.filter { !it.name.startsWith(modelo.id + "-") }?.forEach { it.delete() }
    }

    fun refrescar() {
        if (handle != 0L && cargadoId == modelo.id) {
            if (_estado.value != EstadoModelo.Cargado) _estado.value = EstadoModelo.Cargado
            return
        }
        if (_estado.value == EstadoModelo.Cargando) return
        _estado.value = estadoDescarga(modelo)
    }

    fun estadoDescarga(m: Modelo): EstadoModelo {
        val id = prefs.getLong(m.archivo, -1)
        val existe = archivo(m).length() > 1_000_000
        if (id < 0) return if (existe) EstadoModelo.Descargado else EstadoModelo.NoDescargado
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return if (existe) EstadoModelo.Descargado else EstadoModelo.NoDescargado
            val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val hecho = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val motivo = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            return when (st) {
                DownloadManager.STATUS_SUCCESSFUL -> EstadoModelo.Descargado
                DownloadManager.STATUS_FAILED -> EstadoModelo.FalloDescarga("código $motivo")
                else -> EstadoModelo.Descargando(hecho, total)
            }
        }
    }

    fun descargar(m: Modelo = modelo) {
        archivo(m).delete()
        val req = DownloadManager.Request(Uri.parse(m.url))
            .setTitle("Modelo de IA ${m.nombre}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, "models", m.archivo)
        prefs.edit().putLong(m.archivo, dm.enqueue(req)).apply()
        refrescar()
    }

    fun borrar(m: Modelo) {
        scope.launch {
            mutex.withLock { if (cargadoId == m.id) liberarAhora() }
            prefs.getLong(m.archivo, -1).takeIf { it >= 0 }?.let { dm.remove(it) }
            prefs.edit().remove(m.archivo).apply()
            archivo(m).delete()
            File(context.filesDir, "prefijos").listFiles()?.filter { it.name.startsWith(m.id) }?.forEach { it.delete() }
            refrescar()
        }
    }

    val disponible: Boolean get() = estadoDescarga(modelo) == EstadoModelo.Descargado

    /**
     * Clasifica una frase. Devuelve null si no hay modelo descargado o si falla
     * (en ese caso se usan las reglas sin IA).
     */
    suspend fun clasificar(texto: String): Prompt.Salida? = mutex.withLock {
        liberar?.cancel()
        try {
            if (!asegurarCargado()) return@withLock null
            val h = handle
            val t0 = SystemClock.elapsedRealtime()
            val raw = withContext(LlamaBridge.dispatcher) {
                LlamaBridge.nativeRun(h, Prompt.SISTEMA, Prompt.mensaje(texto), Prompt.GRAMATICA, 48)
            }
            ultimaMs = SystemClock.elapsedRealtime() - t0
            val json = JSONObject(raw)
            if (json.has("error")) {
                Log.w(TAG, "IA: ${json.getString("error")}")
                null
            } else {
                Prompt.leer(json.getString("output"))
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Fallo al clasificar", e)
            null
        } finally {
            programarLiberacion()
        }
    }

    /** Precarga el modelo (por ejemplo, al empezar a dictar) para que la respuesta salga antes. */
    fun precargar() {
        scope.launch { mutex.withLock { runCatching { asegurarCargado() }; programarLiberacion() } }
    }

    private suspend fun asegurarCargado(): Boolean {
        val m = modelo
        if (handle != 0L && cargadoId == m.id) {
            withContext(LlamaBridge.dispatcher) { LlamaBridge.nativeSetThreads(handle, ajustes.hilos) }
            return true
        }
        if (handle != 0L) liberarAhora()
        if (estadoDescarga(m) != EstadoModelo.Descargado) return false
        _estado.value = EstadoModelo.Cargando
        val path = archivo(m).absolutePath
        val h = withContext(LlamaBridge.dispatcher) { LlamaBridge.nativeLoad(path, ajustes.hilos, 2048) }
        if (h == 0L) {
            _estado.value = EstadoModelo.Descargado
            return false
        }
        handle = h
        cargadoId = m.id
        // Instrucciones procesadas y guardadas en disco por modelo + prompt.
        val cache = File(File(context.filesDir, "prefijos").apply { mkdirs() },
            "${m.id}-${Prompt.SISTEMA.hashCode().toUInt()}.bin")
        val desdeDisco = cache.exists() && withContext(LlamaBridge.dispatcher) {
            LlamaBridge.nativeLoadPrefix(h, cache.absolutePath)
        }
        val raw = withContext(LlamaBridge.dispatcher) {
            LlamaBridge.nativeRun(h, Prompt.SISTEMA, Prompt.mensaje("hola"), Prompt.GRAMATICA, 4)
        }
        val reusado = runCatching { JSONObject(raw).optInt("n_reused") }.getOrDefault(0)
        if (!desdeDisco || reusado == 0) {
            withContext(LlamaBridge.dispatcher) { LlamaBridge.nativeSavePrefix(h, cache.absolutePath) }
        }
        _estado.value = EstadoModelo.Cargado
        return true
    }

    private fun programarLiberacion() {
        liberar?.cancel()
        liberar = scope.launch {
            delay(LIBERAR_TRAS_MS)
            mutex.withLock { liberarAhora() }
        }
    }

    private suspend fun liberarAhora() {
        val h = handle
        handle = 0L
        cargadoId = null
        if (h != 0L) withContext(LlamaBridge.dispatcher) { LlamaBridge.nativeFree(h) }
        _estado.value = estadoDescarga(modelo)
    }

    companion object {
        private const val TAG = "Motor"
        /** Con 2,7 GB en RAM conviene soltar el modelo si no se usa. */
        private const val LIBERAR_TRAS_MS = 3 * 60_000L
    }
}
