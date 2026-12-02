package ar.lorenzo.agenda.data

import ar.lorenzo.agenda.texto.Consulta
import ar.lorenzo.agenda.texto.Tipo
import java.time.LocalDate

/** Campos comunes a notas, tareas y eventos (para crear y convertir entre tipos). */
data class Campos(
    val texto: String,
    val lugar: String? = null,
    val dia: Long? = null,
    val horaMin: Int? = null,
    val diaFin: Long? = null,
    val horaFinMin: Int? = null,
)

data class RespuestaConsulta(val eventos: List<Evento>, val tareas: List<Tarea>, val notas: List<Nota>) {
    val vacia get() = eventos.isEmpty() && tareas.isEmpty() && notas.isEmpty()
}

/**
 * Copia de los eventos en otro lado (Google Calendar). La app es la fuente: el espejo solo recibe cambios.
 * Las implementaciones no deben tirar excepciones (si no hay permiso o está apagado, no hacen nada).
 */
interface EspejoEventos {
    /** Crea o actualiza la copia. Devuelve su id, o null si no se sincronizó. */
    suspend fun guardar(e: Evento): Long?
    suspend fun borrar(calId: Long)
}

class Repositorio(val db: AgendaDb) {
    var espejo: EspejoEventos? = null

    val notas = db.notas()
    val tareas = db.tareas()
    val eventos = db.eventos()
    val capturas = db.capturas()

    suspend fun capturar(texto: String): Long = capturas.insert(Captura(texto = texto.trim()))

    /** Crea el ítem del tipo indicado. Devuelve su id, o null para consultas. */
    suspend fun crear(tipo: Tipo, c: Campos, hoy: LocalDate): Long? = when (tipo) {
        Tipo.NOTA -> notas.insert(Nota(dia = c.dia ?: hoy.toEpochDay(), texto = c.texto, lugar = c.lugar))
        Tipo.TAREA -> tareas.insert(Tarea(texto = c.texto, lugar = c.lugar, dia = c.dia))
        Tipo.EVENTO -> eventos.insert(
            Evento(
                titulo = c.texto, lugar = c.lugar, dia = c.dia ?: hoy.toEpochDay(), horaMin = c.horaMin,
                diaFin = c.diaFin ?: if (c.horaFinMin != null) c.dia ?: hoy.toEpochDay() else null,
                horaFinMin = c.horaFinMin,
            )
        ).also { reflejar(it) }
        Tipo.CONSULTA -> null
    }

    suspend fun campos(tipo: Tipo?, id: Long?): Campos? {
        if (id == null) return null
        return when (tipo) {
            Tipo.NOTA -> notas.get(id)?.let { Campos(it.texto, it.lugar, it.dia) }
            Tipo.TAREA -> tareas.get(id)?.let { Campos(it.texto, it.lugar, it.dia) }
            Tipo.EVENTO -> eventos.get(id)?.let { Campos(it.titulo, it.lugar, it.dia, it.horaMin, it.diaFin, it.horaFinMin) }
            else -> null
        }
    }

    suspend fun borrar(tipo: Tipo?, id: Long?) {
        if (id == null) return
        when (tipo) {
            Tipo.NOTA -> notas.get(id)?.let { notas.delete(it) }
            Tipo.TAREA -> tareas.get(id)?.let { tareas.delete(it) }
            Tipo.EVENTO -> eventos.get(id)?.let {
                eventos.delete(it)
                if (it.calId != null) espejo?.borrar(it.calId)
            }
            else -> {}
        }
    }

    /** Copia el evento al espejo y guarda el id que le dio. */
    private suspend fun reflejar(id: Long): Boolean {
        val e = eventos.get(id) ?: return false
        val calId = espejo?.guardar(e) ?: return false
        if (calId != e.calId) eventos.ponerCalId(id, calId)
        return true
    }

    /** Pasa todos los eventos al espejo (al activarlo o cambiar de calendario). Devuelve cuántos copió. */
    suspend fun reflejarTodos(): Int = eventos.todos().count { reflejar(it.id) }

    /**
     * Guarda la edición de un ítem. Si cambió el tipo, lo recrea como el nuevo tipo.
     * Devuelve el id resultante (puede cambiar al convertir).
     */
    suspend fun guardarEdicion(tipo: Tipo, id: Long, nuevo: Tipo, c: Campos, hoy: LocalDate): Long? {
        if (tipo != nuevo) {
            borrar(tipo, id)
            return crear(nuevo, c, hoy)
        }
        when (tipo) {
            Tipo.NOTA -> notas.get(id)?.let {
                notas.update(it.copy(texto = c.texto, lugar = c.lugar, dia = c.dia ?: it.dia))
            }
            Tipo.TAREA -> tareas.get(id)?.let { tareas.update(it.copy(texto = c.texto, lugar = c.lugar, dia = c.dia)) }
            Tipo.EVENTO -> eventos.get(id)?.let {
                val dia = c.dia ?: it.dia
                eventos.update(
                    it.copy(
                        titulo = c.texto, lugar = c.lugar, dia = dia, horaMin = c.horaMin,
                        diaFin = c.diaFin ?: if (c.horaFinMin != null) dia else null, horaFinMin = c.horaFinMin,
                    )
                )
                reflejar(id)
            }
            Tipo.CONSULTA -> {}
        }
        return id
    }

    /** Cambia el tipo de lo que generó una captura (ej. la IA dijo "nota" y era "tarea"). */
    suspend fun convertir(captura: Captura, nuevo: Tipo) {
        val viejo = Tipo.de(captura.tipo)
        if (viejo == nuevo) return
        val hoy = LocalDate.ofEpochDay(captura.diaBase)
        val c = campos(viejo, captura.refId) ?: Campos(captura.texto)
        borrar(viejo, captura.refId)
        val id = crear(nuevo, c, hoy)
        capturas.update(captura.copy(tipo = nuevo.clave, refId = id, aviso = null))
    }

    /** Deshace una captura: borra lo que creó y descarta la tarjeta. */
    suspend fun deshacer(captura: Captura) {
        borrar(Tipo.de(captura.tipo), captura.refId)
        capturas.update(captura.copy(refId = null, vista = true))
    }

    suspend fun consultar(q: Consulta): RespuestaConsulta {
        val d1 = q.desde.toEpochDay()
        val d2 = q.hasta.toEpochDay()
        val ev = if (q.eventos) eventos.enRango(d1, d2) else emptyList()
        val ta = if (!q.tareas) emptyList() else tareas.pendientesLista().filter { t ->
            q.sinFecha || t.dia == null || t.dia <= d2
        }
        val no = if (q.notas) notas.enRango(d1, d2) else emptyList()
        return RespuestaConsulta(ev, ta, no)
    }

    suspend fun marcar(t: Tarea, hecha: Boolean) =
        tareas.update(t.copy(hecha = hecha, hechaEn = if (hecha) System.currentTimeMillis() else null))
}
