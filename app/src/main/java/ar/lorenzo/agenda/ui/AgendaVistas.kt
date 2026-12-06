package ar.lorenzo.agenda.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ar.lorenzo.agenda.data.Campos
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Tipo
import java.time.LocalDate
import java.time.LocalTime

enum class VistaAgenda(val clave: String, val etiqueta: String) {
    LISTA("lista", "Lista"),
    SEMANA("semana", "Semana"),
    MES("mes", "Mes");

    companion object {
        fun de(clave: String?) = entries.firstOrNull { it.clave == clave } ?: LISTA
    }
}

/** Alto de una hora en la vista de semana. */
private val HORA = 48.dp
private val COL_HORAS = 34.dp

private fun Evento.ocupa(d: LocalDate): Boolean {
    val e = d.toEpochDay()
    return dia <= e && (diaFin ?: dia) >= e
}

/**
 * Tocar abre el editor; mantener apretado muestra el detalle mientras el dedo siga apoyado
 * (al soltar, o si se arrastra para desplazar, se oculta).
 */
fun Modifier.toqueEvento(e: Evento, onVer: (Evento?) -> Unit, onTap: () -> Unit): Modifier = composed {
    val vibra = LocalHapticFeedback.current
    val ver by rememberUpdatedState(onVer)
    val tocar by rememberUpdatedState(onTap)
    Modifier
        .semantics {
            role = Role.Button
            onClick(label = "Editar") { tocar(); true }
            onLongClick(label = "Ver el detalle") { ver(e); true }
        }
        .pointerInput(e) {
            detectTapGestures(
                onPress = {
                    tryAwaitRelease()
                    ver(null)
                },
                onLongPress = {
                    vibra.performHapticFeedback(HapticFeedbackType.LongPress)
                    ver(e)
                },
                onTap = { tocar() },
            )
        }
}

// ---------------------------------------------------------------- Pantalla

@Composable
fun PantallaAgenda(vm: AgendaViewModel) {
    val c = LocalColores.current
    val hoy = LocalDate.now()
    var ref by rememberSaveable { mutableStateOf(hoy.toEpochDay()) }
    var elegido by rememberSaveable { mutableStateOf(hoy.toEpochDay()) }
    var vistazo by remember { mutableStateOf<Evento?>(null) }
    val fecha = LocalDate.ofEpochDay(ref)
    val vista = vm.vistaAgenda
    val ver: (Evento?) -> Unit = { vistazo = it }
    val editar: (Evento) -> Unit = { vm.editando = Edicion(Tipo.EVENTO, it.id) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Agenda", style = MaterialTheme.typography.displayLarge.copy(fontSize = 40.sp, lineHeight = 44.sp),
                        color = c.tinta, modifier = Modifier.weight(1f),
                    )
                    SelectorVista(vista) { vm.ponerVistaAgenda(it) }
                }
                if (vista != VistaAgenda.LISTA) {
                    val titulo = when (vista) {
                        VistaAgenda.SEMANA -> {
                            val lunes = fecha.minusDays(fecha.dayOfWeek.value - 1L)
                            val dom = lunes.plusDays(6)
                            if (lunes.month == dom.month) "${lunes.dayOfMonth} al ${dom.dayOfMonth} de ${MESES[dom.monthValue - 1]}"
                            else "${lunes.dayOfMonth} de ${MESES[lunes.monthValue - 1]} al ${dom.dayOfMonth} de ${MESES[dom.monthValue - 1]}"
                        }
                        else -> "${MESES[fecha.monthValue - 1].replaceFirstChar { it.uppercase() }} ${fecha.year}"
                    }
                    val paso: (Long) -> Unit = { n ->
                        val nueva = if (vista == VistaAgenda.SEMANA) fecha.plusWeeks(n) else fecha.plusMonths(n).withDayOfMonth(1)
                        ref = nueva.toEpochDay()
                        if (vista == VistaAgenda.MES) {
                            elegido = (if (nueva.month == hoy.month && nueva.year == hoy.year) hoy else nueva).toEpochDay()
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(titulo, style = MaterialTheme.typography.titleMedium, color = c.tinta, modifier = Modifier.weight(1f))
                        val enHoy = when (vista) {
                            VistaAgenda.SEMANA -> fecha.minusDays(fecha.dayOfWeek.value - 1L) == hoy.minusDays(hoy.dayOfWeek.value - 1L)
                            else -> fecha.month == hoy.month && fecha.year == hoy.year
                        }
                        if (!enHoy) {
                            Text(
                                "Hoy", style = MaterialTheme.typography.labelLarge, color = c.acento,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                    .clickable { ref = hoy.toEpochDay(); elegido = hoy.toEpochDay() }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                            )
                        }
                        IconButton(onClick = { paso(-1) }) { Icon(Icons.Default.KeyboardArrowLeft, "Anterior", tint = c.tinta) }
                        IconButton(onClick = { paso(1) }) { Icon(Icons.Default.KeyboardArrowRight, "Siguiente", tint = c.tinta) }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (vista) {
                    VistaAgenda.LISTA -> VistaLista(vm, ver, editar)
                    VistaAgenda.SEMANA -> VistaSemana(vm, fecha, ver, editar)
                    VistaAgenda.MES -> VistaMes(vm, fecha, LocalDate.ofEpochDay(elegido), { elegido = it.toEpochDay() }, ver, editar)
                }
            }
        }
        vistazo?.let { Vistazo(it) }
    }
}

@Composable
private fun SelectorVista(actual: VistaAgenda, onElegir: (VistaAgenda) -> Unit) {
    val c = LocalColores.current
    Row(Modifier.clip(RoundedCornerShape(14.dp)).background(c.bloque).padding(3.dp)) {
        VistaAgenda.entries.forEach { v ->
            val sel = v == actual
            Text(
                v.etiqueta,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                color = if (sel) c.sobreAcento else c.tintaSuave,
                modifier = Modifier.clip(RoundedCornerShape(11.dp)).background(if (sel) c.acento else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onElegir(v) }
                    .padding(horizontal = 11.dp, vertical = 9.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- Lista (lo que viene)

@Composable
private fun VistaLista(vm: AgendaViewModel, ver: (Evento?) -> Unit, editar: (Evento) -> Unit) {
    val c = LocalColores.current
    val eventos by vm.proximos.collectAsState()
    val hoy = LocalDate.now()
    val ahora = minutoActual()
    val porDia = eventos.groupBy { maxOf(it.dia, hoy.toEpochDay()) }.toSortedMap()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
        if (porDia.isEmpty()) item { Vacio("No hay eventos agendados.") }
        porDia.forEach { (epoch, lista) ->
            val d = LocalDate.ofEpochDay(epoch)
            item(key = "d$epoch") {
                Row(Modifier.padding(top = 20.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                    Text("${d.dayOfMonth}", style = MaterialTheme.typography.headlineSmall, color = c.acento, modifier = Modifier.width(44.dp))
                    Text(
                        Formato.diaLargo(d, hoy).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleSmall, color = c.tintaSuave, modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
            }
            val resaltado = if (d == hoy) lista.firstOrNull { e -> e.dia == epoch && (tramo(e, d)?.second ?: 0) > ahora }?.id else null
            items(lista, key = { "e${it.id}" }) { e ->
                FilaEvento(e, d, destacado = e.id == resaltado, onVer = ver) { editar(e) }
            }
        }
    }
}

// ---------------------------------------------------------------- Semana

@Composable
private fun VistaSemana(vm: AgendaViewModel, fecha: LocalDate, ver: (Evento?) -> Unit, editar: (Evento) -> Unit) {
    val c = LocalColores.current
    val hoy = LocalDate.now()
    val ahora = minutoActual()
    val lunes = fecha.minusDays(fecha.dayOfWeek.value - 1L)
    val dias = (0L..6L).map { lunes.plusDays(it) }
    val eventos by remember(lunes) { vm.repo.eventos.enRangoFlow(lunes.toEpochDay(), lunes.plusDays(6).toEpochDay()) }
        .collectAsState(emptyList())
    // Arranca mostrando desde las 7, o desde el primer evento si hay alguno antes.
    val primera = minOf(7, eventos.flatMap { e -> dias.mapNotNull { d -> tramo(e, d)?.first } }.minOrNull()?.div(60) ?: 7)
    val px = with(LocalDensity.current) { (HORA * primera).roundToPx() }
    val scroll = remember(lunes) { ScrollState(px) }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        // Encabezado de los días
        Row(Modifier.fillMaxWidth().padding(start = COL_HORAS, bottom = 6.dp)) {
            dias.forEach { d ->
                val esHoy = d == hoy
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Formato.nombreDia(d.dayOfWeek).take(3), style = MaterialTheme.typography.labelSmall, color = c.tintaSuave)
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).background(if (esHoy) c.destacado else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${d.dayOfMonth}", style = MaterialTheme.typography.labelLarge,
                            color = if (esHoy) c.sobreDestacado else c.tinta,
                        )
                    }
                }
            }
        }
        // Eventos de todo el día
        val todoElDia = dias.map { d -> eventos.filter { it.ocupa(d) && tramo(it, d) == null } }
        if (todoElDia.any { it.isNotEmpty() }) {
            Row(Modifier.fillMaxWidth().padding(start = COL_HORAS, bottom = 6.dp)) {
                todoElDia.forEach { lista ->
                    Column(Modifier.weight(1f).padding(horizontal = 1.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        lista.take(2).forEach { e -> Chip(e, tonosDe(e)?.suave ?: c.acentoSuave, c.tinta, ver, editar) }
                        if (lista.size > 2) Text("+${lista.size - 2}", style = MaterialTheme.typography.labelSmall, color = c.tintaSuave)
                    }
                }
            }
        }
        // Grilla de horas
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(c.bloque).verticalScroll(scroll)) {
            Row(Modifier.fillMaxWidth().height(HORA * 24)) {
                Column(Modifier.width(COL_HORAS)) {
                    (0 until 24).forEach { h ->
                        Box(Modifier.height(HORA).fillMaxWidth().padding(start = 6.dp, top = 2.dp)) {
                            if (h > 0) Text("%02d".format(h), style = EstiloHora.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium), color = c.tintaSuave)
                        }
                    }
                }
                dias.forEach { d ->
                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                        val ancho = maxWidth
                        (1 until 24).forEach { h ->
                            Box(Modifier.offset(y = HORA * h).fillMaxWidth().height(1.dp).background(c.regla))
                        }
                        // Columnas por solapamiento: cada evento va al primer carril libre.
                        val tramos = eventos.mapNotNull { e -> tramo(e, d)?.let { e to it } }.sortedBy { it.second.first }
                        val finCarril = mutableListOf<Int>()
                        val carriles = tramos.map { (_, t) ->
                            val i = finCarril.indexOfFirst { it <= t.first }
                            if (i >= 0) { finCarril[i] = t.second; i } else { finCarril += t.second; finCarril.size - 1 }
                        }
                        val n = maxOf(1, finCarril.size)
                        tramos.forEachIndexed { k, (e, t) ->
                            val alto = maxOf(HORA * ((t.second - t.first) / 60f), 20.dp)
                            val tonos = tonosDe(e)
                            Box(
                                Modifier.offset(x = ancho * (carriles[k].toFloat() / n) + 1.dp, y = HORA * (t.first / 60f) + 1.dp)
                                    .width(ancho / n - 2.dp).height(alto - 2.dp)
                                    .clip(RoundedCornerShape(6.dp)).background(tonos?.fuerte ?: c.destacado)
                                    .toqueEvento(e, ver) { editar(e) }
                                    .padding(horizontal = 3.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    e.titulo, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                                    fontWeight = FontWeight.SemiBold, color = tonos?.sobreFuerte ?: c.sobreDestacado, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (d == hoy) {
                            Box(Modifier.offset(y = HORA * (ahora / 60f) - 1.dp).fillMaxWidth().height(2.dp).background(c.acento))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(e: Evento, fondo: Color, tinta: Color, ver: (Evento?) -> Unit, editar: (Evento) -> Unit) {
    Text(
        e.titulo,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
        fontWeight = FontWeight.SemiBold, color = tinta, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(fondo)
            .toqueEvento(e, ver) { editar(e) }.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

// ---------------------------------------------------------------- Mes

/**
 * Tocar un día lo elige y muestra abajo lo que tiene (eventos, pendientes con esa fecha y notas);
 * se edita desde esa lista. Si el día está vacío, además abre el selector para cargar
 * un evento, una tarea o una nota a mano en esa fecha. En la grilla los eventos solo se muestran.
 */
@Composable
private fun VistaMes(
    vm: AgendaViewModel, fecha: LocalDate, elegido: LocalDate, onElegir: (LocalDate) -> Unit,
    ver: (Evento?) -> Unit, editar: (Evento) -> Unit,
) {
    val c = LocalColores.current
    val hoy = LocalDate.now()
    val primero = fecha.withDayOfMonth(1)
    val inicio = primero.minusDays(primero.dayOfWeek.value - 1L)
    val semanas = (primero.dayOfWeek.value - 1 + primero.lengthOfMonth() + 6) / 7
    val fin = inicio.plusDays(semanas * 7L - 1)
    val eventos by remember(inicio) { vm.repo.eventos.enRangoFlow(inicio.toEpochDay(), fin.toEpochDay()) }.collectAsState(emptyList())
    val notas by remember(inicio) { vm.repo.notas.enRangoFlow(inicio.toEpochDay(), fin.toEpochDay()) }.collectAsState(emptyList())
    val pendientes by vm.pendientes.collectAsState()
    var agregarEn by remember { mutableStateOf<LocalDate?>(null) }
    val nuevo: (Tipo, LocalDate) -> Unit = { t, d ->
        agregarEn = null
        vm.editando = Edicion.nueva(t, d)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.bloque).padding(6.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom").forEach {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = c.tintaSuave, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            (0 until semanas).forEach { s ->
                Row(Modifier.fillMaxWidth()) {
                    (0 until 7).forEach { k ->
                        val d = inicio.plusDays(s * 7L + k)
                        val e = d.toEpochDay()
                        val delMes = d.month == fecha.month
                        val esHoy = d == hoy
                        val sel = d == elegido
                        val delDia = eventos.filter { it.ocupa(d) }
                        val otros = pendientes.count { it.dia == e } + notas.count { it.dia == e }
                        Column(
                            Modifier.weight(1f).height(82.dp).padding(1.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (sel) c.acentoSuave else Color.Transparent)
                                .clickable(onClickLabel = "Elegir el día") {
                                    onElegir(d)
                                    if (delDia.isEmpty() && otros == 0) agregarEn = d
                                }
                                .padding(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Box(
                                Modifier.size(24.dp).clip(CircleShape).background(if (esHoy) c.destacado else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${d.dayOfMonth}", style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (esHoy || sel) FontWeight.Bold else FontWeight.Medium,
                                    color = when {
                                        esHoy -> c.sobreDestacado
                                        delMes -> c.tinta
                                        else -> c.tintaSuave.copy(alpha = 0.6f)
                                    },
                                )
                            }
                            delDia.take(2).forEach { ev -> ChipMes(ev) }
                            val mas = (delDia.size - 2).coerceAtLeast(0)
                            if (mas > 0) Text("+$mas", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = c.tintaSuave)
                            // Pendientes y notas del día: un punto, para saber que hay algo más.
                            if (otros > 0 && mas == 0) Box(Modifier.padding(top = 1.dp).size(5.dp).clip(CircleShape).background(c.tintaSuave))
                        }
                    }
                }
            }
        }
        // Lo del día elegido
        val ep = elegido.toEpochDay()
        val delElegido = eventos.filter { it.ocupa(elegido) }
        val tareasDia = pendientes.filter { it.dia == ep }
        val notasDia = notas.filter { it.dia == ep }
        Text(
            Formato.diaLargo(elegido, hoy).replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.titleMedium, color = c.tinta,
            modifier = Modifier.padding(start = 10.dp, top = 18.dp, bottom = 4.dp),
        )
        Column(Modifier.padding(horizontal = 10.dp)) {
            if (delElegido.isEmpty() && tareasDia.isEmpty() && notasDia.isEmpty()) Vacio("Nada agendado este día.")
            delElegido.forEach { e -> FilaEvento(e, elegido, onVer = ver) { editar(e) } }
            if (tareasDia.isNotEmpty()) {
                Subtitulo("Pendientes")
                tareasDia.forEach { t -> FilaTarea(t, onCheck = { vm.marcar(t, it) }) { vm.editando = Edicion(Tipo.TAREA, t.id) } }
            }
            if (notasDia.isNotEmpty()) {
                Subtitulo("Notas")
                notasDia.forEach { n -> FilaNota(n) { vm.editando = Edicion(Tipo.NOTA, n.id) } }
            }
            Spacer(Modifier.height(12.dp))
            BotonesNuevo { t -> nuevo(t, elegido) }
        }
        Spacer(Modifier.height(24.dp))
    }
    agregarEn?.let { d -> ElegirNuevo(d, onElegir = { t -> nuevo(t, d) }, onCerrar = { agregarEn = null }) }
}

/** Evento dentro de la celda del mes: solo se muestra; se toca el día para elegirlo. */
@Composable
private fun ChipMes(e: Evento) {
    val c = LocalColores.current
    val tonos = tonosDe(e)
    Text(
        e.titulo,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
        fontWeight = FontWeight.SemiBold, color = tonos?.sobreFuerte ?: c.sobreDestacado, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(tonos?.fuerte ?: c.destacado)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
private fun Subtitulo(texto: String) {
    Text(
        texto, style = MaterialTheme.typography.titleSmall, color = LocalColores.current.tintaSuave,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
    )
}

/** Tres bloques para cargar a mano un evento, una tarea o una nota (los mismos de la barra de captura). */
@Composable
private fun BotonesNuevo(onElegir: (Tipo) -> Unit) {
    val c = LocalColores.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Tipo.EVENTO to c.bloqueEventos, Tipo.TAREA to c.bloqueTareas, Tipo.NOTA to c.bloqueNotas).forEach { (t, fondo) ->
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(16.dp)).background(fondo)
                    .clickable(onClickLabel = "Nuevo ${t.etiqueta.lowercase()}") { onElegir(t) },
                contentAlignment = Alignment.Center,
            ) {
                Text(t.etiqueta, style = MaterialTheme.typography.labelLarge, color = c.tinta, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Al tocar un día vacío: qué cargar en esa fecha. */
@Composable
private fun ElegirNuevo(d: LocalDate, onElegir: (Tipo) -> Unit, onCerrar: () -> Unit) {
    val c = LocalColores.current
    Dialog(onDismissRequest = onCerrar) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.bloque).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Agregar", style = MaterialTheme.typography.titleLarge, color = c.tinta)
                Text(
                    Formato.diaLargo(d, LocalDate.now()).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
                )
            }
            BotonesNuevo(onElegir)
            Text(
                "Cancelar", style = MaterialTheme.typography.labelLarge, color = c.tintaSuave,
                modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(10.dp)).clickable(onClick = onCerrar)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- Detalle al mantener apretado

@Composable
private fun Vistazo(e: Evento) {
    val c = LocalColores.current
    val k = Campos(e.titulo, e.lugar, e.dia, e.horaMin, e.diaFin, e.horaFinMin)
    val duracion = tramo(e, LocalDate.ofEpochDay(e.dia))?.let { (a, b) ->
        val m = b - a
        if (e.horaMin == null || (e.diaFin != null && e.diaFin != e.dia)) null
        else if (e.horaFinMin == null) null
        else if (m < 60) "Dura $m minutos" else if (m % 60 == 0) "Dura ${m / 60} h" else "Dura ${m / 60} h ${m % 60} min"
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (c.oscuro) 0.55f else 0.35f))) {
        Row(
            Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 20.dp).fillMaxWidth()
                .clip(RoundedCornerShape(22.dp)).background(c.bloque).padding(18.dp),
        ) {
            Box(Modifier.width(5.dp).height(52.dp).clip(CircleShape).background(tonosDe(e)?.fuerte ?: c.destacado))
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(e.titulo, style = MaterialTheme.typography.titleLarge, color = c.tinta)
                personaDe(e)?.let { Text("De ${it.nombre}", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave) }
                cuandoLegible(k, Tipo.EVENTO)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = c.tinta) }
                duracion?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave) }
                e.lugar?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Place, null, Modifier.size(16.dp), tint = c.tintaSuave)
                        Spacer(Modifier.width(4.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave)
                    }
                }
                if (e.calId != null) Text("Copiado en Google Calendar", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
                Text(
                    "Soltá para cerrar. Tocalo para editarlo.", style = MaterialTheme.typography.labelSmall, color = c.tintaSuave,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
