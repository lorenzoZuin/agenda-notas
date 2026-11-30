@file:OptIn(ExperimentalMaterial3Api::class)

package ar.lorenzo.agenda.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.lorenzo.agenda.ia.EstadoModelo
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Tipo
import java.time.LocalDate

private val PADDING = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

// ---------------------------------------------------------------- Hoy

@Composable
fun PantallaHoy(vm: AgendaViewModel) {
    val dia by vm.dia.collectAsState()
    val eventos by vm.eventosDia.collectAsState()
    val notas by vm.notasDia.collectAsState()
    val pendientes by vm.pendientes.collectAsState()
    val recientes by vm.recientes.collectAsState()
    val hoy = LocalDate.now()
    val tareas = pendientes.filter { t ->
        if (dia == hoy) t.dia == null || t.dia <= hoy.toEpochDay() else t.dia == dia.toEpochDay()
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PADDING) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.irA(dia.minusDays(1)) }) { Icon(Icons.Default.KeyboardArrowLeft, "Día anterior") }
                Text(
                    Formato.diaLargo(dia, hoy),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).clickable { vm.irA(hoy) },
                )
                IconButton(onClick = { vm.irA(dia.plusDays(1)) }) { Icon(Icons.Default.KeyboardArrowRight, "Día siguiente") }
            }
        }
        items(recientes, key = { "c${it.id}" }) { c ->
            Column(Modifier.padding(vertical = 4.dp)) { TarjetaCaptura(vm, c) }
        }
        item { Seccion("Agenda") }
        if (eventos.isEmpty()) item { Vacio("Nada agendado") }
        items(eventos, key = { "e${it.id}" }) { e ->
            FilaEvento(e, dia) { vm.editando = Edicion(Tipo.EVENTO, e.id) }
        }
        item { Seccion("Tareas", if (dia == hoy) "pendientes, vencidas y sin fecha" else null) }
        if (tareas.isEmpty()) item { Vacio(if (dia == hoy) "No tenés tareas pendientes" else "Nada para este día") }
        items(tareas, key = { "t${it.id}" }) { t ->
            FilaTarea(t, onCheck = { vm.marcar(t, it) }) { vm.editando = Edicion(Tipo.TAREA, t.id) }
        }
        item { Seccion("Notas del día") }
        if (notas.isEmpty()) item { Vacio("Sin notas") }
        items(notas, key = { "n${it.id}" }) { n ->
            FilaNota(n) { vm.editando = Edicion(Tipo.NOTA, n.id) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ---------------------------------------------------------------- Tareas

@Composable
fun PantallaTareas(vm: AgendaViewModel) {
    val pendientes by vm.pendientes.collectAsState()
    val hechas by vm.hechas.collectAsState()
    var verHechas by remember { mutableStateOf(false) }
    val hoy = LocalDate.now().toEpochDay()
    val grupos = listOf(
        "Vencidas" to pendientes.filter { it.dia != null && it.dia < hoy },
        "Hoy" to pendientes.filter { it.dia == hoy },
        "Próximas" to pendientes.filter { it.dia != null && it.dia > hoy },
        "Sin fecha" to pendientes.filter { it.dia == null },
    ).filter { it.second.isNotEmpty() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PADDING) {
        item { Text("Tareas", style = MaterialTheme.typography.titleLarge) }
        if (grupos.isEmpty()) item { Vacio("No tenés tareas pendientes 🎉") }
        grupos.forEach { (titulo, lista) ->
            item { Seccion(titulo, "${lista.size}") }
            items(lista, key = { "t${it.id}" }) { t ->
                FilaTarea(t, onCheck = { vm.marcar(t, it) }) { vm.editando = Edicion(Tipo.TAREA, t.id) }
            }
        }
        item {
            TextButton(onClick = { verHechas = !verHechas }, modifier = Modifier.padding(top = 12.dp)) {
                Text(if (verHechas) "Ocultar hechas" else "Ver hechas (${hechas.size})")
            }
        }
        if (verHechas) items(hechas, key = { "h${it.id}" }) { t ->
            FilaTarea(t, onCheck = { vm.marcar(t, it) }) { vm.editando = Edicion(Tipo.TAREA, t.id) }
        }
    }
}

// ---------------------------------------------------------------- Agenda (próximos eventos)

@Composable
fun PantallaAgenda(vm: AgendaViewModel) {
    val eventos by vm.proximos.collectAsState()
    val hoy = LocalDate.now()
    val porDia = eventos.groupBy { maxOf(it.dia, hoy.toEpochDay()) }.toSortedMap()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PADDING) {
        item { Text("Próximos eventos", style = MaterialTheme.typography.titleLarge) }
        if (porDia.isEmpty()) item { Vacio("No hay eventos agendados") }
        porDia.forEach { (dia, lista) ->
            val d = LocalDate.ofEpochDay(dia)
            item { Seccion(Formato.diaLargo(d, hoy)) }
            items(lista, key = { "e${it.id}" }) { e ->
                FilaEvento(e, d) { vm.editando = Edicion(Tipo.EVENTO, e.id) }
            }
        }
    }
}

// ---------------------------------------------------------------- Ajustes

@Composable
fun PantallaAjustes(vm: AgendaViewModel) {
    val ctx = LocalContext.current
    val estado by vm.motor.estado.collectAsState()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Ajustes", style = MaterialTheme.typography.titleLarge)

        Seccion("Inteligencia artificial (local)")
        Text(
            "La IA corre en el celular, sin internet. Sin modelo, la app igual funciona con reglas (un poco menos precisa).",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        vm.modelos.forEach { m ->
            val elegido = vm.modeloId == m.id
            val st = if (elegido) estado else vm.motor.estadoDescarga(m)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${m.nombre} · ~${m.mb} MB", fontWeight = FontWeight.Medium)
                            Text(m.nota, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (elegido) Text("En uso", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        else TextButton(onClick = { vm.ponerModelo(m) }) { Text("Usar") }
                    }
                    when (st) {
                        is EstadoModelo.NoDescargado -> Button(onClick = { vm.descargar(m) }) { Text("Descargar (conviene Wi-Fi)") }
                        is EstadoModelo.Descargando -> {
                            val frac = if (st.total > 0) st.hecho.toFloat() / st.total else 0f
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                            Text("${st.hecho / 1048576} / ${maxOf(st.total, 0) / 1048576} MB", fontSize = 13.sp)
                        }
                        is EstadoModelo.FalloDescarga -> {
                            Text("Falló la descarga (${st.motivo})", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                            OutlinedButton(onClick = { vm.descargar(m) }) { Text("Reintentar") }
                        }
                        is EstadoModelo.Descargado -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Descargado ✓", modifier = Modifier.weight(1f))
                            TextButton(onClick = { vm.borrarModelo(m) }) { Text("Borrar") }
                        }
                        is EstadoModelo.Cargando -> Text("Cargando en memoria…")
                        is EstadoModelo.Cargado -> Text("Cargado en memoria ✓")
                    }
                }
            }
        }
        Text("Hilos de CPU (2 fue lo más rápido en el Moto G72)")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 2, 4).forEach { n -> FilterChip(vm.hilos == n, { vm.ponerHilos(n) }, { Text("$n") }) }
        }

        Seccion("Voz")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("es-US", "es-ES", "es-AR").forEach { l -> FilterChip(vm.idioma == l, { vm.ponerIdioma(l) }, { Text(l) }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Reconocimiento sin conexión")
                Text(
                    if (vm.dictado.offlineDisponible) "Disponible en este equipo" else "No disponible en este equipo",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(vm.vozOffline, { vm.ponerVozOffline(it) })
        }
        OutlinedButton(onClick = { vm.bajarIdiomaVoz() }) { Text("Bajar idioma de voz offline") }
        if (vm.mensajeAjustes.isNotBlank()) Text(vm.mensajeAjustes, fontSize = 13.sp)

        Seccion("Diagnóstico")
        Text(
            "Prueba las ${ar.lorenzo.agenda.diag.CASOS.size} frases de referencia con el modelo actual (no guarda nada).",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.correrDiagnostico() }, enabled = vm.diagnosticando == null) {
                Text(vm.diagnosticando ?: "Correr diagnóstico")
            }
            if (vm.diagnostico.isNotBlank()) OutlinedButton(onClick = {
                ctx.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("diagnostico", vm.diagnostico))
                Toast.makeText(ctx, "Copiado", Toast.LENGTH_SHORT).show()
            }) { Text("Copiar") }
        }
        if (vm.diagnostico.isNotBlank()) {
            HorizontalDivider()
            SelectionContainer {
                Text(vm.diagnostico, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
