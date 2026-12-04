package ar.lorenzo.agenda.act

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import ar.lorenzo.agenda.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Una versión publicada en la release "agenda" de GitHub. */
data class Version(val build: Int, val assetId: Long, val bytes: Long)

/**
 * Actualiza la app desde la release "agenda" del repo (privado), sin pasar por el navegador:
 * busca la versión, baja el APK y abre el instalador de Android (que pide confirmar).
 *
 * El número de build sale del título de la release ("Agenda (build 57)"), que es el mismo
 * `GITHUB_RUN_NUMBER` que CI usa como `versionCode`. Con el repo público no hace falta token
 * (la API deja 60 consultas por hora sin autenticar). Si el repo vuelve a ser privado, CI puede meter
 * un token de solo lectura en `BuildConfig.TOKEN_ACTUALIZAR` desde el secreto `AGENDA_TOKEN_LECTURA`.
 */
object Actualizador {
    private const val API = "https://api.github.com/repos/lorenzoZuin/agenda-notas"
    private const val ARCHIVO = "agenda.apk"

    val buildActual: Int get() = BuildConfig.VERSION_CODE
    val tieneToken: Boolean get() = BuildConfig.TOKEN_ACTUALIZAR.isNotBlank()

    private fun abrir(url: String, accept: String, conToken: Boolean = true): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            if (conToken && tieneToken) setRequestProperty("Authorization", "Bearer ${BuildConfig.TOKEN_ACTUALIZAR}")
        }

    /** La última versión publicada. Tira una excepción con un mensaje legible si algo falla. */
    suspend fun buscar(): Version = withContext(Dispatchers.IO) {
        val con = abrir("$API/releases/tags/agenda", "application/vnd.github+json")
        try {
            when (con.responseCode) {
                200 -> {}
                401, 403 -> error("GitHub no aceptó el token (puede haber vencido)")
                404 -> error("No encontré la release. Si el repo es privado, hace falta el token de GitHub.")
                else -> error("GitHub respondió ${con.responseCode}")
            }
            val json = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
            val build = Regex("""build (\d+)""").find(json.optString("name"))?.groupValues?.get(1)?.toInt()
                ?: error("La release no dice el número de build")
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == ARCHIVO }
                ?: error("La release no tiene $ARCHIVO")
            Version(build, apk.getLong("id"), apk.optLong("size"))
        } finally {
            con.disconnect()
        }
    }

    /**
     * Baja el APK al caché. GitHub responde con una redirección a un enlace firmado de su
     * almacenamiento, que se sigue sin el token (si se lo manda, ese servidor rechaza el pedido).
     */
    suspend fun descargar(context: Context, v: Version, progreso: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "actualizacion").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val destino = File(dir, ARCHIVO)

        var con = abrir("$API/releases/assets/${v.assetId}", "application/octet-stream")
        if (con.responseCode in 300..399) {
            val destinoUrl = con.getHeaderField("Location") ?: error("GitHub no dio el enlace de descarga")
            con.disconnect()
            con = abrir(destinoUrl, "application/octet-stream", conToken = false)
        }
        try {
            if (con.responseCode != 200) error("La descarga respondió ${con.responseCode}")
            val total = con.contentLengthLong.takeIf { it > 0 } ?: v.bytes
            con.inputStream.use { entrada ->
                destino.outputStream().use { salida ->
                    val buf = ByteArray(64 * 1024)
                    var hecho = 0L
                    while (true) {
                        val n = entrada.read(buf)
                        if (n < 0) break
                        salida.write(buf, 0, n)
                        hecho += n
                        if (total > 0) progreso(hecho.toFloat() / total)
                    }
                }
            }
        } finally {
            con.disconnect()
        }
        destino
    }

    /** Android pide habilitar una vez "Instalar apps desconocidas" para esta app. */
    fun puedeInstalar(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun pedirPermisoInstalar(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Abre el instalador de Android con el APK bajado (instala encima, sin perder datos). */
    fun instalar(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.archivos", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** Lo que muestra Ajustes > Actualizar app. */
sealed interface EstadoActualizacion {
    data object Inactivo : EstadoActualizacion
    data object Buscando : EstadoActualizacion
    data class AlDia(val build: Int) : EstadoActualizacion
    data class Disponible(val v: Version) : EstadoActualizacion
    data class Descargando(val fraccion: Float) : EstadoActualizacion
    data class Lista(val apk: File, val build: Int) : EstadoActualizacion
    data class Error(val mensaje: String) : EstadoActualizacion
}
