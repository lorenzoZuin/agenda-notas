package ar.lorenzo.agenda.cal

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Colors
import android.provider.CalendarContract.Events
import android.util.Log
import androidx.core.content.ContextCompat
import ar.lorenzo.agenda.Ajustes
import ar.lorenzo.agenda.data.EspejoEventos
import ar.lorenzo.agenda.data.Evento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Un calendario del teléfono donde se puede escribir. */
data class CalendarioDisponible(
    val id: Long,
    val nombre: String,
    val cuenta: String,
    val deGoogle: Boolean,
    val principal: Boolean,
)

/**
 * Copia los eventos al calendario elegido del teléfono con CalendarContract. Si es un calendario de
 * la cuenta de Google, Android lo sincroniza solo: no hace falta OAuth ni internet desde la app.
 * Es en un solo sentido: lo que se cambie en Google Calendar no vuelve a la app.
 */
class Calendario(private val context: Context, private val ajustes: Ajustes) : EspejoEventos {
    private val cr get() = context.contentResolver

    fun permiso(): Boolean = PERMISOS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    val activo: Boolean get() = ajustes.calendarioId >= 0 && permiso()

    /** Calendarios donde se puede escribir; primero los de Google y el principal de cada cuenta. */
    suspend fun disponibles(): List<CalendarioDisponible> = withContext(Dispatchers.IO) {
        if (!permiso()) return@withContext emptyList()
        val lista = mutableListOf<CalendarioDisponible>()
        val proy = arrayOf(
            Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE, Calendars.IS_PRIMARY,
        )
        try {
            cr.query(
                Calendars.CONTENT_URI, proy, "${Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
                arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    lista += CalendarioDisponible(
                        id = c.getLong(0),
                        nombre = c.getString(1) ?: "Sin nombre",
                        cuenta = c.getString(2) ?: "",
                        deGoogle = c.getString(3) == "com.google",
                        principal = c.getInt(4) == 1,
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudieron leer los calendarios", e)
        }
        lista.sortedWith(compareBy({ !it.deGoogle }, { it.cuenta }, { !it.principal }, { it.nombre }))
    }

    override suspend fun guardar(e: Evento): Long? = withContext(Dispatchers.IO) {
        val cal = ajustes.calendarioId
        if (cal < 0 || !permiso()) return@withContext null
        try {
            val h = Horario.de(e.dia, e.horaMin, e.diaFin, e.horaFinMin, ZoneId.systemDefault())
            val v = ContentValues().apply {
                put(Events.TITLE, e.titulo)
                put(Events.EVENT_LOCATION, e.lugar ?: "")
                put(Events.DTSTART, h.inicioMs)
                put(Events.DTEND, h.finMs)
                put(Events.ALL_DAY, if (h.todoElDia) 1 else 0)
                put(Events.EVENT_TIMEZONE, h.zona)
                ponerColor(this, cal, e.persona)
            }
            val calId = e.calId
            val dondeEsta = calId?.let { calendarioDelEvento(it) }
            if (calId != null && dondeEsta == cal) {
                cr.update(ContentUris.withAppendedId(Events.CONTENT_URI, calId), v, null, null)
                return@withContext calId
            }
            // No existe (o lo borraron en Google Calendar), o estaba en otro calendario: se crea de nuevo.
            if (calId != null && dondeEsta != null) cr.delete(ContentUris.withAppendedId(Events.CONTENT_URI, calId), null, null)
            v.put(Events.CALENDAR_ID, cal)
            cr.insert(Events.CONTENT_URI, v)?.lastPathSegment?.toLongOrNull()
        } catch (ex: Exception) {
            Log.w(TAG, "No se pudo copiar el evento ${e.id}", ex)
            null
        }
    }

    override suspend fun borrar(calId: Long) {
        withContext(Dispatchers.IO) {
            if (!activo) return@withContext
            try {
                cr.delete(ContentUris.withAppendedId(Events.CONTENT_URI, calId), null, null)
            } catch (ex: Exception) {
                Log.w(TAG, "No se pudo borrar el evento $calId del calendario", ex)
            }
        }
    }

    /**
     * Eventos de otra persona: con el color de Google que más se parece al suyo. Si la cuenta tiene la paleta
     * de colores de eventos (las de Google la tienen) se usa la clave, que es lo que se sincroniza; si no,
     * el color directo. Los tuyos quedan sin color propio (el del calendario).
     */
    private fun ponerColor(v: ContentValues, cal: Long, persona: Long?) {
        val color = persona?.let { id -> ajustes.personas.firstOrNull { it.id == id }?.color }
        if (color == null) {
            v.putNull(Events.EVENT_COLOR_KEY)
            v.putNull(Events.EVENT_COLOR)
            return
        }
        val clave = runCatching { claveDeColor(cal, color.google) }.getOrNull()
        if (clave != null) v.put(Events.EVENT_COLOR_KEY, clave)
        else v.put(Events.EVENT_COLOR, color.googleArgb.toInt())
    }

    /** La clave [google] si existe entre los colores de eventos de la cuenta del calendario. */
    private fun claveDeColor(cal: Long, google: String): String? {
        val cuenta = cr.query(
            ContentUris.withAppendedId(Calendars.CONTENT_URI, cal),
            arrayOf(Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE), null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null } ?: return null
        return cr.query(
            Colors.CONTENT_URI, arrayOf(Colors.COLOR_KEY),
            "${Colors.ACCOUNT_NAME} = ? AND ${Colors.ACCOUNT_TYPE} = ? AND ${Colors.COLOR_TYPE} = ? AND ${Colors.COLOR_KEY} = ?",
            arrayOf(cuenta.first, cuenta.second, Colors.TYPE_EVENT.toString(), google), null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    /** Calendario donde está el evento, o null si ya no existe o está marcado como borrado. */
    private fun calendarioDelEvento(calId: Long): Long? =
        cr.query(
            ContentUris.withAppendedId(Events.CONTENT_URI, calId),
            arrayOf(Events.CALENDAR_ID, Events.DELETED), null, null, null,
        )?.use { c -> if (c.moveToFirst() && c.getInt(1) == 0) c.getLong(0) else null }

    companion object {
        private const val TAG = "Calendario"
        val PERMISOS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    }
}
