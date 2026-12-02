@file:OptIn(ExperimentalMaterial3Api::class)

package ar.lorenzo.agenda.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.app.TimePickerDialog
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.lorenzo.agenda.cal.Calendario
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.diag.CASOS
import ar.lorenzo.agenda.ia.EstadoModelo
import ar.lorenzo.agenda.proc.Resumenes
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Tipo
import java.time.LocalDate
import java.time.LocalTime

private val MARGEN = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp)

private val MESES = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)

/** El evento a resaltar: el que está pasando o el próximo de hoy. */
private fun destacadoDeHoy(eventos: List<Evento>, dia: LocalDate): Long? {
    if (dia != LocalDate.now()) return null
    val ahora = LocalTime.now().let { it.hour * 60 + it.minute }
    return eventos.firstOrNull { e ->
        val h = e.horaMin ?: return@firstOrNull false
        (e.horaFinMin ?: (h + 60)) > ahora && e.dia == dia.toEpochDay()
    }?.id
}

// ---------------------------------------------------------------- Hoy

/** La hoja del día: el número grande, como en una agenda de papel. */
@Composable
private fun EncabezadoDia(vm: AgendaViewModel, dia: LocalDate, hoy: LocalDate) {
    val c = LocalColores.current
    val relativo = when (dia) {
        hoy -> "Hoy"
        hoy.plusDays(1) -> "Mañana"
        hoy.minusDays(1) -> "Ayer"
        else -> null
    }
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text("${dia.dayOfMonth}", style = MaterialTheme.typography.displayLarge, color = c.pino)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(bottom = 8.dp)) {
            if (relativo != null) Text(relativo, style = MaterialTheme.typography.labelLarge, color = c.bronce)
            Text(
                Formato.nombreDia(dia.dayOfWeek).replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.headlineSmall, color = c.tinta,
            )
            Text("${MESES[dia.monthValue - 1]} ${dia.year}", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave)
        }
        Row(Modifier.padding(bottom = 6.dp)) {
            IconButton(onClick = { vm.irA(dia.minusDays(1)) }) { Icon(Icons.Default.KeyboardArrowLeft, "Día anterior", tint = c.tinta) }
            IconButton(onClick = { vm.irA(dia.plusDays(1)) }) { Icon(Icons.Default.KeyboardArrowRight, "Día siguiente", tint = c.tinta) }
        }
    }
    if (dia != hoy) {
        TextButton(onClick = { vm.irA(hoy) }, contentPadding = PaddingValues(0.dp)) { Text("Volver a hoy") }
    }
    Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(1.dp).background(c.regla))
}

@Composable
fun PantallaHoy(vm: AgendaViewModel) {
    val dia by vm.dia.collectAsState()
    val eventos by vm.eventosDia.collectAsState()
    val notas by vm.notasDia.collectAsState()
    val pendientes by vm.pendientes.collectAsState()
    val recientes by vm.recientes.collectAsState()
    val hoy = LocalDate.now()
    val esHoy = dia == hoy
    val tareas = pendientes.filter { t ->
        if (esHoy) t.dia == null || t.dia <= hoy.toEpochDay() else t.dia == dia.toEpochDay()
    }
    val destacado = destacadoDeHoy(eventos, dia)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = MARGEN) {
        item { EncabezadoDia(vm, dia, hoy) }
        items(recientes, key = { "c${it.id}" }) { cap ->
            Box(Modifier.padding(top = 12.dp)) { TarjetaCaptura(vm, cap) }
        }
        item { Seccion("Agenda", if (eventos.isNotEmpty()) "${eventos.size}" else null) }
        if (eventos.isEmpty()) item { Vacio("Nada agendado. Dictá algo como «turno el jueves a las 10».") }
        items(eventos, key = { "e${it.id}" }) { e ->
            FilaEvento(e, dia, destacado = e.id == destacado) { vm.editando = Edicion(Tipo.EVENTO, e.id) }
        }
        item { Seccion("Pendientes", if (tareas.isNotEmpty()) "${tareas.size}" else null) }
        if (tareas.isEmpty()) item { Vacio(if (esHoy) "No tenés nada pendiente." else "Nada para este día.") }
        items(tareas, key = { "t${it.id}" }) { t ->
            FilaTarea(t, onCheck = { vm.marcar(t, it) }) { vm.editando = Edicion(Tipo.TAREA, t.id) }
        }
        item { Seccion("Notas") }
        if (notas.isEmpty()) item { Vacio(if (esHoy) "Lo que anotes hoy aparece acá." else "Sin notas este día.") }
        items(notas, key = { "n${it.id}" }) { n ->
            FilaNota(n) { vm.editando = Edicion(Tipo.NOTA, n.id) }
        }
    }
}

// ---------------------------------------------------------------- Tareas

@Composable
fun PantallaTareas(vm: AgendaViewModel) {
    val c = LocalColores.current
    val pendientes by vm.pendientes.collectAsState()
    val hechas by vm.hechas.collectAsState()
    var verHechas by remember { mutableStateOf(false) }
    val hoy = LocalDate.now().toEpochDay()
    val grupos = listOf(
        "Vencidas" to pendientes.filter { it.dia != null && it.dia < hoy },
        "Para hoy" to pendientes.filter { it.dia == hoy },
        "Más adelante" to pendientes.filter { it.dia != null && it.dia > hoy },
        "Sin fecha" to pendientes.filter { it.dia == null },
    ).filter { it.second.isNotEmpty() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = MARGEN) {
        item {
            Text("Tareas", style = MaterialTheme.typography.displayLarge.copy(fontSize = 44.sp, lineHeight = 48.sp), color = c.pino)
            Text(
                if (pendientes.isEmpty()) "Nada pendiente." else "${pendientes.size} pendiente${if (pendientes.size == 1) "" else "s"}",
                style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
            )
        }
        grupos.forEach { (titulo, lista) ->
            item { Seccion(titulo, "${lista.size}") }
            items(lista, key = { "t${it.id}" }) { t ->
                FilaTarea(t, onCheck = { vm.marcar(t, it) }) { vm.editando = Edicion(Tipo.TAREA, t.id) }
            }
        }
        if (hechas.isNotEmpty()) item {
            TextButton(onClick = { verHechas = !verHechas }, modifier = Modifier.padding(top = 20.dp), contentPadding = PaddingValues(0.dp)) {
                Text(if (verHechas) "Ocultar las hechas" else "Ver las hechas (${hechas.size})")
            }
        }
        if (verHechas) items(hechas, key = { "h${it.id}" }) { t ->
            FilaTarea(t, onCheck = { vm.marcar(t, it) }) { vm.editando = Edicion(Tipo.TAREA, t.id) }
        }
    }
}

// ---------------------------------------------------------------- Agenda (lo que viene)

@Composable
fun PantallaAgenda(vm: AgendaViewModel) {
    val c = LocalColores.current
    val eventos by vm.proximos.collectAsState()
    val hoy = LocalDate.now()
    val porDia = eventos.groupBy { maxOf(it.dia, hoy.toEpochDay()) }.toSortedMap()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = MARGEN) {
        item {
            Text("Lo que viene", style = MaterialTheme.typography.displayLarge.copy(fontSize = 44.sp, lineHeight = 48.sp), color = c.pino)
        }
        if (porDia.isEmpty()) item { Vacio("No hay eventos agendados.") }
        porDia.forEach { (epoch, lista) ->
            val d = LocalDate.ofEpochDay(epoch)
            item(key = "d$epoch") {
                Row(Modifier.padding(top = 24.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                    Text("${d.dayOfMonth}", style = MaterialTheme.typography.headlineSmall, color = c.pino, modifier = Modifier.width(44.dp))
                    Text(
                        Formato.diaLargo(d, hoy).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleSmall, color = c.tintaSuave, modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
            }
            val destacado = destacadoDeHoy(lista, d)
            items(lista, key = { "e${it.id}" }) { e ->
                FilaEvento(e, d, destacado = e.id == destacado) { vm.editando = Edicion(Tipo.EVENTO, e.id) }
            }
        }
    }
}

// ---------------------------------------------------------------- Ajustes

@Composable
private fun Bloque(content: @Composable () -> Unit) {
    val c = LocalColores.current
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.papel)
            .border(1.dp, c.regla, MaterialTheme.shapes.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun Opciones(opciones: List<String>, elegida: String, onElegir: (String) -> Unit) {
    val c = LocalColores.current
    val forma = MaterialTheme.shapes.large
    Row(Modifier.clip(forma).border(1.dp, c.regla, forma)) {
        opciones.forEach { o ->
            val sel = o == elegida
            Box(
                Modifier.background(if (sel) c.pinoSuave else c.papel).clickable { onElegir(o) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) { Text(o, style = MaterialTheme.typography.labelLarge, color = if (sel) c.pino else c.tintaSuave) }
        }
    }
}

@Composable
fun PantallaAjustes(vm: AgendaViewModel) {
    val c = LocalColores.current
    val ctx = LocalContext.current
    val estado by vm.motor.estado.collectAsState()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MARGEN),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Ajustes", style = MaterialTheme.typography.displayLarge.copy(fontSize = 44.sp, lineHeight = 48.sp), color = c.pino)

        Seccion("Inteligencia artificial")
        Text(
            "Corre en el celular, sin internet. Sin modelo descargado la app igual funciona: clasifica con reglas, un poco menos precisas.",
            style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
        )
        vm.modelos.forEach { m ->
            val elegido = vm.modeloId == m.id
            val st = if (elegido) estado else vm.motor.estadoDescarga(m)
            Bloque {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.nombre, style = MaterialTheme.typography.titleMedium, color = c.tinta)
                        Text("${m.nota}. Ocupa ${m.mb} MB.", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
                    }
                    if (elegido) Text("En uso", style = MaterialTheme.typography.labelLarge, color = c.bronce)
                    else TextButton(onClick = { vm.ponerModelo(m) }) { Text("Usar este") }
                }
                when (st) {
                    is EstadoModelo.NoDescargado -> Button(onClick = { vm.descargar(m) }) { Text("Descargar") }
                    is EstadoModelo.Descargando -> {
                        val frac = if (st.total > 0) st.hecho.toFloat() / st.total else 0f
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth(), color = c.bronce, trackColor = c.regla)
                        Text(
                            "Descargando: ${st.hecho / 1048576} de ${maxOf(st.total, 0) / 1048576} MB",
                            style = MaterialTheme.typography.bodySmall, color = c.tintaSuave,
                        )
                    }
                    is EstadoModelo.FalloDescarga -> {
                        Text(
                            "La descarga falló (${st.motivo}). Revisá la conexión y reintentá.",
                            style = MaterialTheme.typography.bodySmall, color = c.alerta,
                        )
                        OutlinedButton(onClick = { vm.descargar(m) }) { Text("Reintentar") }
                    }
                    is EstadoModelo.Descargado -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Descargado", style = MaterialTheme.typography.bodyMedium, color = c.pino, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.borrarModelo(m) }) { Text("Borrar", color = c.alerta) }
                    }
                    is EstadoModelo.Cargando -> Text("Cargando en memoria…", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave)
                    is EstadoModelo.Cargado -> Text("Listo y cargado en memoria", style = MaterialTheme.typography.bodyMedium, color = c.pino)
                }
            }
        }
        Text("Núcleos que usa la IA", style = MaterialTheme.typography.titleSmall, color = c.tinta, modifier = Modifier.padding(top = 6.dp))
        Text("Con 2 anduvo más rápido en el Moto G72.", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
        Opciones(listOf("1", "2", "4"), "${vm.hilos}") { vm.ponerHilos(it.toInt()) }

        Seccion("Resumen diario")
        Text(
            "Una notificación con lo que tenés agendado y pendiente.",
            style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
        )
        FilaResumen(
            vm, Resumenes.MANANA, "A la mañana", "Lo que tenés hoy, con las tareas vencidas",
            vm.resumenManana, vm.horaManana,
        )
        FilaResumen(vm, Resumenes.NOCHE, "A la noche", "Lo que tenés mañana", vm.resumenNoche, vm.horaNoche)

        SeccionCalendario(vm)

        Seccion("Voz")
        Text("Idioma del dictado", style = MaterialTheme.typography.titleSmall, color = c.tinta)
        Text("es-AR no tiene paquete sin conexión; es-US entiende bien el castellano rioplatense.", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
        Opciones(listOf("es-US", "es-ES", "es-AR"), vm.idioma) { vm.ponerIdioma(it) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Dictado sin conexión", style = MaterialTheme.typography.titleSmall, color = c.tinta)
                Text(
                    if (vm.dictado.offlineDisponible) "Disponible en este equipo" else "Este equipo no lo tiene",
                    style = MaterialTheme.typography.bodySmall, color = c.tintaSuave,
                )
            }
            Switch(vm.vozOffline, { vm.ponerVozOffline(it) })
        }
        OutlinedButton(onClick = { vm.bajarIdiomaVoz() }) { Text("Descargar el idioma para usar sin conexión") }
        if (vm.mensajeAjustes.isNotBlank()) Text(vm.mensajeAjustes, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)

        Seccion("Diagnóstico")
        Text(
            "Interpreta ${CASOS.size} frases de prueba con la configuración actual. No guarda nada.",
            style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.correrDiagnostico() }, enabled = vm.diagnosticando == null) {
                Text(vm.diagnosticando ?: "Correr diagnóstico")
            }
            if (vm.diagnostico.isNotBlank()) OutlinedButton(onClick = {
                ctx.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("diagnostico", vm.diagnostico))
                Toast.makeText(ctx, "Diagnóstico copiado", Toast.LENGTH_SHORT).show()
            }) { Text("Copiar") }
        }
        if (vm.diagnostico.isNotBlank()) {
            Bloque {
                SelectionContainer {
                    Text(vm.diagnostico, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = c.tinta)
                }
            }
        }
    }
}

@Composable
private fun SeccionCalendario(vm: AgendaViewModel) {
    val c = LocalColores.current
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refrescarCalendarios(elegirPrincipal = true)
    }
    LaunchedEffect(Unit) { vm.refrescarCalendarios() }

    Seccion("Google Calendar")
    Text(
        "Los eventos que agendes se copian a un calendario de tu cuenta de Google, y el teléfono los sincroniza. " +
            "Lo que cambies desde Google Calendar no vuelve a la app.",
        style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
    )
    if (!vm.permisoCalendario) {
        Button(onClick = { permiso.launch(Calendario.PERMISOS) }) { Text("Permitir acceso al calendario") }
        return
    }
    if (vm.calendarios.isEmpty()) {
        Text(
            "No encontré calendarios donde se pueda escribir. Revisá que la cuenta de Google tenga el calendario sincronizado.",
            style = MaterialTheme.typography.bodySmall, color = c.alerta,
        )
        return
    }
    val activo = vm.calendarioId >= 0
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Copiar los eventos", style = MaterialTheme.typography.titleSmall, color = c.tinta)
            Text(
                if (activo) "Al crear, editar o borrar un evento" else "Apagado",
                style = MaterialTheme.typography.bodySmall, color = c.tintaSuave,
            )
        }
        Switch(activo, { on ->
            val principal = vm.calendarios.firstOrNull { it.deGoogle && it.principal } ?: vm.calendarios.first()
            vm.elegirCalendario(if (on) principal.id else -1)
        })
    }
    if (!activo) return
    if (vm.calendarios.none { it.id == vm.calendarioId }) {
        Text("El calendario elegido ya no está en el teléfono. Elegí otro.", style = MaterialTheme.typography.bodySmall, color = c.alerta)
    }
    Bloque {
        vm.calendarios.forEach { cal ->
            val sel = cal.id == vm.calendarioId
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .clickable(enabled = !sel && !vm.sincronizando) { vm.elegirCalendario(cal.id) }
                    .padding(vertical = 6.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(cal.nombre, style = MaterialTheme.typography.titleMedium, color = if (sel) c.pino else c.tinta)
                    Text(
                        if (cal.deGoogle) cal.cuenta else "${cal.cuenta}, solo en el teléfono",
                        style = MaterialTheme.typography.bodySmall, color = c.tintaSuave,
                    )
                }
                if (sel) Text("En uso", style = MaterialTheme.typography.labelLarge, color = c.bronce)
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { vm.sincronizarCalendario() }, enabled = !vm.sincronizando) {
            Text(if (vm.sincronizando) "Copiando…" else "Sincronizar ahora")
        }
        if (vm.mensajeCalendario.isNotBlank()) {
            Text(vm.mensajeCalendario, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun FilaResumen(vm: AgendaViewModel, tipo: String, titulo: String, detalle: String, activo: Boolean, hora: Int) {
    val c = LocalColores.current
    val ctx = LocalContext.current
    Bloque {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium, color = c.tinta)
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
            }
            Switch(activo, { vm.ponerResumen(tipo, it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                Formato.hora(hora) ?: "",
                style = EstiloHora.copy(fontSize = 22.sp),
                color = if (activo) c.pino else c.tintaSuave,
                modifier = Modifier.clip(MaterialTheme.shapes.small).clickable {
                    TimePickerDialog(ctx, { _, h, m -> vm.ponerHoraResumen(tipo, h * 60 + m) }, hora / 60, hora % 60, true).show()
                }.padding(vertical = 4.dp, horizontal = 2.dp),
            )
            Text("Tocá la hora para cambiarla", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, modifier = Modifier.padding(start = 10.dp).weight(1f))
            TextButton(onClick = { vm.probarResumen(tipo) }) { Text("Probar") }
        }
    }
}
