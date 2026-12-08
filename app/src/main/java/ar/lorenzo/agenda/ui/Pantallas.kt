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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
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
import ar.lorenzo.agenda.cal.Avisos
import ar.lorenzo.agenda.proc.Resumenes
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Tipo
import java.time.LocalDate
import java.time.LocalTime
import ar.lorenzo.agenda.act.EstadoActualizacion
import ar.lorenzo.agenda.act.Actualizador
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator

private val MARGEN = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp)

// ---------------------------------------------------------------- Ajustes

@Composable
private fun Bloque(content: @Composable () -> Unit) {
    val c = LocalColores.current
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.bloque).padding(16.dp),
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
                Modifier.background(if (sel) c.acentoSuave else c.bloque).clickable { onElegir(o) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) { Text(o, style = MaterialTheme.typography.labelLarge, color = if (sel) c.acento else c.tintaSuave) }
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
        Text("Ajustes", style = MaterialTheme.typography.displayLarge.copy(fontSize = 44.sp, lineHeight = 48.sp), color = c.tinta)

        SeccionActualizar(vm)

        SeccionServidor(vm)

        Seccion("Apariencia")
        Text("Coral es el tema claro y Noche el oscuro.", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave)
        Opciones(ModoTema.entries.map { it.etiqueta }, vm.tema.etiqueta) { e ->
            vm.ponerTema(ModoTema.entries.first { it.etiqueta == e })
        }

        Seccion("Inteligencia artificial")
        Text(
            "Corre en el celular, sin internet. Sin modelo descargado la app igual funciona: clasifica con reglas, un poco menos precisas.",
            style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
        )
        run {
            val m = vm.modelo
            val st = estado
            Bloque {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.nombre, style = MaterialTheme.typography.titleMedium, color = c.tinta)
                        Text("${m.nota}. Ocupa ${m.mb} MB.", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
                    }
                }
                when (st) {
                    is EstadoModelo.NoDescargado -> Button(onClick = { vm.descargar(m) }) { Text("Descargar") }
                    is EstadoModelo.Descargando -> {
                        val frac = if (st.total > 0) st.hecho.toFloat() / st.total else 0f
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth(), color = c.acento, trackColor = c.regla)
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
                        Text("Descargado", style = MaterialTheme.typography.bodyMedium, color = c.acento, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.borrarModelo(m) }) { Text("Borrar", color = c.alerta) }
                    }
                    is EstadoModelo.Cargando -> Text("Cargando en memoria…", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave)
                    is EstadoModelo.Cargado -> Text("Listo y cargado en memoria", style = MaterialTheme.typography.bodyMedium, color = c.acento)
                }
            }
        }
        Text("Núcleos que usa la IA", style = MaterialTheme.typography.titleSmall, color = c.tinta, modifier = Modifier.padding(top = 6.dp))
        Text("Con 2 suele ir más rápido: con más entran los núcleos lentos.", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
        Opciones(listOf("1", "2", "4"), "${vm.hilos}") { vm.ponerHilos(it.toInt()) }

        Seccion("Resumen diario")
        Text(
            "Una notificación con lo que tenés agendado y pendiente.",
            style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
        )
        FilaResumen(
            vm, Resumenes.MANANA, "A la mañana", "Lo que tenés hoy y cuántas tareas te quedan",
            vm.resumenManana, vm.horaManana,
        )
        FilaResumen(vm, Resumenes.NOCHE, "A la noche", "Lo que tenés mañana", vm.resumenNoche, vm.horaNoche)

        Seccion("Recordatorios")
        Text(
            "Una notificación antes de cada evento con hora. Los de todo el día no avisan.",
            style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
        )
        Opciones(Avisos.OPCIONES.map { Avisos.etiqueta(it) }, Avisos.etiqueta(vm.anticipacionAviso)) { e ->
            vm.ponerAnticipacionAviso(Avisos.OPCIONES.first { Avisos.etiqueta(it) == e })
        }

        SeccionPersonas(vm)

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
private fun SeccionActualizar(vm: AgendaViewModel) {
    val c = LocalColores.current
    Seccion("Actualizar app")
    Bloque {
        Text("Versión instalada: build ${Actualizador.buildActual}", style = MaterialTheme.typography.titleMedium, color = c.tinta)
        when (val e = vm.actualizacion) {
            EstadoActualizacion.Inactivo -> Button(onClick = { vm.buscarActualizacion() }) { Text("Buscar actualización") }
            EstadoActualizacion.Buscando -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.acento)
                Spacer(Modifier.width(12.dp))
                Text("Buscando en GitHub…", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave)
            }
            is EstadoActualizacion.AlDia -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tenés la última versión.", style = MaterialTheme.typography.bodyMedium, color = c.acento, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.buscarActualizacion() }) { Text("Volver a buscar") }
            }
            is EstadoActualizacion.Disponible -> {
                Text(
                    "Hay una versión nueva: build ${e.v.build} (${maxOf(e.v.bytes / 1_048_576, 1)} MB).",
                    style = MaterialTheme.typography.bodyMedium, color = c.tinta,
                )
                Button(onClick = { vm.descargarActualizacion(e.v) }) { Text("Actualizar") }
            }
            is EstadoActualizacion.Descargando -> {
                LinearProgressIndicator(progress = { e.fraccion }, modifier = Modifier.fillMaxWidth(), color = c.acento, trackColor = c.regla)
                Text("Descargando: ${(e.fraccion * 100).toInt()} %", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
            }
            is EstadoActualizacion.Lista -> {
                Text(
                    "Build ${e.build} descargado. Si Android te pide permitir instalar apps desde Agenda, activalo (es una sola vez), volvé y tocá Instalar.",
                    style = MaterialTheme.typography.bodySmall, color = c.tintaSuave,
                )
                Button(onClick = { vm.instalarActualizacion(e) }) { Text("Instalar") }
            }
            is EstadoActualizacion.Error -> {
                Text(e.mensaje, style = MaterialTheme.typography.bodySmall, color = c.alerta)
                OutlinedButton(onClick = { vm.buscarActualizacion() }) { Text("Reintentar") }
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
                    Text(cal.nombre, style = MaterialTheme.typography.titleMedium, color = if (sel) c.acento else c.tinta)
                    Text(
                        if (cal.deGoogle) cal.cuenta else "${cal.cuenta}, solo en el teléfono",
                        style = MaterialTheme.typography.bodySmall, color = c.tintaSuave,
                    )
                }
                if (sel) Text("En uso", style = MaterialTheme.typography.labelLarge, color = c.acento)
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
                color = if (activo) c.acento else c.tintaSuave,
                modifier = Modifier.clip(MaterialTheme.shapes.small).clickable {
                    TimePickerDialog(ctx, { _, h, m -> vm.ponerHoraResumen(tipo, h * 60 + m) }, hora / 60, hora % 60, true).show()
                }.padding(vertical = 4.dp, horizontal = 2.dp),
            )
            Text("Tocá la hora para cambiarla", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, modifier = Modifier.padding(start = 10.dp).weight(1f))
            TextButton(onClick = { vm.probarResumen(tipo) }) { Text("Probar") }
        }
    }
}


/**
 * Ajustes > Servidor: dirección y token del servidor casero que arma promos y noticias
 * (`servidor/` del repo). "Probar" no guarda; "Guardar" guarda y vuelve a bajar todo.
 */
@Composable
private fun SeccionServidor(vm: AgendaViewModel) {
    val c = LocalColores.current
    val alcance = rememberCoroutineScope()
    var url by remember { mutableStateOf(vm.ajustes.servidorUrl) }
    var token by remember { mutableStateOf(vm.ajustes.servidorToken) }
    var marcas by remember { mutableStateOf(vm.ajustes.marcasPromos) }
    var resultado by remember { mutableStateOf<String?>(null) }
    var probando by remember { mutableStateOf(false) }

    Seccion("Servidor")
    Text(
        "Promos y noticias salen del servidor de casa. Fuera de casa hace falta Tailscale; si no llega, se ve lo último que bajó.",
        style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
    )
    Bloque {
        OutlinedTextField(
            url, { url = it }, label = { Text("Dirección") }, placeholder = { Text("192.168.0.24:8077") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            token, { token = it }, label = { Text("Token") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            marcas, { marcas = it }, label = { Text("Marcas de promos") }, placeholder = { Text("Todas (o ypf,shell,carrefour)") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                enabled = !probando,
                onClick = {
                    probando = true
                    alcance.launch {
                        resultado = vm.probarServidor(url, token)
                        probando = false
                    }
                },
            ) { Text(if (probando) "Probando…" else "Probar") }
            Spacer(Modifier.weight(1f))
            Button(onClick = {
                vm.ajustes.marcasPromos = marcas
                vm.guardarServidor(url, token)
                resultado = "Guardado."
            }) { Text("Guardar") }
        }
        resultado?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave) }
    }
}
