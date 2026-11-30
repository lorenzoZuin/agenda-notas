@file:OptIn(ExperimentalMaterial3Api::class)

package ar.lorenzo.agenda.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.lorenzo.agenda.data.Campos
import ar.lorenzo.agenda.data.Captura
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.data.Nota
import ar.lorenzo.agenda.data.RespuestaConsulta
import ar.lorenzo.agenda.data.Tarea
import ar.lorenzo.agenda.texto.DateParser
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Tipo
import ar.lorenzo.agenda.voz.EstadoDictado
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// ---------------------------------------------------------------- Barra de captura

@Composable
fun BarraCaptura(vm: AgendaViewModel, pedirMicrofono: (() -> Unit) -> Unit) {
    val estado by vm.dictado.estado.collectAsState()
    val foco = remember { FocusRequester() }
    val teclado = LocalSoftwareKeyboardController.current
    LaunchedEffect(vm.pedirFoco) {
        if (vm.pedirFoco > 0) {
            foco.requestFocus()
            teclado?.show()
        }
    }

    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            when (val e = estado) {
                is EstadoDictado.Escuchando -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                e.parcial.ifBlank { "Escuchando… hablá" },
                                style = MaterialTheme.typography.bodyLarge,
                                fontStyle = if (e.parcial.isBlank()) FontStyle.Italic else FontStyle.Normal,
                            )
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(progress = { 0.05f + 0.95f * e.nivel }, modifier = Modifier.fillMaxWidth())
                        }
                        TextButton(onClick = { vm.dictado.terminar() }) { Text("Listo") }
                        IconButton(onClick = { vm.dictado.detener() }) { Icon(Icons.Default.Close, "Cancelar") }
                    }
                    return@Column
                }
                is EstadoDictado.Procesando -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Pasando la voz a texto…")
                    }
                    return@Column
                }
                is EstadoDictado.Error -> Text(
                    e.mensaje, color = MaterialTheme.colorScheme.error, fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                EstadoDictado.Inactivo -> {}
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = vm.texto,
                    onValueChange = { vm.texto = it; vm.dictado.olvidarError() },
                    placeholder = { Text("Anotá, agendá o preguntá…") },
                    modifier = Modifier.weight(1f).focusRequester(foco),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { vm.enviarTexto() }),
                )
                Spacer(Modifier.width(8.dp))
                if (vm.texto.isNotBlank()) {
                    FilledIconButton(onClick = { vm.enviarTexto() }, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Default.Send, "Guardar")
                    }
                } else {
                    FilledIconButton(onClick = { pedirMicrofono { vm.dictar() } }, modifier = Modifier.size(52.dp)) {
                        Text("🎙", fontSize = 22.sp)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Tarjetas de resultado

@Composable
fun TarjetaCaptura(vm: AgendaViewModel, c: Captura) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val titulo = when (c.estado) {
                    Captura.LISTA -> when (Tipo.de(c.tipo)) {
                        Tipo.CONSULTA -> "Respuesta"
                        null -> "Guardado"
                        else -> "${Tipo.de(c.tipo)!!.etiqueta} guardado" + if (Tipo.de(c.tipo) == Tipo.NOTA || Tipo.de(c.tipo) == Tipo.TAREA) "a" else ""
                    }
                    Captura.ERROR -> "No pude procesarlo"
                    else -> "Interpretando…"
                }
                if (c.estado == Captura.PENDIENTE || c.estado == Captura.PROCESANDO) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(titulo, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (c.estado == Captura.LISTA && !c.conIA) Text("sin IA", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                IconButton(onClick = { vm.descartar(c) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Close, "Cerrar", Modifier.size(18.dp))
                }
            }
            Text("“${c.texto}”", fontStyle = FontStyle.Italic, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)

            when (c.estado) {
                Captura.LISTA -> {
                    val tipo = Tipo.de(c.tipo)
                    if (tipo == Tipo.CONSULTA) {
                        Respuesta(vm, c)
                    } else {
                        var campos by remember(c.id, c.refId, c.tipo) { mutableStateOf<Campos?>(null) }
                        LaunchedEffect(c.id, c.refId, c.tipo) { campos = vm.campos(tipo, c.refId) }
                        campos?.let { Text(resumen(tipo, it), fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp)) }
                        c.aviso?.let { Text("⚠ $it", color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(Tipo.EVENTO, Tipo.TAREA, Tipo.NOTA).forEach { t ->
                                FilterChip(selected = t == tipo, onClick = { vm.convertir(c, t) }, label = { Text(t.etiqueta) })
                            }
                            if (tipo != null && c.refId != null) {
                                AssistChip(onClick = { vm.editando = Edicion(tipo, c.refId) }, label = { Text("Editar") })
                            }
                            AssistChip(onClick = { vm.deshacer(c) }, label = { Text("Deshacer") })
                        }
                    }
                }
                Captura.ERROR -> {
                    c.aviso?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
                    TextButton(onClick = { vm.reintentar(c) }) { Text("Reintentar") }
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun Respuesta(vm: AgendaViewModel, c: Captura) {
    var r by remember(c.id) { mutableStateOf<Pair<String, RespuestaConsulta>?>(null) }
    LaunchedEffect(c.id) { r = vm.responder(c) }
    val (titulo, resp) = r ?: return
    Column(Modifier.padding(top = 6.dp, end = 10.dp)) {
        Text(titulo, style = MaterialTheme.typography.labelLarge)
        if (resp.vacia) Text("No tenés nada.", modifier = Modifier.padding(top = 2.dp))
        resp.eventos.forEach { e ->
            Text(
                "• ${Formato.dia(LocalDate.ofEpochDay(e.dia))}${Formato.hora(e.horaMin)?.let { " $it" } ?: ""} — ${e.titulo}" +
                    (e.lugar?.let { " ($it)" } ?: ""),
                modifier = Modifier.clickable { vm.editando = Edicion(Tipo.EVENTO, e.id) }.padding(vertical = 2.dp),
            )
        }
        if (resp.tareas.isNotEmpty()) Text("Tareas pendientes", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        resp.tareas.forEach { t ->
            Text(
                "☐ ${t.texto}" + (t.dia?.let { " · ${Formato.dia(LocalDate.ofEpochDay(it))}" } ?: ""),
                modifier = Modifier.clickable { vm.editando = Edicion(Tipo.TAREA, t.id) }.padding(vertical = 2.dp),
            )
        }
        if (resp.notas.isNotEmpty()) Text("Notas", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        resp.notas.forEach { n ->
            Text("✎ ${n.texto}", modifier = Modifier.clickable { vm.editando = Edicion(Tipo.NOTA, n.id) }.padding(vertical = 2.dp))
        }
    }
}

fun resumen(tipo: Tipo?, c: Campos): String {
    val partes = mutableListOf(c.texto)
    val dia = c.dia?.let { LocalDate.ofEpochDay(it) }
    val cuando = buildString {
        if (dia != null) append(Formato.dia(dia))
        Formato.hora(c.horaMin)?.let { append(" ").append(it) }
        val fin = c.diaFin?.let { LocalDate.ofEpochDay(it) }
        if (fin != null && fin != dia) append(" → ").append(Formato.dia(fin))
        Formato.hora(c.horaFinMin)?.let { append(if (fin != null && fin != dia) " " else " → ").append(it) }
    }.trim()
    if (cuando.isNotEmpty()) partes += cuando
    else if (tipo == Tipo.TAREA) partes += "sin fecha"
    c.lugar?.let { partes += "📍 $it" }
    return partes.joinToString(" · ")
}

// ---------------------------------------------------------------- Filas

@Composable
fun Seccion(titulo: String, extra: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
        Text(titulo, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        extra?.let {
            Spacer(Modifier.width(8.dp))
            Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
fun Vacio(texto: String) {
    Text(texto, color = MaterialTheme.colorScheme.outline, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
fun FilaEvento(e: Evento, dia: LocalDate?, onClick: () -> Unit) {
    val inicio = LocalDate.ofEpochDay(e.dia)
    val fin = e.diaFin?.let { LocalDate.ofEpochDay(it) }
    val hora = when {
        dia != null && inicio.isBefore(dia) -> "sigue"
        e.horaMin != null -> Formato.hora(e.horaMin)!!
        else -> "todo el día"
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.widthIn(min = 64.dp).padding(end = 10.dp)) {
            Text(hora, fontWeight = FontWeight.SemiBold, fontSize = if (hora.length > 5) 12.sp else 15.sp)
            if (e.horaFinMin != null && (fin == null || fin == inicio)) Text(Formato.hora(e.horaFinMin)!!, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
        }
        Column(Modifier.weight(1f)) {
            Text(e.titulo, style = MaterialTheme.typography.bodyLarge)
            val detalle = listOfNotNull(
                e.lugar?.let { "📍 $it" },
                if (fin != null && fin != inicio) "hasta ${Formato.dia(fin)}" + (Formato.hora(e.horaFinMin)?.let { " $it" } ?: "") else null,
            ).joinToString(" · ")
            if (detalle.isNotEmpty()) Text(detalle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FilaTarea(t: Tarea, onCheck: (Boolean) -> Unit, onClick: () -> Unit) {
    val hoy = LocalDate.now()
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = t.hecha, onCheckedChange = onCheck)
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                t.texto,
                style = MaterialTheme.typography.bodyLarge,
                color = if (t.hecha) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            val f = t.dia?.let { LocalDate.ofEpochDay(it) }
            val detalle = listOfNotNull(
                f?.let { if (!t.hecha && it.isBefore(hoy)) "Vencida · ${Formato.dia(it)}" else Formato.dia(it) },
                t.lugar?.let { "📍 $it" },
            ).joinToString(" · ")
            if (detalle.isNotEmpty()) Text(
                detalle, fontSize = 13.sp,
                color = if (f != null && !t.hecha && f.isBefore(hoy)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun FilaNota(n: Nota, onClick: () -> Unit) {
    val hora = Instant.ofEpochMilli(n.creadaEn).atZone(ZoneId.systemDefault()).toLocalTime()
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(Formato.hora(hora.hour * 60 + hora.minute)!!, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.widthIn(min = 64.dp).padding(end = 10.dp, top = 2.dp))
        Column(Modifier.weight(1f)) {
            Text(n.texto, style = MaterialTheme.typography.bodyLarge)
            n.lugar?.let { Text("📍 $it", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

// ---------------------------------------------------------------- Editor

@Composable
fun Editor(vm: AgendaViewModel, e: Edicion) {
    var cargado by remember(e) { mutableStateOf(false) }
    var tipo by remember(e) { mutableStateOf(e.tipo) }
    var texto by remember(e) { mutableStateOf("") }
    var lugar by remember(e) { mutableStateOf("") }
    var cuando by remember(e) { mutableStateOf("") }
    LaunchedEffect(e) {
        vm.campos(e.tipo, e.id)?.let { c ->
            texto = c.texto
            lugar = c.lugar ?: ""
            val d = c.dia?.let { LocalDate.ofEpochDay(it) }
            val f = c.diaFin?.let { LocalDate.ofEpochDay(it) }
            cuando = Formato.cuandoTexto(d, c.horaMin, f, c.horaFinMin)
        }
        cargado = true
    }
    val hoy = LocalDate.now()
    val leido = remember(cuando) { DateParser.parse(cuando, hoy) }
    val vistaPrevia = when {
        cuando.isBlank() -> if (tipo == Tipo.TAREA) "Sin fecha límite" else "Sin fecha: hoy"
        leido.fecha == null && leido.hora == null -> "No entendí la fecha"
        else -> resumen(tipo, Campos("", null, leido.fecha?.toEpochDay(), leido.horaMin, leido.fechaFin?.toEpochDay(), leido.horaFinMin))
            .removePrefix(" · ")
    }

    AlertDialog(
        onDismissRequest = { vm.editando = null },
        title = { Text("Editar") },
        text = {
            if (cargado) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Tipo.EVENTO, Tipo.TAREA, Tipo.NOTA).forEach { t ->
                        FilterChip(selected = tipo == t, onClick = { tipo = t }, label = { Text(t.etiqueta) })
                    }
                }
                OutlinedTextField(texto, { texto = it }, label = { Text(if (tipo == Tipo.EVENTO) "Título" else "Texto") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lugar, { lugar = it }, label = { Text("Lugar (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    cuando, { cuando = it },
                    label = { Text("Cuándo") },
                    placeholder = { Text("ej. mañana de 10 a 11") },
                    supportingText = { Text(vistaPrevia) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = cargado && texto.isNotBlank(), onClick = {
                val c = Campos(
                    texto = texto.trim(),
                    lugar = lugar.trim().ifEmpty { null },
                    dia = leido.fecha?.toEpochDay(),
                    horaMin = leido.horaMin,
                    diaFin = leido.fechaFin?.toEpochDay(),
                    horaFinMin = leido.horaFinMin,
                )
                vm.guardarEdicion(e, tipo, c)
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.borrar(e) }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = { vm.editando = null }) { Text("Cancelar") }
            }
        },
    )
}
