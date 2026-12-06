@file:OptIn(ExperimentalMaterial3Api::class)

package ar.lorenzo.agenda.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.lorenzo.agenda.R
import ar.lorenzo.agenda.data.Campos
import ar.lorenzo.agenda.data.Captura
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.data.Nota
import ar.lorenzo.agenda.data.RespuestaConsulta
import ar.lorenzo.agenda.data.Tarea
import ar.lorenzo.agenda.texto.DateParser
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Tipo
import ar.lorenzo.agenda.texto.Personas
import ar.lorenzo.agenda.voz.EstadoDictado
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val TIPOS = listOf(Tipo.EVENTO, Tipo.TAREA, Tipo.NOTA)

// ---------------------------------------------------------------- Barra de captura

@Composable
fun BarraCaptura(vm: AgendaViewModel, pedirMicrofono: (() -> Unit) -> Unit) {
    val c = LocalColores.current
    val estado by vm.dictado.estado.collectAsState()
    val foco = remember { FocusRequester() }
    val teclado = LocalSoftwareKeyboardController.current
    var menuNuevo by remember { mutableStateOf(false) }
    LaunchedEffect(vm.pedirFoco) {
        if (vm.pedirFoco > 0) {
            foco.requestFocus()
            teclado?.show()
        }
    }

    Column(Modifier.fillMaxWidth().background(c.fondo)) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
            when (val e = estado) {
                is EstadoDictado.Escuchando -> {
                    Text(
                        e.parcial.ifBlank { "Te escucho…" },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (e.parcial.isBlank()) c.tintaSuave else c.tinta,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ondas(e.nivel, Modifier.weight(1f))
                        TextButton(onClick = { vm.dictado.detener() }) { Text("Cancelar", color = c.tintaSuave) }
                        Button(onClick = { vm.dictado.terminar() }) { Text("Listo") }
                    }
                    return@Column
                }
                is EstadoDictado.Procesando -> {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 52.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.acento)
                        Spacer(Modifier.width(12.dp))
                        Text("Pasando la voz a texto", style = MaterialTheme.typography.bodyLarge, color = c.tintaSuave)
                    }
                    return@Column
                }
                is EstadoDictado.Error -> Text(
                    e.mensaje, color = c.alerta, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 6.dp, start = 4.dp),
                )
                EstadoDictado.Inactivo -> {}
            }
            val escribiendo = vm.texto.isNotBlank()
            // Carga a mano, sin IA: abre el editor del tipo elegido.
            if (menuNuevo && !escribiendo) Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    Triple(Tipo.EVENTO, c.bloqueEventos, c.tinta),
                    Triple(Tipo.TAREA, c.bloqueTareas, c.tinta),
                    Triple(Tipo.NOTA, c.bloqueNotas, c.tinta),
                ).forEach { (t, fondo, tinta) ->
                    Box(
                        Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(16.dp)).background(fondo)
                            .clickable(onClickLabel = "Nuevo ${t.etiqueta.lowercase()}") {
                                menuNuevo = false
                                val dia = vm.dia.value
                                vm.editando = Edicion.nueva(t, dia.takeIf { it != LocalDate.now() && t != Tipo.TAREA })
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t.etiqueta, style = MaterialTheme.typography.labelLarge, color = tinta, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                val forma = RoundedCornerShape(18.dp)
                Box(
                    Modifier.weight(1f).heightIn(min = 52.dp).clip(forma).background(c.bloque)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (vm.texto.isEmpty()) Text("Anotá, agendá o preguntá", style = MaterialTheme.typography.bodyLarge, color = c.tintaSuave)
                    BasicTextField(
                        value = vm.texto,
                        onValueChange = { vm.texto = it; vm.dictado.olvidarError() },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.tinta),
                        cursorBrush = SolidColor(c.acento),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { vm.enviarTexto() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(foco),
                    )
                }
                Spacer(Modifier.width(10.dp))
                if (!escribiendo) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(18.dp))
                            .background(if (menuNuevo) c.acentoSuave else c.bloque)
                            .clickable(onClickLabel = if (menuNuevo) "Cerrar" else "Cargar a mano") { menuNuevo = !menuNuevo },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (menuNuevo) Icons.Default.Close else Icons.Default.Add,
                            if (menuNuevo) "Cerrar" else "Cargar evento, tarea o nota",
                            tint = if (menuNuevo) c.acento else c.tinta, modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(c.acento)
                        .clickable(onClickLabel = if (escribiendo) "Guardar" else "Dictar") {
                            if (escribiendo) vm.enviarTexto() else pedirMicrofono { vm.dictar() }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (escribiendo) Icon(Icons.Default.Send, "Guardar", tint = c.sobreAcento)
                    else Icon(painterResource(R.drawable.ic_mic), "Dictar", tint = c.sobreAcento, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

/** Cinco barras que siguen el volumen de la voz: muestran que el micrófono te está oyendo. */
@Composable
private fun Ondas(nivel: Float, modifier: Modifier = Modifier) {
    val c = LocalColores.current
    val n by animateFloatAsState(nivel, label = "nivel")
    Row(modifier.height(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        listOf(0.45f, 0.75f, 1f, 0.75f, 0.45f).forEach { k ->
            Box(Modifier.width(5.dp).height((6 + 22 * n * k).dp).clip(CircleShape).background(c.acento))
        }
    }
}

// ---------------------------------------------------------------- Tarjetas de resultado

@Composable
fun TarjetaCaptura(vm: AgendaViewModel, cap: Captura) {
    val c = LocalColores.current
    val tipo = Tipo.de(cap.tipo)
    val lista = cap.estado == Captura.LISTA
    val error = cap.estado == Captura.ERROR
    val barra = when {
        error -> c.alerta
        lista -> c.acento
        else -> c.regla
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(MaterialTheme.shapes.large).background(c.bloque)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(barra))
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val titulo = when {
                    error -> "No se pudo interpretar"
                    !lista -> "Interpretando lo que dijiste"
                    tipo == Tipo.EVENTO -> "Guardado en la agenda"
                    tipo == Tipo.TAREA -> "Guardado en tareas"
                    tipo == Tipo.NOTA -> "Guardado en notas"
                    else -> "Tu consulta"
                }
                Text(titulo, style = MaterialTheme.typography.labelLarge, color = c.tintaSuave, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.descartar(cap) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Close, "Cerrar", Modifier.size(18.dp), tint = c.tintaSuave)
                }
            }
            when {
                error -> {
                    Text("“${cap.texto}”", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
                    cap.aviso?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.alerta) }
                    TextButton(onClick = { vm.reintentar(cap) }) { Text("Reintentar") }
                }
                !lista -> {
                    Text("“${cap.texto}”", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = c.tinta)
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth().padding(top = 10.dp, end = 10.dp).height(2.dp),
                        color = c.acento, trackColor = c.regla,
                    )
                }
                tipo == Tipo.CONSULTA -> Respuesta(vm, cap)
                else -> Guardado(vm, cap, tipo)
            }
        }
    }
}

@Composable
private fun Guardado(vm: AgendaViewModel, cap: Captura, tipo: Tipo?) {
    val c = LocalColores.current
    var campos by remember(cap.id, cap.refId, cap.tipo) { mutableStateOf<Campos?>(null) }
    LaunchedEffect(cap.id, cap.refId, cap.tipo) { campos = vm.campos(tipo, cap.refId) }
    campos?.let { k ->
        Text(k.texto, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = c.tinta)
        cuandoLegible(k, tipo)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.tinta) }
        k.lugar?.let { Linea(Icons.Default.Place, it) }
        k.persona?.let { id -> LocalPersonas.current[id] }?.let { Text("De ${it.nombre}", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave) }
    }
    cap.aviso?.let { aviso ->
        Row(Modifier.padding(top = 6.dp, end = 10.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Warning, null, Modifier.padding(top = 2.dp).size(16.dp), tint = c.alerta)
            Spacer(Modifier.width(6.dp))
            Text(aviso, style = MaterialTheme.typography.bodySmall, color = c.alerta)
        }
    }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Segmentado(TIPOS, tipo) { vm.convertir(cap, it) }
        Spacer(Modifier.weight(1f))
        val ref = cap.refId
        if (tipo != null && ref != null) {
            TextButton(onClick = { vm.editando = Edicion(tipo, ref) }) { Text("Editar") }
        }
        TextButton(onClick = { vm.deshacer(cap) }) { Text("Deshacer", color = c.tintaSuave) }
    }
    if (!cap.conIA) Text("Clasificado sin IA", style = MaterialTheme.typography.labelSmall, color = c.tintaSuave)
}

@Composable
private fun Respuesta(vm: AgendaViewModel, cap: Captura) {
    val c = LocalColores.current
    var r by remember(cap.id) { mutableStateOf<Pair<String, RespuestaConsulta>?>(null) }
    LaunchedEffect(cap.id) { r = vm.responder(cap) }
    val par = r ?: return
    val titulo = par.first
    val resp = par.second
    val variosDias = resp.eventos.map { it.dia }.distinct().size > 1
    Column(Modifier.padding(end = 10.dp)) {
        Text(titulo, style = MaterialTheme.typography.titleMedium, color = c.tinta)
        resp.texto?.let {
            Text(
                it, style = MaterialTheme.typography.bodyLarge, color = c.tinta,
                modifier = Modifier.padding(top = 4.dp, bottom = if (resp.vacia) 0.dp else 4.dp),
            )
        }
        if (resp.vacia && resp.texto == null) Text("No tenés nada anotado.", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave)
        resp.eventos.forEachIndexed { i, e ->
            if (variosDias && (i == 0 || resp.eventos[i - 1].dia != e.dia)) {
                Text(
                    Formato.dia(LocalDate.ofEpochDay(e.dia)), style = MaterialTheme.typography.labelLarge, color = c.acento,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(Modifier.fillMaxWidth().clickable { vm.editando = Edicion(Tipo.EVENTO, e.id) }.padding(vertical = 3.dp)) {
                Text(Formato.hora(e.horaMin) ?: "", style = EstiloHora.copy(fontSize = 15.sp), modifier = Modifier.width(52.dp))
                Column {
                    Text(e.titulo, style = MaterialTheme.typography.bodyMedium)
                    e.lugar?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave) }
                }
            }
        }
        if (resp.tareas.isNotEmpty()) {
            Text("Pendientes", style = MaterialTheme.typography.labelLarge, color = c.acento, modifier = Modifier.padding(top = 8.dp))
        }
        resp.tareas.forEach { t ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.editando = Edicion(Tipo.TAREA, t.id) }.padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).border(1.5.dp, c.acento, CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(t.texto, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                t.dia?.let { Text(Formato.dia(LocalDate.ofEpochDay(it)), style = MaterialTheme.typography.bodySmall, color = c.tintaSuave) }
            }
        }
        if (resp.notas.isNotEmpty()) {
            Text("Notas", style = MaterialTheme.typography.labelLarge, color = c.acento, modifier = Modifier.padding(top = 8.dp))
        }
        resp.notas.forEach { n ->
            Text(
                n.texto, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().clickable { vm.editando = Edicion(Tipo.NOTA, n.id) }.padding(vertical = 3.dp),
            )
        }
    }
}

/** "Lunes 1 dic, de 10:00 a 11:00", "Del lunes 1 dic al viernes 5 dic", "Sin fecha límite". */
fun cuandoLegible(k: Campos, tipo: Tipo?): String? {
    val dia = k.dia?.let { LocalDate.ofEpochDay(it) }
    val fin = k.diaFin?.let { LocalDate.ofEpochDay(it) }
    val h1 = Formato.hora(k.horaMin)
    val h2 = Formato.hora(k.horaFinMin)
    if (dia == null) return when {
        h1 != null && h2 != null -> "De $h1 a $h2"
        h1 != null -> "A las $h1"
        tipo == Tipo.TAREA -> "Sin fecha límite"
        else -> null
    }
    val d = Formato.dia(dia)
    return when {
        fin != null && fin != dia && h1 == null -> "Del ${d.lowercase()} al ${Formato.dia(fin).lowercase()}"
        fin != null && fin != dia -> "$d, de $h1 al ${Formato.dia(fin).lowercase()}${h2?.let { " $it" } ?: ""}"
        h1 != null && h2 != null -> "$d, de $h1 a $h2"
        h1 != null -> "$d, $h1"
        tipo == Tipo.TAREA -> "Para el ${d.lowercase()}"
        else -> d
    }
}

/** Selector de tipo como una sola pieza, para que se lea como "una de tres". */
@Composable
fun Segmentado(opciones: List<Tipo>, elegido: Tipo?, onElegir: (Tipo) -> Unit) {
    val c = LocalColores.current
    val forma = RoundedCornerShape(18.dp)
    Row(Modifier.clip(forma).border(1.dp, c.regla, forma)) {
        opciones.forEach { t ->
            val sel = t == elegido
            Box(
                Modifier.background(if (sel) c.acentoSuave else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onElegir(t) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    t.etiqueta, style = MaterialTheme.typography.labelMedium,
                    color = if (sel) c.acento else c.tintaSuave,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun Linea(icono: ImageVector, texto: String) {
    val c = LocalColores.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        Icon(icono, null, Modifier.size(15.dp), tint = c.tintaSuave)
        Spacer(Modifier.width(4.dp))
        Text(texto, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- Encabezados y vacíos

@Composable
fun Seccion(titulo: String, extra: String? = null) {
    val c = LocalColores.current
    Row(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(titulo, style = MaterialTheme.typography.titleMedium, color = c.tinta)
        extra?.let {
            Spacer(Modifier.width(8.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = c.tintaSuave, modifier = Modifier.padding(bottom = 2.dp))
        }
    }
}

@Composable
fun Vacio(texto: String) {
    Text(
        texto, style = MaterialTheme.typography.bodyMedium, color = LocalColores.current.tintaSuave,
        modifier = Modifier.padding(vertical = 6.dp),
    )
}

// ---------------------------------------------------------------- Filas

/**
 * Evento colgado de la línea de tiempo: hora a la izquierda, riel vertical con un punto, detalle a la derecha.
 * [destacado] pinta el punto en bronce (lo próximo o lo que está pasando).
 */
@Composable
fun FilaEvento(
    e: Evento, dia: LocalDate?, destacado: Boolean = false, onVer: ((Evento?) -> Unit)? = null, onClick: () -> Unit,
) {
    val c = LocalColores.current
    val inicio = LocalDate.ofEpochDay(e.dia)
    val fin = e.diaFin?.let { LocalDate.ofEpochDay(it) }
    val continua = dia != null && inicio.isBefore(dia)
    val h1 = Formato.hora(e.horaMin)
    val h2 = Formato.hora(e.horaFinMin)
    val toque = if (onVer != null) Modifier.toqueEvento(e, onVer, onClick) else Modifier.clickable(onClick = onClick)
    val persona = personaDe(e)
    val tonos = tonosDe(e)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).then(toque)) {
        Column(Modifier.width(58.dp).padding(top = 12.dp)) {
            when {
                continua -> Text("Sigue", style = MaterialTheme.typography.labelMedium, color = c.tintaSuave)
                h1 != null -> {
                    Text(h1, style = EstiloHora, color = c.tinta)
                    if (h2 != null && (fin == null || fin == inicio)) {
                        Text(h2, style = EstiloHora.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = c.tintaSuave)
                    }
                }
                else -> Text("Todo\nel día", style = MaterialTheme.typography.labelSmall, color = c.tintaSuave)
            }
        }
        Box(Modifier.width(18.dp).fillMaxHeight()) {
            Box(Modifier.align(Alignment.TopCenter).width(2.dp).fillMaxHeight().background(c.regla))
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 17.dp).size(if (destacado) 12.dp else 9.dp)
                    .clip(CircleShape).background(tonos?.fuerte ?: c.acento)
            )
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 10.dp, bottom = 14.dp)) {
            Text(e.titulo, style = MaterialTheme.typography.bodyLarge, color = c.tinta)
            persona?.let { Text("De ${it.nombre}", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave) }
            e.lugar?.let { Linea(Icons.Default.Place, it) }
            if (fin != null && fin != inicio) {
                Text(
                    "Hasta el ${Formato.dia(fin).lowercase()}" + (h2?.let { ", $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = c.tintaSuave,
                )
            }
        }
    }
}

@Composable
fun FilaTarea(t: Tarea, onCheck: (Boolean) -> Unit, onClick: () -> Unit) {
    val c = LocalColores.current
    val hoy = LocalDate.now()
    val f = t.dia?.let { LocalDate.ofEpochDay(it) }
    val vencida = f != null && !t.hecha && f.isBefore(hoy)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = 1.dp).size(24.dp).clip(CircleShape)
                .background(if (t.hecha) c.acento else Color.Transparent)
                .border(2.dp, if (vencida) c.alerta else c.acento, CircleShape)
                .toggleable(value = t.hecha, role = Role.Checkbox, onValueChange = onCheck),
            contentAlignment = Alignment.Center,
        ) {
            if (t.hecha) Icon(Icons.Default.Check, "Hecha", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                t.texto,
                style = MaterialTheme.typography.bodyLarge,
                color = if (t.hecha) c.tintaSuave else c.tinta,
                textDecoration = if (t.hecha) TextDecoration.LineThrough else null,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            if (f != null) Text(
                when {
                    vencida -> "Vencida: era para el ${Formato.dia(f).lowercase()}"
                    f == hoy -> "Para hoy"
                    else -> "Para el ${Formato.dia(f).lowercase()}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (vencida) c.alerta else c.tintaSuave,
            )
            t.lugar?.let { Linea(Icons.Default.Place, it) }
        }
    }
}

@Composable
fun FilaNota(n: Nota, onClick: () -> Unit) {
    val c = LocalColores.current
    val hora = Instant.ofEpochMilli(n.creadaEn).atZone(ZoneId.systemDefault()).toLocalTime()
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp)) {
        Text(
            Formato.hora(hora.hour * 60 + hora.minute) ?: "",
            style = EstiloHora.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium), color = c.tintaSuave,
            modifier = Modifier.width(58.dp).padding(top = 2.dp),
        )
        Column(Modifier.weight(1f).padding(start = 28.dp)) {
            Text(n.texto, style = MaterialTheme.typography.bodyLarge, color = c.tinta)
            n.lugar?.let { Linea(Icons.Default.Place, it) }
        }
    }
}

// ---------------------------------------------------------------- Editor

@Composable
fun Editor(vm: AgendaViewModel, e: Edicion) {
    val c = LocalColores.current
    var cargado by remember(e) { mutableStateOf(false) }
    var tipo by remember(e) { mutableStateOf(e.tipo) }
    var texto by remember(e) { mutableStateOf("") }
    var lugar by remember(e) { mutableStateOf("") }
    var cuando by remember(e) { mutableStateOf("") }
    // De quién es el evento. Mientras no se elija a mano, sale de lo que nombra el título.
    var persona by remember(e) { mutableStateOf<Long?>(null) }
    var personaElegida by remember(e) { mutableStateOf(false) }
    val focoTexto = remember(e) { FocusRequester() }
    val tecladoEditor = LocalSoftwareKeyboardController.current
    LaunchedEffect(e) {
        if (e.esNueva && e.dia != null) cuando = Formato.cuandoTexto(e.dia, null, null, null)
        if (!e.esNueva) vm.campos(e.tipo, e.id)?.let { k ->
            texto = k.texto
            lugar = k.lugar ?: ""
            persona = k.persona
            personaElegida = true
            cuando = Formato.cuandoTexto(
                k.dia?.let { LocalDate.ofEpochDay(it) }, k.horaMin, k.diaFin?.let { LocalDate.ofEpochDay(it) }, k.horaFinMin,
            )
        }
        cargado = true
    }
    val leido = remember(cuando) { DateParser.parse(cuando, LocalDate.now()) }
    val deQuien = if (personaElegida) persona else Personas.detectar(texto, vm.personas)?.id
    val entendido = Campos("", null, leido.fecha?.toEpochDay(), leido.horaMin, leido.fechaFin?.toEpochDay(), leido.horaFinMin)
    val vistaPrevia = when {
        cuando.isBlank() -> when (tipo) {
            Tipo.TAREA -> "Sin fecha límite"
            Tipo.EVENTO -> "Sin fecha: queda para hoy"
            else -> "Queda en las notas de hoy"
        }
        leido.fecha == null && leido.hora == null -> "No entendí la fecha. Probá con «mañana a las 10»."
        else -> "Entendí: " + (cuandoLegible(entendido, tipo) ?: "")
    }

    AlertDialog(
        onDismissRequest = { vm.editando = null },
        containerColor = c.bloque,
        title = {
            val titulo = when {
                !e.esNueva -> "Editar"
                tipo == Tipo.TAREA -> "Nueva tarea"
                tipo == Tipo.NOTA -> "Nueva nota"
                else -> "Nuevo evento"
            }
            Text(titulo, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            if (cargado) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Segmentado(TIPOS, tipo) { tipo = it }
                OutlinedTextField(
                    texto, { texto = it }, label = { Text(if (tipo == Tipo.EVENTO) "Título" else "Texto") },
                    modifier = Modifier.fillMaxWidth().focusRequester(focoTexto),
                )
                // Al agregar desde el widget, el cursor queda listo en el texto.
                if (e.esNueva) LaunchedEffect(Unit) {
                    runCatching { focoTexto.requestFocus() }
                    tecladoEditor?.show()
                }
                OutlinedTextField(
                    lugar, { lugar = it }, label = { Text("Lugar") }, placeholder = { Text("Opcional") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    cuando, { cuando = it },
                    label = { Text("Cuándo") },
                    placeholder = { Text("mañana de 10 a 11") },
                    supportingText = { Text(vistaPrevia) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (tipo == Tipo.EVENTO && vm.personas.isNotEmpty()) {
                    ElegirPersona(vm.personas, deQuien) {
                        persona = it
                        personaElegida = true
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = cargado && texto.isNotBlank(), onClick = {
                vm.guardarEdicion(
                    e, tipo,
                    Campos(
                        texto = texto.trim(), lugar = lugar.trim().ifEmpty { null },
                        dia = leido.fecha?.toEpochDay(), horaMin = leido.horaMin,
                        diaFin = leido.fechaFin?.toEpochDay(), horaFinMin = leido.horaFinMin,
                        persona = if (tipo == Tipo.EVENTO) deQuien else null,
                    ),
                )
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (!e.esNueva) TextButton(onClick = { vm.borrar(e) }) { Text("Borrar", color = c.alerta) }
                TextButton(onClick = { vm.editando = null }) { Text("Cancelar", color = c.tintaSuave) }
            }
        },
    )
}
