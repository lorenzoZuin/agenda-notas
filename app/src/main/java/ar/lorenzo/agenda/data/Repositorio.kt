package ar.lorenzo.agenda.data

import ar.lorenzo.agenda.texto.Consulta
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Intencion
import ar.lorenzo.agenda.texto.Persona
import ar.lorenzo.agenda.texto.Personas
import ar.lorenzo.agenda.texto.Item
import ar.lorenzo.agenda.texto.Notas
import ar.lorenzo.agenda.texto.Respondedor
import ar.lorenzo.agenda.texto.Tipo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/** Campos comunes a notas, tareas y eventos (para crear y convertir entre tipos). */
data class Campos(
    val texto: String,
    val lugar: String? = null,
    val dia: Long? = null,
    val horaMin: Int? = null,
    val diaFin: Long? = null,
    val horaFinMin: Int? = null,
    /** Solo eventos: de quién es (id de persona), null = tuyo. */
    val persona: Long? = null,
)

/** Lo que se muestra de una consulta: la respuesta en texto (si hay) y los ítems que la respaldan. */
data class RespuestaConsulta(
    val eventos: List<Evento>,
    val tareas: List<Tarea>,
    val notas: List<Nota>,
    val texto: String? = null,
) {
    val vacia get() = eventos.isEmpty() && tareas.isEmpty() && notas.isEmpty()
}

private fun Evento.item() = Item(Tipo.EVENTO, titulo, fecha, fechaFin, horaMin, lugar)
private fun Tarea.item() = Item(Tipo.TAREA, texto, fecha, null, null, lugar)
private fun Nota.item() = Item(Tipo.NOTA, listOf(titulo, texto).filter { it.isNotBlank() }.joinToString(": "), fecha, null, null, lugar)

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

    /**
     * Crea el ítem del tipo indicado. Devuelve su id, o null para consultas.
     * Una nota no crea nada nuevo: se agrega como renglón a la General ([Notas.renglon]) y devuelve su id.
     */
    suspend fun crear(tipo: Tipo, c: Campos, hoy: LocalDate): Long? = when (tipo) {
        Tipo.NOTA -> anotarEnGeneral(Notas.renglon(c.texto, c.lugar))
        Tipo.TAREA -> tareas.insert(Tarea(texto = Formato.textoTarea(c.texto, c.dia?.let(LocalDate::ofEpochDay), hoy), lugar = c.lugar))
        Tipo.EVENTO -> eventos.insert(
            Evento(
                titulo = c.texto, lugar = c.lugar, dia = c.dia ?: hoy.toEpochDay(), horaMin = c.horaMin,
                diaFin = c.diaFin ?: if (c.horaFinMin != null) c.dia ?: hoy.toEpochDay() else null,
                horaFinMin = c.horaFinMin, persona = c.persona,
            )
        ).also { reflejar(it) }
        Tipo.CONSULTA -> null
    }

    suspend fun campos(tipo: Tipo?, id: Long?): Campos? {
        if (id == null) return null
        return when (tipo) {
            Tipo.NOTA -> notas.get(id)?.let { Campos(it.titulo.ifBlank { it.texto }, it.lugar) }
            Tipo.TAREA -> tareas.get(id)?.let { Campos(it.texto, it.lugar, it.dia) }
            Tipo.EVENTO -> eventos.get(id)?.let { Campos(it.titulo, it.lugar, it.dia, it.horaMin, it.diaFin, it.horaFinMin, it.persona) }
            else -> null
        }
    }

    suspend fun borrar(tipo: Tipo?, id: Long?) {
        if (id == null) return
        when (tipo) {
            // También la General: si después se dicta una nota, se vuelve a crear vacía.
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

    /**
     * Le asigna la persona a los eventos sin dueño que ya la nombraban (al agregarla o cambiarle los apodos).
     * Devuelve cuántos cambió.
     */
    suspend fun asignarPersona(p: Persona): Int {
        val cambiar = eventos.sinPersona().filter { Personas.detectar(it.titulo, listOf(p)) != null }
        cambiar.forEach { eventos.update(it.copy(persona = p.id)); reflejar(it.id) }
        return cambiar.size
    }

    /** Al borrar una persona, sus eventos vuelven a ser tuyos (y a tu color en el calendario). */
    suspend fun soltarPersona(id: Long) {
        eventos.dePersona(id).forEach { eventos.update(it.copy(persona = null)); reflejar(it.id) }
    }

    /** Vuelve a copiar al espejo los eventos de una persona (si le cambió el color). */
    suspend fun reflejarPersona(id: Long) = eventos.dePersona(id).forEach { reflejar(it.id) }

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
            // Las notas se editan en su propio editor ([guardarNota]); acá no llegan.
            Tipo.NOTA -> {}
            Tipo.TAREA -> tareas.get(id)?.let { tareas.update(it.copy(texto = c.texto, lugar = c.lugar, dia = null)) }
            Tipo.EVENTO -> eventos.get(id)?.let {
                val dia = c.dia ?: it.dia
                eventos.update(
                    it.copy(
                        titulo = c.texto, lugar = c.lugar, dia = dia, horaMin = c.horaMin,
                        diaFin = c.diaFin ?: if (c.horaFinMin != null) dia else null, horaFinMin = c.horaFinMin,
                        persona = c.persona,
                    )
                )
                reflejar(id)
            }
            Tipo.CONSULTA -> {}
        }
        return id
    }

    /** Lo que guardó una captura (para la tarjeta de resultado). Si fue nota, el renglón que dejó en la General. */
    suspend fun camposDe(captura: Captura): Campos? {
        val tipo = Tipo.de(captura.tipo)
        if (tipo == Tipo.NOTA) return captura.renglon?.let { Campos(it) }
        return campos(tipo, captura.refId)
    }

    /** Cambia el tipo de lo que generó una captura (ej. la IA dijo "nota" y era "tarea"). */
    suspend fun convertir(captura: Captura, nuevo: Tipo) {
        val viejo = Tipo.de(captura.tipo)
        if (viejo == nuevo) return
        val hoy = LocalDate.ofEpochDay(captura.diaBase)
        val c = camposDe(captura) ?: Campos(captura.texto)
        soltar(captura)
        val id = crear(nuevo, c, hoy)
        val renglon = if (nuevo == Tipo.NOTA) Notas.renglon(c.texto, c.lugar) else null
        capturas.update(captura.copy(tipo = nuevo.clave, refId = id, aviso = null, renglon = renglon))
    }

    /** Deshace una captura: borra lo que creó y descarta la tarjeta. */
    suspend fun deshacer(captura: Captura) {
        soltar(captura)
        capturas.update(captura.copy(refId = null, renglon = null, vista = true))
    }

    /** Borra lo que creó una captura; si fue nota, saca su renglón de la General (y no la nota entera). */
    private suspend fun soltar(captura: Captura) {
        val tipo = Tipo.de(captura.tipo)
        if (tipo == Tipo.NOTA) {
            val r = captura.renglon ?: return
            val g = captura.refId?.let { notas.get(it) } ?: return
            notas.update(g.copy(texto = Notas.quitar(g.texto, r), editadaEn = System.currentTimeMillis()))
        } else {
            borrar(tipo, captura.refId)
        }
    }

    // ---------- Notas estilo Keep ----------

    /** La nota General (la crea si no existe). */
    suspend fun general(): Nota = notas.general() ?: notas.insert(
        Nota(titulo = Notas.TITULO_GENERAL, texto = "", general = true)
    ).let { notas.get(it)!! }

    /** Agrega un renglón al final de la General (si es lista, como pendiente). Devuelve su id. */
    suspend fun anotarEnGeneral(renglon: String): Long {
        val g = general()
        notas.update(g.copy(texto = Notas.agregar(g.texto, renglon, g.lista), editadaEn = System.currentTimeMillis()))
        return g.id
    }

    private val guardandoNota = Mutex()

    /**
     * Crea o actualiza una nota desde su editor. Una nota nueva sin título ni texto no se guarda.
     * El editor guarda solo mientras escribís y al salir: si dos guardados de una nota nueva se cruzan,
     * el segundo la encuentra por su `creadaEn` (fijo desde que se abrió el editor) y no la duplica.
     * Abrir y cerrar sin cambios no toca `editadaEn` (así no cambia el orden).
     */
    suspend fun guardarNota(n: Nota): Long? = guardandoNota.withLock {
        val ahora = System.currentTimeMillis()
        val antes = if (n.id != 0L) notas.get(n.id) else notas.porCreacion(n.creadaEn)
        if (antes == null) {
            if (n.id != 0L || (n.titulo.isBlank() && n.texto.isBlank())) return@withLock null
            return@withLock notas.insert(n.copy(editadaEn = ahora))
        }
        val nueva = n.copy(id = antes.id, general = antes.general, creadaEn = antes.creadaEn, dia = antes.dia, lugar = antes.lugar)
        if (nueva.copy(editadaEn = 0) != antes.copy(editadaEn = 0)) notas.update(nueva.copy(editadaEn = ahora))
        antes.id
    }

    /** Borra una nota (también la General). */
    suspend fun borrarNota(id: Long) = borrar(Tipo.NOTA, id)

    /**
     * Antes las notas eran de un día (hasta dic 2026). Al pasar al estilo Keep se juntan en la General,
     * una por renglón con su fecha. Se corre al abrir la app; la segunda vez no hace nada.
     */
    suspend fun prepararNotas(hoy: LocalDate = LocalDate.now()) {
        val viejas = notas.viejas()
        if (viejas.isEmpty()) return
        val g = general()
        val renglones = Notas.deDias(viejas.map { Triple(it.fecha, it.texto, it.lugar) }, hoy)
        val texto = if (g.texto.isBlank()) renglones else renglones + "\n" + g.texto
        notas.update(g.copy(texto = if (g.lista) Notas.aLista(texto) else texto, editadaEn = System.currentTimeMillis()))
        viejas.forEach { notas.delete(it) }
    }

    suspend fun consultar(q: Consulta, hoy: LocalDate, ahoraMin: Int): RespuestaConsulta {
        val d1 = q.desde.toEpochDay()
        val d2 = q.hasta.toEpochDay()
        return when (q.intencion) {
            // "cuándo es X": se busca en todo, no solo en el rango.
            Intencion.CUANDO -> {
                val busqueda = q.busqueda.orEmpty()
                val ev = eventos.todos().filter { Respondedor.buscar(busqueda, listOf(it.item())).isNotEmpty() }
                val ta = tareas.pendientesLista().filter { Respondedor.buscar(busqueda, listOf(it.item())).isNotEmpty() }
                val no = notas.todas().filter { Respondedor.buscar(busqueda, listOf(it.item())).isNotEmpty() }
                val texto = Respondedor.responder(q, ev.map { it.item() }, ta.map { it.item() }, no.map { it.item() }, hoy, ahoraMin)
                RespuestaConsulta(ev.filter { (it.diaFin ?: it.dia) >= hoy.toEpochDay() }.take(5), ta, no.take(5), texto)
            }
            Intencion.PROXIMO -> {
                val ev = eventos.enRango(hoy.toEpochDay(), hoy.plusYears(1).toEpochDay())
                val texto = Respondedor.responder(q, ev.map { it.item() }, emptyList(), emptyList(), hoy, ahoraMin)
                RespuestaConsulta(emptyList(), emptyList(), emptyList(), texto)
            }
            // Días libres u ocupados: cuentan los eventos; se listan para ver qué ocupa cada día.
            Intencion.LIBRES, Intencion.OCUPADOS -> {
                val ev = eventos.enRango(d1, d2)
                RespuestaConsulta(ev, emptyList(), emptyList(), Respondedor.responder(q, ev.map { it.item() }, emptyList(), emptyList(), hoy, ahoraMin))
            }
            else -> {
                val ev = if (q.eventos) eventos.enRango(d1, d2) else emptyList()
                val ta = if (!q.tareas) emptyList() else tareas.pendientesLista().filter { t ->
                    q.sinFecha || t.dia == null || t.dia <= d2
                }
                val no = if (q.notas) notas.enRango(d1, d2) else emptyList()
                val texto = Respondedor.responder(q, ev.map { it.item() }, ta.map { it.item() }, no.map { it.item() }, hoy, ahoraMin)
                RespuestaConsulta(ev, ta, no, texto)
            }
        }
    }

    /**
     * Las tareas ya no tienen fecha (dic 2026). Las que se guardaron antes con una la pasan al texto
     * ("pagar la luz (para el lunes 15 dic)") y quedan sin fecha. Se corre al abrir la app; la segunda vez no hace nada.
     */
    suspend fun quitarFechasDeTareas(hoy: LocalDate = LocalDate.now()) {
        tareas.conFecha().forEach { t ->
            tareas.update(t.copy(texto = Formato.textoTarea(t.texto, t.fecha, hoy), dia = null))
        }
    }

    suspend fun marcar(t: Tarea, hecha: Boolean) =
        tareas.update(t.copy(hecha = hecha, hechaEn = if (hecha) System.currentTimeMillis() else null))
}
