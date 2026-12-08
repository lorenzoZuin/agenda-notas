package ar.lorenzo.agenda.srv

import android.content.Context
import ar.lorenzo.agenda.Ajustes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

/** Lo que muestran las pestañas Promos y Noticias y los bloques de Hoy. */
data class EstadoServidor(
    val configurado: Boolean = false,
    val datos: DatosHoy? = null,
    /** Momento (ms) de la última descarga buena; 0 = nunca. */
    val actualizado: Long = 0L,
    val cargando: Boolean = false,
    val error: String? = null,
) {
    /** Las promos dependen del día: las de un día viejo no se muestran. */
    val promosDeHoy: List<PromoDia>
        get() = datos?.takeIf { it.fecha == LocalDate.now().toString() }?.promos.orEmpty()
    val noticias: List<NoticiaDia> get() = datos?.noticias.orEmpty()
}

/**
 * Cliente del servidor casero (`servidor/` del repo). Baja `GET /hoy` y lo guarda en un archivo,
 * así se ve lo último aunque el celular no llegue al servidor (fuera de casa sin Tailscale).
 */
class Servidor(private val context: Context, private val ajustes: Ajustes) {
    private val cache = File(context.filesDir, "servidor_hoy.json")
    private val candado = Mutex()
    private val _estado = MutableStateFlow(EstadoServidor())
    val estado: StateFlow<EstadoServidor> = _estado

    init {
        val datos = runCatching { if (cache.exists()) leerHoy(cache.readText()) else null }.getOrNull()
        _estado.value = EstadoServidor(
            configurado = ajustes.servidorUrl.isNotBlank(),
            datos = datos,
            actualizado = if (datos != null) cache.lastModified() else 0L,
        )
    }

    /** Baja los datos si nunca se bajaron, si son de otro día o si pasaron más de 30 minutos ([forzar] = siempre). */
    suspend fun actualizar(forzar: Boolean = false) {
        val base = normalizarUrl(ajustes.servidorUrl)
        if (base.isEmpty()) {
            _estado.value = _estado.value.copy(configurado = false, error = null)
            return
        }
        val e = _estado.value
        val viejo = e.datos?.fecha != LocalDate.now().toString() ||
            System.currentTimeMillis() - e.actualizado > 30 * 60_000L
        if (!forzar && !viejo) return
        if (!candado.tryLock()) return
        try {
            _estado.value = _estado.value.copy(configurado = true, cargando = true, error = null)
            val res = runCatching {
                withContext(Dispatchers.IO) {
                    val marcas = ajustes.marcasPromos
                    val q = if (marcas.isBlank()) "" else "?marcas=" + URLEncoder.encode(marcas, "UTF-8")
                    val texto = pedir("$base/hoy$q", ajustes.servidorToken)
                    val datos = leerHoy(texto)
                    cache.writeText(texto)
                    datos
                }
            }
            _estado.value = res.fold(
                onSuccess = { EstadoServidor(true, it, System.currentTimeMillis(), false, null) },
                onFailure = { _estado.value.copy(cargando = false, error = mensaje(it)) },
            )
        } finally {
            candado.unlock()
        }
    }

    /** Para el botón "Probar conexión" de Ajustes: una frase con el resultado. */
    suspend fun probar(url: String, token: String): String = withContext(Dispatchers.IO) {
        val base = normalizarUrl(url)
        if (base.isEmpty()) return@withContext "Escribí la dirección del servidor."
        runCatching {
            val d = leerHoy(pedir("$base/hoy", token))
            "Conectado: ${d.promos.size} promos y ${d.noticias.size} noticias para hoy."
        }.getOrElse { mensaje(it) }
    }

    companion object {
        fun pedir(url: String, token: String): String {
            val con = URL(url).openConnection() as HttpURLConnection
            try {
                con.connectTimeout = 8_000
                con.readTimeout = 15_000
                con.setRequestProperty("Accept", "application/json")
                if (token.isNotBlank()) con.setRequestProperty("X-Token", token.trim())
                val code = con.responseCode
                if (code == 401) throw ErrorServidor("El token no coincide con el del servidor.")
                if (code !in 200..299) throw ErrorServidor("El servidor respondió $code.")
                return con.inputStream.bufferedReader().use { it.readText() }
            } finally {
                con.disconnect()
            }
        }

        fun mensaje(t: Throwable): String = when (t) {
            is ErrorServidor -> t.message ?: "Error del servidor"
            is java.net.SocketTimeoutException, is java.net.ConnectException, is java.net.NoRouteToHostException ->
                "No se pudo llegar al servidor. ¿Estás en la red de casa (o con Tailscale)?"
            is java.net.UnknownHostException -> "No se encontró esa dirección."
            is org.json.JSONException -> "El servidor respondió algo que no se entiende."
            else -> t.message ?: t.javaClass.simpleName
        }

        // ------------------------------------------------------------ JSON

        private fun JSONObject.texto(k: String): String? =
            if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }

        private fun JSONObject.numero(k: String): Double? =
            if (isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }

        private inline fun <T> JSONArray?.lista(f: (JSONObject) -> T?): List<T> {
            if (this == null) return emptyList()
            return (0 until length()).mapNotNull { i -> optJSONObject(i)?.let(f) }
        }

        fun leerHoy(json: String): DatosHoy {
            val o = JSONObject(json)
            return DatosHoy(
                fecha = o.texto("fecha") ?: LocalDate.now().toString(),
                promos = o.optJSONArray("promos").lista(::leerPromo),
                noticias = o.optJSONArray("noticias").lista(::leerNoticia),
            )
        }

        private fun leerPromo(p: JSONObject): PromoDia? {
            val titulo = p.texto("titulo") ?: return null
            val dias = p.optJSONArray("dias_semana")
            return PromoDia(
                id = p.texto("id") ?: titulo,
                marca = p.texto("marca") ?: "",
                nombreMarca = p.texto("nombre_marca") ?: p.texto("marca") ?: "",
                rubro = p.texto("rubro"),
                titulo = titulo,
                descripcion = p.texto("descripcion") ?: "",
                porcentaje = p.numero("porcentaje"),
                montoFijo = p.numero("monto_fijo"),
                tope = p.numero("tope"),
                topePeriodo = p.texto("tope_periodo"),
                diasSemana = if (dias == null) emptyList() else (0 until dias.length()).map { dias.optInt(it) },
                horaDesde = p.texto("hora_desde")?.take(5),
                horaHasta = p.texto("hora_hasta")?.take(5),
                medioPago = p.texto("medio_pago"),
                condicion = p.texto("condicion"),
                paqueteAndroid = p.texto("paquete_android"),
                fuente = p.texto("fuente"),
                fuenteUrl = p.texto("fuente_url"),
            )
        }

        private fun leerNoticia(n: JSONObject): NoticiaDia? {
            val titulo = n.texto("titulo") ?: return null
            return NoticiaDia(
                id = n.texto("id") ?: titulo,
                titulo = titulo,
                resumen = n.texto("resumen") ?: "",
                categoria = n.texto("categoria") ?: "argentina",
                nombreCategoria = n.texto("nombre_categoria") ?: "Argentina",
                puntaje = n.optInt("puntaje"),
                cobertura = n.optInt("cobertura", 1),
                fuentes = n.optJSONArray("fuentes").lista { f ->
                    val url = f.texto("url") ?: return@lista null
                    FuenteNoticia(f.texto("medio") ?: "", url)
                },
            )
        }
    }
}

class ErrorServidor(mensaje: String) : Exception(mensaje)
