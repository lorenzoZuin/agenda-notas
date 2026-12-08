package ar.lorenzo.agenda.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.lorenzo.agenda.srv.EstadoServidor
import ar.lorenzo.agenda.srv.NoticiaDia
import ar.lorenzo.agenda.srv.PromoDia
import ar.lorenzo.agenda.srv.TextoPromo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val EsquinaNov = RoundedCornerShape(22.dp)
private val MARGEN_NOV = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)

private val RUBROS = mapOf(
    "combustible" to "Combustible",
    "supermercado" to "Supermercado",
    "farmacia" to "Farmacia",
    "panaderia" to "Panadería",
)

// ---------------------------------------------------------------- Acciones

/** Abre la app de la marca para pagar; si no está instalada, su ficha en Play Store; si no, la fuente. */
fun abrirPromo(ctx: Context, p: PromoDia) {
    val paquete = p.paqueteAndroid
    if (paquete != null) {
        val app = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(paquete).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(app)
            return
        } catch (_: ActivityNotFoundException) {
        }
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$paquete")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
    p.fuenteUrl?.let { abrirUrl(ctx, it) }
}

fun abrirUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

// ---------------------------------------------------------------- Encabezado común

@Composable
private fun Encabezado(titulo: String, e: EstadoServidor, onActualizar: () -> Unit) {
    val c = LocalColores.current
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Text(titulo, style = MaterialTheme.typography.displayLarge.copy(fontSize = 44.sp, lineHeight = 48.sp), color = c.tinta)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    e.cargando -> "Actualizando…"
                    e.actualizado > 0 -> "Actualizado ${cuando(e.actualizado)}"
                    else -> "Sin datos todavía"
                },
                style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, modifier = Modifier.weight(1f),
            )
            if (e.configurado && !e.cargando) {
                Text(
                    "Actualizar", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = c.acento,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onActualizar).padding(horizontal = 6.dp, vertical = 10.dp),
                )
            }
        }
        e.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.alerta) }
    }
}

private fun cuando(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val hora = t.format(DateTimeFormatter.ofPattern("HH:mm"))
    return if (t.toLocalDate() == LocalDate.now()) "hoy a las $hora" else "el ${t.format(DateTimeFormatter.ofPattern("d/M"))} a las $hora"
}

@Composable
private fun SinServidor() {
    Vacio("Para ver promos y noticias, cargá la dirección del servidor casero en Ajustes > Servidor.")
}

// ---------------------------------------------------------------- Promos

@Composable
fun PantallaPromos(vm: AgendaViewModel) {
    val e by vm.servidor.estado.collectAsState()
    val ctx = LocalContext.current
    val promos = e.promosDeHoy
    val porRubro = promos.groupBy { it.rubro ?: "otros" }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = MARGEN_NOV, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Encabezado("Promos", e) { vm.actualizarServidor(forzar = true) } }
        if (!e.configurado) item { SinServidor() }
        else if (promos.isEmpty() && !e.cargando) item { Vacio("No hay promos cargadas para hoy.") }
        porRubro.forEach { (rubro, lista) ->
            item(key = "r$rubro") { Seccion(RUBROS[rubro] ?: rubro.replaceFirstChar { it.uppercase() }, "${lista.size}") }
            items(lista, key = { "p${it.id}" }) { p -> TarjetaPromo(p) { abrirPromo(ctx, p) } }
        }
    }
}

@Composable
private fun TarjetaPromo(p: PromoDia, onClick: () -> Unit) {
    val c = LocalColores.current
    Row(
        Modifier.fillMaxWidth().clip(EsquinaNov).background(c.bloque).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.width(92.dp)) {
            Text(
                TextoPromo.valor(p), color = c.acento, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineMedium, maxLines = 1,
            )
            Text(p.nombreMarca, style = MaterialTheme.typography.labelLarge, color = c.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.titulo, style = MaterialTheme.typography.titleSmall, color = c.tinta)
            Text(TextoPromo.cuando(p), style = MaterialTheme.typography.bodySmall, color = c.tinta)
            listOfNotNull(p.medioPago?.let { "Pagando con $it" }, TextoPromo.tope(p)).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
            }
            p.condicion?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            TextoPromo.fuente(p)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = c.tintaSuave, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

// ---------------------------------------------------------------- Noticias

private val ORDEN_CATEGORIAS = listOf("argentina", "economia", "internacional")

@Composable
fun PantallaNoticias(vm: AgendaViewModel) {
    val e by vm.servidor.estado.collectAsState()
    val ctx = LocalContext.current
    val porCategoria = e.noticias.groupBy { it.categoria }
        .toList().sortedBy { (cat, _) -> ORDEN_CATEGORIAS.indexOf(cat).let { if (it < 0) 99 else it } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = MARGEN_NOV, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Encabezado("Noticias", e) { vm.actualizarServidor(forzar = true) } }
        if (!e.configurado) item { SinServidor() }
        else if (e.noticias.isEmpty() && !e.cargando) item { Vacio("Todavía no hay noticias armadas.") }
        porCategoria.forEach { (_, lista) ->
            item(key = "c${lista.first().categoria}") { Seccion(lista.first().nombreCategoria, "${lista.size}") }
            items(lista, key = { "n${it.id}" }) { n -> TarjetaNoticia(n) { url -> abrirUrl(ctx, url) } }
        }
    }
}

@Composable
private fun TarjetaNoticia(n: NoticiaDia, onAbrir: (String) -> Unit) {
    val c = LocalColores.current
    Column(
        Modifier.fillMaxWidth().clip(EsquinaNov).background(c.bloque)
            .clickable { n.fuentes.firstOrNull()?.let { onAbrir(it.url) } }.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(n.titulo, style = MaterialTheme.typography.titleMedium, color = c.tinta)
        if (n.resumen.isNotBlank()) Text(n.resumen, style = MaterialTheme.typography.bodyMedium, color = c.tinta)
        // Un enlace por medio que la publicó
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            n.fuentes.take(4).forEach { f ->
                Text(
                    f.medio, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.acento,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(c.fondo).clickable { onAbrir(f.url) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Bloques de Hoy

/** La mejor promo del día, en Hoy. Tocarla lleva a la pestaña Promos. */
@Composable
fun BloqueMejorPromo(vm: AgendaViewModel, onVer: () -> Unit) {
    val e by vm.servidor.estado.collectAsState()
    val p = e.promosDeHoy.firstOrNull() ?: return
    val c = LocalColores.current
    Row(
        Modifier.fillMaxWidth().clip(EsquinaNov).background(c.bloque).clickable(onClick = onVer).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(TextoPromo.valor(p), color = c.acento, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Mejor promo de hoy", style = MaterialTheme.typography.labelMedium, color = c.tintaSuave)
            Text("${p.nombreMarca}: ${p.titulo}", style = MaterialTheme.typography.titleSmall, color = c.tinta, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val resto = e.promosDeHoy.size - 1
            if (resto > 0) Text("y $resto más", style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
        }
    }
}

/** Los 3 titulares principales, en Hoy. Tocar lleva a la pestaña Noticias. */
@Composable
fun BloqueTitulares(vm: AgendaViewModel, onVer: () -> Unit) {
    val e by vm.servidor.estado.collectAsState()
    if (e.noticias.isEmpty()) return
    val c = LocalColores.current
    Column(
        Modifier.fillMaxWidth().clip(EsquinaNov).background(c.bloque).clickable(onClick = onVer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Noticias", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.tinta)
        e.noticias.take(3).forEach { n ->
            Column {
                Text(n.nombreCategoria, style = MaterialTheme.typography.labelSmall, color = c.acento)
                Text(n.titulo, style = MaterialTheme.typography.bodyMedium, color = c.tinta, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
