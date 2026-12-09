package ar.lorenzo.agenda.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

// Las fechas se guardan como "epoch day" (días desde 1970-01-01) y las horas como minutos desde medianoche.

/**
 * Nota estilo Keep (dic 2026): título, cuerpo de texto o lista con casillas, sin fecha a la vista.
 * Una sola es la [general]: la que sale en Hoy y donde caen las frases dictadas que son notas.
 */
@Entity(tableName = "notas", indices = [Index("dia")])
data class Nota(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Día en que se creó (antes las notas eran de un día; hoy no se muestra). */
    val dia: Long = LocalDate.now().toEpochDay(),
    /** Cuerpo. En una lista, un renglón por línea: "[ ] leche", "[x] pan" (ver [ar.lorenzo.agenda.texto.Notas]). */
    val texto: String,
    val lugar: String? = null,
    val creadaEn: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''") val titulo: String = "",
    @ColumnInfo(defaultValue = "0") val lista: Boolean = false,
    @ColumnInfo(defaultValue = "0") val general: Boolean = false,
    @ColumnInfo(defaultValue = "0") val fijada: Boolean = false,
    /** 0 = nota de antes de la v4, atada a un día: al abrir la app se pasa a la General. */
    @ColumnInfo(defaultValue = "0") val editadaEn: Long = System.currentTimeMillis(),
)

@Entity(tableName = "tareas", indices = [Index("hecha")])
data class Tarea(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val texto: String,
    val lugar: String? = null,
    /**
     * Ya no se usa: desde dic 2026 las tareas no tienen fecha (si algo tiene día y hora, es un evento).
     * Queda en la tabla para no migrar la base; si la frase traía una fecha, va escrita en el texto.
     */
    val dia: Long? = null,
    val hecha: Boolean = false,
    val creadaEn: Long = System.currentTimeMillis(),
    val hechaEn: Long? = null,
)

@Entity(tableName = "eventos", indices = [Index("dia")])
data class Evento(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val titulo: String,
    val lugar: String? = null,
    val dia: Long,
    val horaMin: Int? = null,
    /** Si el fin trae solo hora, es el mismo día que el inicio. */
    val diaFin: Long? = null,
    val horaFinMin: Int? = null,
    val creadaEn: Long = System.currentTimeMillis(),
    /** Id de la copia en el calendario de Google del teléfono (CalendarContract), si se sincronizó. */
    val calId: Long? = null,
    /** De quién es el evento (id de una [ar.lorenzo.agenda.texto.Persona] de Ajustes); null = tuyo. */
    val persona: Long? = null,
)

// Fechas como LocalDate (fuera de las entidades para que Room no intente guardarlas).
val Nota.fecha: LocalDate get() = LocalDate.ofEpochDay(dia)
val Tarea.fecha: LocalDate? get() = dia?.let { LocalDate.ofEpochDay(it) }
val Evento.fecha: LocalDate get() = LocalDate.ofEpochDay(dia)
val Evento.fechaFin: LocalDate? get() = diaFin?.let { LocalDate.ofEpochDay(it) }

/** Lo que dictaste o escribiste, tal cual, y cómo terminó procesado. */
@Entity(tableName = "capturas", indices = [Index("estado")])
data class Captura(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val texto: String,
    val estado: String = PENDIENTE,
    val creadaEn: Long = System.currentTimeMillis(),
    /** Fecha de referencia ("mañana" se resuelve respecto de este día). */
    val diaBase: Long = LocalDate.now().toEpochDay(),
    val tipo: String? = null,
    val refId: Long? = null,
    val conIA: Boolean = false,
    val aviso: String? = null,
    val ms: Long? = null,
    val vista: Boolean = false,
    /** Si fue una nota: el renglón que se agregó a la General (para mostrarlo, deshacerlo o convertirlo). */
    val renglon: String? = null,
) {
    companion object {
        const val PENDIENTE = "pendiente"
        const val PROCESANDO = "procesando"
        const val LISTA = "lista"
        const val ERROR = "error"
    }
}

@Dao
interface NotaDao {
    @Query("SELECT * FROM notas WHERE dia = :dia ORDER BY creadaEn")
    fun delDia(dia: Long): Flow<List<Nota>>

    @Query("SELECT * FROM notas WHERE dia BETWEEN :desde AND :hasta ORDER BY dia, creadaEn")
    suspend fun enRango(desde: Long, hasta: Long): List<Nota>

    @Query("SELECT * FROM notas WHERE dia BETWEEN :desde AND :hasta ORDER BY dia, creadaEn")
    fun enRangoFlow(desde: Long, hasta: Long): Flow<List<Nota>>

    @Query("SELECT * FROM notas ORDER BY dia DESC, creadaEn DESC LIMIT 1000")
    suspend fun todas(): List<Nota>

    /** Todas para la pantalla Notas: la General, después las fijadas y después la última editada. */
    @Query("SELECT * FROM notas ORDER BY general DESC, fijada DESC, editadaEn DESC")
    fun todasFlow(): Flow<List<Nota>>

    @Query("SELECT * FROM notas WHERE general = 1 ORDER BY id LIMIT 1")
    suspend fun general(): Nota?

    @Query("SELECT * FROM notas WHERE general = 1 ORDER BY id LIMIT 1")
    fun generalFlow(): Flow<Nota?>

    /** La nota que creó un editor (se identifica por el momento en que se abrió, ver Repositorio.guardarNota). */
    @Query("SELECT * FROM notas WHERE creadaEn = :creadaEn AND general = 0 LIMIT 1")
    suspend fun porCreacion(creadaEn: Long): Nota?

    /** Notas de antes de la v4 (atadas a un día), para juntarlas en la General. */
    @Query("SELECT * FROM notas WHERE general = 0 AND editadaEn = 0 ORDER BY dia, creadaEn")
    suspend fun viejas(): List<Nota>

    @Query("SELECT * FROM notas WHERE id = :id")
    suspend fun get(id: Long): Nota?

    @Insert suspend fun insert(n: Nota): Long
    @Update suspend fun update(n: Nota)
    @Delete suspend fun delete(n: Nota)
}

@Dao
interface TareaDao {
    /** Las pendientes, la más nueva primero. */
    @Query("SELECT * FROM tareas WHERE hecha = 0 ORDER BY creadaEn DESC")
    fun pendientes(): Flow<List<Tarea>>

    @Query("SELECT * FROM tareas WHERE hecha = 1 ORDER BY hechaEn DESC LIMIT 50")
    fun hechas(): Flow<List<Tarea>>

    @Query("SELECT * FROM tareas WHERE hecha = 0 ORDER BY creadaEn DESC")
    suspend fun pendientesLista(): List<Tarea>

    /** Tareas que todavía tienen la fecha de antes (para pasarla al texto una sola vez). */
    @Query("SELECT * FROM tareas WHERE dia IS NOT NULL")
    suspend fun conFecha(): List<Tarea>

    @Query("SELECT * FROM tareas WHERE id = :id")
    suspend fun get(id: Long): Tarea?

    @Insert suspend fun insert(t: Tarea): Long
    @Update suspend fun update(t: Tarea)
    @Delete suspend fun delete(t: Tarea)
}

@Dao
interface EventoDao {
    /** Eventos que ocupan ese día (incluye los de varios días). */
    @Query("SELECT * FROM eventos WHERE dia <= :dia AND COALESCE(diaFin, dia) >= :dia ORDER BY horaMin IS NULL, horaMin, creadaEn")
    fun delDia(dia: Long): Flow<List<Evento>>

    @Query("SELECT * FROM eventos WHERE dia <= :hasta AND COALESCE(diaFin, dia) >= :desde ORDER BY dia, horaMin IS NULL, horaMin")
    suspend fun enRango(desde: Long, hasta: Long): List<Evento>

    @Query("SELECT * FROM eventos WHERE dia <= :hasta AND COALESCE(diaFin, dia) >= :desde ORDER BY dia, horaMin IS NULL, horaMin")
    fun enRangoFlow(desde: Long, hasta: Long): Flow<List<Evento>>

    @Query("SELECT * FROM eventos WHERE COALESCE(diaFin, dia) >= :desde ORDER BY dia, horaMin IS NULL, horaMin LIMIT 200")
    fun proximos(desde: Long): Flow<List<Evento>>

    @Query("SELECT * FROM eventos WHERE id = :id")
    suspend fun get(id: Long): Evento?

    @Query("SELECT * FROM eventos ORDER BY dia")
    suspend fun todos(): List<Evento>

    @Query("UPDATE eventos SET calId = :calId WHERE id = :id")
    suspend fun ponerCalId(id: Long, calId: Long?)

    /** Eventos sin persona (para asignarle los que ya la nombraban al agregarla en Ajustes). */
    @Query("SELECT * FROM eventos WHERE persona IS NULL")
    suspend fun sinPersona(): List<Evento>

    @Query("SELECT * FROM eventos WHERE persona = :persona")
    suspend fun dePersona(persona: Long): List<Evento>

    @Insert suspend fun insert(e: Evento): Long
    @Update suspend fun update(e: Evento)
    @Delete suspend fun delete(e: Evento)
}

@Dao
interface CapturaDao {
    @Query("SELECT * FROM capturas WHERE estado IN ('pendiente', 'procesando') ORDER BY creadaEn")
    suspend fun porProcesar(): List<Captura>

    /** Tarjetas de resultado a mostrar: las últimas, mientras no se descarten. */
    @Query("SELECT * FROM capturas WHERE vista = 0 AND creadaEn > :desde ORDER BY creadaEn DESC LIMIT 5")
    fun recientes(desde: Long): Flow<List<Captura>>

    @Query("SELECT * FROM capturas WHERE id = :id")
    suspend fun get(id: Long): Captura?

    @Query("UPDATE capturas SET vista = 1 WHERE id = :id")
    suspend fun descartar(id: Long)

    @Query("UPDATE capturas SET estado = 'pendiente' WHERE estado = 'procesando'")
    suspend fun reiniciarColgadas()

    @Insert suspend fun insert(c: Captura): Long
    @Update suspend fun update(c: Captura)
}

@Database(entities = [Nota::class, Tarea::class, Evento::class, Captura::class], version = 4, exportSchema = true)
abstract class AgendaDb : RoomDatabase() {
    abstract fun notas(): NotaDao
    abstract fun tareas(): TareaDao
    abstract fun eventos(): EventoDao
    abstract fun capturas(): CapturaDao

    companion object {
        fun crear(context: Context): AgendaDb =
            Room.databaseBuilder(context, AgendaDb::class.java, "agenda.db")
                .addMigrations(MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4)
                .build()

        /** v2: id del evento en Google Calendar. */
        private val MIGRACION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE eventos ADD COLUMN calId INTEGER")
            }
        }

        /** v3: de quién es el evento (personas de Ajustes). */
        private val MIGRACION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE eventos ADD COLUMN persona INTEGER")
            }
        }

        /**
         * v4: notas estilo Keep (título, lista, General, fijada) y el renglón que dejó cada captura en la General.
         * Las notas que ya había quedan con editadaEn = 0 y al abrir la app se juntan en la General.
         */
        private val MIGRACION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notas ADD COLUMN titulo TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notas ADD COLUMN lista INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notas ADD COLUMN general INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notas ADD COLUMN fijada INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notas ADD COLUMN editadaEn INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE capturas ADD COLUMN renglon TEXT")
            }
        }
    }
}
