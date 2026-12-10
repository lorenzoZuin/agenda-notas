package ar.lorenzo.agenda.srv

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/** Lo que muestra el bloque "Evangelio del día" de Hoy, para el día elegido. */
data class EstadoEvangelio(
    val dia: LocalDate? = null,
    val evangelio: Evangelio? = null,
    val cargando: Boolean = false,
    val error: String? = null,
)

/**
 * El evangelio del día, directo de Vatican News (no pasa por el servidor casero: anda fuera de casa).
 * Cada día bajado se guarda en `evangelio/AAAA-MM-DD.txt`, así no se vuelve a pedir y se ve sin conexión.
 * Se guardan los últimos [GUARDAR] días.
 */
class Evangelios(context: Context) {
    private val carpeta = File(context.filesDir, "evangelio").apply { mkdirs() }
    private val candado = Mutex()
    private val _estado = MutableStateFlow(EstadoEvangelio())
    val estado: StateFlow<EstadoEvangelio> = _estado

    private fun archivo(dia: LocalDate) = File(carpeta, "$dia.txt")

    /** Muestra el evangelio de [dia]: del disco si ya se bajó; si no, de Vatican News ([forzar] = bajarlo igual). */
    suspend fun cargar(dia: LocalDate, forzar: Boolean = false): Unit = candado.withLock {
        val actual = _estado.value
        if (!forzar && actual.dia == dia && actual.evangelio != null) return@withLock
        val guardado = if (forzar) null else guardado(dia)
        if (guardado != null) {
            _estado.value = EstadoEvangelio(dia, guardado)
            return@withLock
        }
        _estado.value = EstadoEvangelio(dia, cargando = true)
        _estado.value = runCatching { bajar(dia) }.fold(
            onSuccess = { EstadoEvangelio(dia, it) },
            onFailure = { EstadoEvangelio(dia, error = mensaje(it)) },
        )
    }

    /** Para el widget: el de [dia] del disco o, si no está, de Vatican News; null si no se pudo. No toca [estado]. */
    suspend fun delDia(dia: LocalDate): Evangelio? = guardado(dia) ?: runCatching { bajar(dia) }.getOrNull()

    private suspend fun guardado(dia: LocalDate): Evangelio? = withContext(Dispatchers.IO) {
        runCatching { archivo(dia).takeIf { it.exists() }?.readText()?.let(LectorEvangelio::cargar) }.getOrNull()
    }

    private suspend fun bajar(dia: LocalDate): Evangelio = withContext(Dispatchers.IO) {
        val e = LectorEvangelio.leer(pedir(LectorEvangelio.url(dia)), dia)
            ?: throw ErrorServidor("Vatican News todavía no tiene el evangelio de ese día.")
        archivo(dia).writeText(LectorEvangelio.guardar(e))
        limpiar()
        e
    }

    /** Deja solo los [GUARDAR] archivos más nuevos. */
    private fun limpiar() {
        carpeta.listFiles { f -> f.name.endsWith(".txt") }
            ?.sortedByDescending { it.name }
            ?.drop(GUARDAR)
            ?.forEach { it.delete() }
    }

    private fun pedir(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 8_000
            con.readTimeout = 15_000
            con.setRequestProperty("Accept", "text/html")
            con.setRequestProperty("Accept-Language", "es")
            val code = con.responseCode
            if (code == 404) throw ErrorServidor("Vatican News todavía no tiene el evangelio de ese día.")
            if (code !in 200..299) throw ErrorServidor("Vatican News respondió $code.")
            return con.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            con.disconnect()
        }
    }

    private fun mensaje(t: Throwable): String = when (t) {
        is ErrorServidor -> t.message ?: "Error de Vatican News"
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException,
        is java.net.SocketTimeoutException -> "Sin conexión: no se pudo traer el evangelio."
        else -> t.message ?: t.javaClass.simpleName
    }

    companion object {
        const val GUARDAR = 14
    }
}
