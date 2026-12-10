package ar.lorenzo.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.data.Nota
import ar.lorenzo.agenda.data.Tarea
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Notas
import ar.lorenzo.agenda.texto.Tipo
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime

val MESES = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)

/** Cuántas tareas se muestran en el bloque de pendientes antes de "Ver todas". */
private const val MAX_TAREAS = 7

private val Esquina = RoundedCornerShape(22.dp)

/** Minutos desde medianoche, actualizado cada 30 s para que "en 40 minutos" y la franja avancen. */
@Composable
fun minutoActual(): Int {
    val t by produceState(LocalTime.now()) {
        while (true) {
            delay(30_000)
            value = LocalTime.now()
        }
    }
    return t.hour * 60 + t.minute
}

/** Inicio y fin (en minutos) que ocupa un evento dentro de [dia], o null si es de todo el día. */
fun tramo(e: Evento, dia: LocalDate): Pair<Int, Int>? {
    val d = dia.toEpochDay()
    val empiezaAntes = e.dia < d
    val terminaDespues = (e.diaFin ?: e.dia) > d
    if (e.horaMin == null && !empiezaAntes) return null
    val desde = if (empiezaAntes) 0 else e.horaMin!!
    val hasta = when {
        terminaDespues -> 24 * 60
        e.horaFinMin != null -> e.horaFinMin
        else -> desde + 60
    }
    return desde to maxOf(hasta, desde + 15)
}

/** El evento a resaltar: el que está pasando o el próximo; si no es hoy, el primero con hora. */
private fun proximo(eventos: List<Evento>, dia: LocalDate, hoy: LocalDate, ahora: Int): Evento? {
    val conHora = eventos.filter { it.horaMin != null && it.dia == dia.toEpochDay() }
    if (dia != hoy) return conHora.firstOrNull()
    return conHora.firstOrNull { e -> (tramo(e, dia)?.second ?: 0) > ahora }
}

private fun cuantoFalta(e: Evento, dia: LocalDate, ahora: Int): String {
    val (desde, hasta) = tramo(e, dia) ?: return ""
    if (ahora in desde until hasta) return "Está pasando"
    val m = desde - ahora
    return when {
        m < 1 -> "Ya empieza"
        m == 1 -> "en 1 minuto"
        m < 60 -> "en $m minutos"
        m % 60 == 0 -> "en ${m / 60} h"
        else -> "en ${m / 60} h ${m % 60} min"
    }
}

@Composable
fun PantallaHoy(
    vm: AgendaViewModel, onVerPromos: () -> Unit = {}, onVerNoticias: () -> Unit = {}, onVerNotas: () -> Unit = {},
) {
    val dia by vm.dia.collectAsState()
    val eventos by vm.eventosDia.collectAsState()
    val general by vm.general.collectAsState()
    val pendientes by vm.pendientes.collectAsState()
    val hechas by vm.hechas.collectAsState()
    val recientes by vm.recientes.collectAsState()
    val hoy = LocalDate.now()
    val ahora = minutoActual()
    val esHoy = dia == hoy
    val prox = proximo(eventos, dia, hoy, ahora)
    LaunchedEffect(dia) { vm.cargarEvangelio(dia) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().height(204.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BloqueFecha(vm, dia, hoy, Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BloqueProximo(vm, prox, eventos.isNotEmpty(), dia, hoy, ahora, Modifier.weight(1f).fillMaxWidth())
                    BloqueFranja(eventos, dia, if (esHoy) ahora else null, prox?.id, Modifier.fillMaxWidth())
                }
            }
        }
        items(recientes, key = { "c${it.id}" }) { cap -> TarjetaCaptura(vm, cap) }
        item { BloqueAgenda(vm, eventos, dia, prox?.id) }
        // Las tareas no tienen fecha: siempre se ven todas las pendientes, sea cual sea el día elegido.
        item { BloqueTareas(vm, pendientes, hechas, Modifier.fillMaxWidth()) }
        // La nota General, siempre (no depende del día elegido).
        item { BloqueGeneral(vm, general, onVerNotas) }
        // El evangelio del día elegido, de Vatican News
        item { BloqueEvangelio(vm, dia) }
        // Del servidor casero: solo cuando se mira el día de hoy (no se muestra nada si no hay datos)
        if (esHoy) {
            item { BloqueMejorPromo(vm, onVerPromos) }
            item { BloqueTitulares(vm, onVerNoticias) }
        }
    }
}

@Composable
private fun BloqueFecha(vm: AgendaViewModel, dia: LocalDate, hoy: LocalDate, modifier: Modifier) {
    val c = LocalColores.current
    val relativo = when (dia) {
        hoy -> "Hoy"
        hoy.plusDays(1) -> "Mañana"
        hoy.minusDays(1) -> "Ayer"
        else -> null
    }
    Column(
        modifier.clip(Esquina).background(c.destacado).padding(start = 16.dp, end = 2.dp, top = 2.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (dia == hoy) {
                    Text("Hoy", style = MaterialTheme.typography.labelLarge, color = c.destacadoSuave)
                } else {
                    Text(
                        "Volver a hoy", style = MaterialTheme.typography.labelLarge, color = c.sobreDestacado,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.irA(hoy) }.padding(vertical = 10.dp),
                    )
                }
            }
            IconButton(onClick = { vm.irA(dia.minusDays(1)) }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.KeyboardArrowLeft, "Día anterior", tint = c.sobreDestacado)
            }
            IconButton(onClick = { vm.irA(dia.plusDays(1)) }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.KeyboardArrowRight, "Día siguiente", tint = c.sobreDestacado)
            }
        }
        Column {
            Text("${dia.dayOfMonth}", style = MaterialTheme.typography.displayLarge, color = c.sobreDestacado)
            Text(
                Formato.nombreDia(dia.dayOfWeek).replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.titleMedium, color = c.sobreDestacado,
            )
            Text(
                listOfNotNull(relativo?.takeIf { dia != hoy }?.lowercase(), "${MESES[dia.monthValue - 1]} ${dia.year}").joinToString(", "),
                style = MaterialTheme.typography.bodySmall, color = c.destacadoSuave,
            )
        }
    }
}

@Composable
private fun BloqueProximo(
    vm: AgendaViewModel, e: Evento?, hayEventos: Boolean, dia: LocalDate, hoy: LocalDate, ahora: Int, modifier: Modifier,
) {
    val c = LocalColores.current
    Column(
        modifier.clip(Esquina).background(c.bloque)
            .then(if (e != null) Modifier.clickable { vm.editando = Edicion(Tipo.EVENTO, e.id) } else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            if (dia == hoy) "Ahora sigue" else "Primero del día",
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.tintaSuave,
        )
        if (e == null) {
            Text(
                when {
                    dia == hoy && hayEventos -> "Nada más por hoy"
                    hayEventos -> "Sin eventos con hora"
                    else -> "Día libre"
                },
                style = MaterialTheme.typography.titleSmall, color = c.tinta,
            )
        } else {
            Column {
                Text(Formato.hora(e.horaMin) ?: "", style = EstiloHora.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), color = c.acento)
                Text(e.titulo, style = MaterialTheme.typography.titleSmall, color = c.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (dia == hoy) cuantoFalta(e, dia, ahora) else e.lugar
                sub?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** La franja del día: de 8 a 22 (o más, si hay eventos fuera de ese rango), con cada evento como un bloque. */
@Composable
private fun BloqueFranja(eventos: List<Evento>, dia: LocalDate, ahora: Int?, resaltado: Long?, modifier: Modifier) {
    val c = LocalColores.current
    val tramos = eventos.mapNotNull { e -> tramo(e, dia)?.let { e.id to it } }
    val personas = LocalPersonas.current
    val colores = eventos.mapNotNull { e -> e.persona?.let { personas[it] }?.let { e.id to it.color.tonos(c).fuerte } }.toMap()
    val desde = minOf(8 * 60, tramos.minOfOrNull { it.second.first }?.let { it / 60 * 60 } ?: 8 * 60)
    val hasta = maxOf(22 * 60, tramos.maxOfOrNull { it.second.second }?.let { (it + 59) / 60 * 60 } ?: 22 * 60)
    val total = (hasta - desde).toFloat()
    Column(
        modifier.clip(Esquina).background(c.bloque).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Tu día", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.tintaSuave)
        BoxWithConstraints(Modifier.fillMaxWidth().height(22.dp)) {
            val ancho = maxWidth
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(c.regla))
            tramos.forEach { (id, t) ->
                val x = ancho * ((t.first - desde) / total)
                val w = ancho * ((t.second - t.first) / total)
                Box(
                    Modifier.offset(x = x).width(w).fillMaxHeight().clip(RoundedCornerShape(6.dp))
                        .background(if (id == resaltado) c.acento else colores[id] ?: c.destacado)
                )
            }
            if (ahora != null && ahora in desde..hasta) {
                Box(Modifier.offset(x = ancho * ((ahora - desde) / total) - 1.dp, y = (-3).dp).width(2.dp).height(28.dp).background(c.tinta))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val estilo = EstiloHora.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text("${desde / 60}", style = estilo, color = c.tintaSuave)
            Spacer(Modifier.weight(1f))
            Text("${(desde + hasta) / 120}", style = estilo, color = c.tintaSuave)
            Spacer(Modifier.weight(1f))
            Text("${hasta / 60}", style = estilo, color = c.tintaSuave)
        }
    }
}

@Composable
private fun TituloBloque(titulo: String, cantidad: Int? = null, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
        Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color)
        if (cantidad != null && cantidad > 0) {
            Spacer(Modifier.width(6.dp))
            Text("$cantidad", style = MaterialTheme.typography.labelMedium, color = color.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun BloqueAgenda(vm: AgendaViewModel, eventos: List<Evento>, dia: LocalDate, resaltado: Long?) {
    val c = LocalColores.current
    Column(Modifier.fillMaxWidth().clip(Esquina).background(c.bloque).padding(horizontal = 16.dp, vertical = 14.dp)) {
        TituloBloque("Agenda", eventos.size, c.tinta)
        if (eventos.isEmpty()) {
            Text("Nada agendado. Dictá algo como «turno el jueves a las 10».", style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave)
        }
        eventos.forEachIndexed { i, e ->
            FilaEventoBento(e, dia, e.id == resaltado, if (i % 2 == 0) c.barra1 else c.barra2) {
                vm.editando = Edicion(Tipo.EVENTO, e.id)
            }
        }
    }
}

@Composable
private fun FilaEventoBento(e: Evento, dia: LocalDate, resaltado: Boolean, barra: Color, onClick: () -> Unit) {
    val c = LocalColores.current
    val inicio = LocalDate.ofEpochDay(e.dia)
    val fin = e.diaFin?.let { LocalDate.ofEpochDay(it) }
    val h1 = Formato.hora(e.horaMin)
    val h2 = Formato.hora(e.horaFinMin)
    val persona = personaDe(e)
    val sub = listOfNotNull(
        persona?.let { "de ${it.nombre}" },
        e.lugar,
        when {
            fin != null && fin != inicio -> "hasta el ${Formato.dia(fin).lowercase()}" + (h2?.let { ", $it" } ?: "")
            h2 != null -> "hasta las $h2"
            else -> null
        },
    ).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val hora = when {
            inicio.isBefore(dia) -> "Sigue"
            h1 != null -> h1
            else -> "Todo el día"
        }
        Text(
            hora,
            style = if (h1 != null && !inicio.isBefore(dia)) EstiloHora.copy(fontSize = 14.sp) else MaterialTheme.typography.labelSmall,
            fontWeight = if (resaltado) FontWeight.Bold else FontWeight.SemiBold,
            color = if (resaltado) c.acento else c.tintaSuave,
            modifier = Modifier.width(52.dp),
        )
        Box(Modifier.width(4.dp).fillMaxHeight().clip(CircleShape).background(if (resaltado) c.acento else persona?.color?.tonos(c)?.fuerte ?: barra))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                e.titulo, style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (resaltado) FontWeight.Bold else FontWeight.SemiBold, color = c.tinta,
            )
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Todas las tareas pendientes, la más nueva primero. Sin fechas: si algo tiene día y hora, es un evento.
 * Con muchas, se ven las primeras [MAX_TAREAS] y "Ver todas"; abajo, "Ver hechas" para deshacer alguna.
 */
@Composable
private fun BloqueTareas(vm: AgendaViewModel, pendientes: List<Tarea>, hechas: List<Tarea>, modifier: Modifier) {
    val c = LocalColores.current
    var verTodas by rememberSaveable { mutableStateOf(false) }
    var verHechas by rememberSaveable { mutableStateOf(false) }
    val visibles = if (verTodas) pendientes else pendientes.take(MAX_TAREAS)
    Column(modifier.clip(Esquina).background(c.bloqueTareas).padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)) {
        TituloBloque("Pendientes", pendientes.size, c.tinta)
        if (pendientes.isEmpty()) {
            Text("No tenés nada pendiente.", style = MaterialTheme.typography.bodySmall, color = c.tinta)
        }
        visibles.forEach { t -> FilaTareaBento(vm, t) }
        Row {
            if (pendientes.size > MAX_TAREAS) {
                EnlaceBloque(if (verTodas) "Ver menos" else "Ver todas (${pendientes.size})") { verTodas = !verTodas }
            }
            Spacer(Modifier.weight(1f))
            if (hechas.isNotEmpty()) {
                EnlaceBloque(if (verHechas) "Ocultar hechas" else "Ver hechas (${hechas.size})") { verHechas = !verHechas }
            }
        }
        if (verHechas) hechas.forEach { t -> FilaTareaBento(vm, t) }
    }
}

@Composable
private fun FilaTareaBento(vm: AgendaViewModel, t: Tarea) {
    val c = LocalColores.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable { vm.editando = Edicion(Tipo.TAREA, t.id) }.padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(20.dp).clip(CircleShape)
                .background(if (t.hecha) c.tinta else Color.Transparent)
                .border(2.dp, c.tinta, CircleShape)
                .toggleable(value = t.hecha, role = Role.Checkbox, onValueChange = { vm.marcar(t, it) }),
            contentAlignment = Alignment.Center,
        ) {
            if (t.hecha) Icon(Icons.Default.Check, "Hecha", Modifier.size(14.dp), tint = c.bloqueTareas)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                t.texto, style = MaterialTheme.typography.bodyMedium, color = if (t.hecha) c.tintaSuave else c.tinta,
                textDecoration = if (t.hecha) TextDecoration.LineThrough else null,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            t.lugar?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun EnlaceBloque(texto: String, onClick: () -> Unit) {
    Text(
        texto, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = LocalColores.current.tinta,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
    )
}

/** La nota General en Hoy: tocarla la abre; en una lista se tilda desde acá. Abajo, el acceso a todas las notas. */
@Composable
private fun BloqueGeneral(vm: AgendaViewModel, g: Nota?, onVerNotas: () -> Unit) {
    val c = LocalColores.current
    Column(
        Modifier.fillMaxWidth().clip(Esquina).background(c.bloqueNotas)
            .clickable(enabled = g != null, onClickLabel = "Abrir la nota") { g?.let { vm.editando = Edicion(Tipo.NOTA, it.id) } }
            .padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TituloBloque(g?.titulo?.ifBlank { null } ?: Notas.TITULO_GENERAL, null, c.tinta)
        if (g == null) Text("Lo que anotes o dictes como nota aparece acá.", style = MaterialTheme.typography.bodySmall, color = c.tinta)
        else CuerpoNota(vm, g, maxRenglones = 12)
        Row {
            Spacer(Modifier.weight(1f))
            EnlaceBloque("Todas las notas", onVerNotas)
        }
    }
}

/**
 * El evangelio del día elegido (Vatican News): la cita, el día litúrgico y el texto. Cerrado muestra los
 * primeros renglones; tocarlo o "Leer completo" lo abre entero. "Vatican News" abre la página original.
 */
@Composable
private fun BloqueEvangelio(vm: AgendaViewModel, dia: LocalDate) {
    val c = LocalColores.current
    val ctx = LocalContext.current
    val estado by vm.evangelios.estado.collectAsState()
    val e = estado.evangelio?.takeIf { estado.dia == dia }
    var abierto by rememberSaveable(dia) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(Esquina).background(c.bloque)
            .clickable(enabled = e != null, onClickLabel = if (abierto) "Cerrar el evangelio" else "Leer el evangelio") { abierto = !abierto }
            .padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TituloBloque("Evangelio del día", null, c.tinta)
        when {
            e != null -> {
                Column(Modifier.padding(end = 6.dp)) {
                    e.cita?.let { Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = c.acento) }
                    e.diaLiturgico?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave) }
                }
                if (abierto) {
                    e.encabezado?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, modifier = Modifier.padding(end = 6.dp)) }
                    e.parrafos.forEach { p ->
                        Text(p, style = MaterialTheme.typography.bodyMedium, color = c.tinta, modifier = Modifier.padding(end = 6.dp))
                    }
                } else {
                    Text(
                        e.parrafos.joinToString(" ") { it.replace('\n', ' ') }, style = MaterialTheme.typography.bodyMedium, color = c.tinta,
                        maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 6.dp),
                    )
                }
                Row {
                    EnlaceBloque(if (abierto) "Ver menos" else "Leer completo") { abierto = !abierto }
                    Spacer(Modifier.weight(1f))
                    EnlaceBloque("Vatican News") { abrirUrl(ctx, e.url) }
                }
            }
            estado.dia == dia && estado.error != null -> {
                Text(estado.error!!, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, modifier = Modifier.padding(end = 6.dp))
                Row {
                    EnlaceBloque("Reintentar") { vm.cargarEvangelio(dia, forzar = true) }
                }
            }
            else -> {
                Text("Buscando el evangelio…", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, modifier = Modifier.padding(bottom = 10.dp))
            }
        }
    }
}
