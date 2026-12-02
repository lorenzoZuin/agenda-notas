package ar.lorenzo.agenda.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import ar.lorenzo.agenda.R
import ar.lorenzo.agenda.app
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.data.Tarea
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.ui.MainActivity
import ar.lorenzo.agenda.ui.tramo
import java.time.LocalDate
import java.time.LocalTime

/** Colores de los temas Coral (día) y Noche (noche); siguen el modo del teléfono. */
private object C {
    val fondo = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1A1C23))
    val tinta = ColorProvider(day = Color(0xFF1B1B1B), night = Color(0xFFEDEEF3))
    val suave = ColorProvider(day = Color(0xFF615D57), night = Color(0xFF9A9FB0))
    val acento = ColorProvider(day = Color(0xFFC2421F), night = Color(0xFFB3A6FF))
    val alerta = ColorProvider(day = Color(0xFFA3341C), night = Color(0xFFFF9C8A))
}

private val ALTO_FILA = 24.dp
private val ALTO_CABECERA = 24.dp
private val MARGEN_V = 10.dp

/** Una fila del widget: un evento que todavía no terminó o una tarea pendiente. */
private sealed interface Item {
    data class Ev(val e: Evento, val hora: String) : Item
    data class Ta(val t: Tarea, val vencida: Boolean) : Item
}

/** Widget compacto con lo que queda del día: eventos que faltan y tareas pendientes. */
class PendientesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = context.app.repo
        val hoy = LocalDate.now()
        val ahora = LocalTime.now().let { it.hour * 60 + it.minute }
        val eventos = repo.eventos.enRango(hoy.toEpochDay(), hoy.toEpochDay()).mapNotNull { e ->
            val t = tramo(e, hoy)
            when {
                t == null -> Item.Ev(e, "Hoy")
                t.second <= ahora -> null
                t.first == 0 && e.dia < hoy.toEpochDay() -> Item.Ev(e, "Sigue")
                else -> Item.Ev(e, Formato.hora(t.first) ?: "")
            }
        }
        val tareas = repo.tareas.pendientesLista()
            .filter { it.dia == null || it.dia <= hoy.toEpochDay() }
            .map { Item.Ta(it, it.dia != null && it.dia < hoy.toEpochDay()) }
        val items = eventos + tareas
        val titulo = "${Formato.nombreDia(hoy.dayOfWeek).take(3)} ${hoy.dayOfMonth}"
        provideContent { Contenido(context, titulo, items) }
    }

    @Composable
    private fun Contenido(context: Context, titulo: String, items: List<Item>) {
        val abrir = actionStartActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        // Cuántas filas entran en el tamaño actual; si no entran todas, la última dice cuántas faltan.
        val entran = ((LocalSize.current.height - MARGEN_V * 2 - ALTO_CABECERA).value / ALTO_FILA.value).toInt().coerceAtLeast(1)
        val visibles = if (items.size > entran) items.take(entran - 1) else items
        val faltan = items.size - visibles.size

        Column(
            GlanceModifier.fillMaxSize().background(C.fondo).cornerRadius(20.dp)
                .padding(horizontal = 14.dp, vertical = MARGEN_V),
        ) {
            Row(
                GlanceModifier.fillMaxWidth().height(ALTO_CABECERA).clickable(abrir),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Hoy", style = TextStyle(color = C.tinta, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(6.dp))
                Text(titulo, style = TextStyle(color = C.suave, fontSize = 13.sp), modifier = GlanceModifier.defaultWeight())
                if (items.isNotEmpty()) {
                    Text("${items.size}", style = TextStyle(color = C.acento, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                }
            }
            if (items.isEmpty()) {
                Box(GlanceModifier.fillMaxSize().clickable(abrir), contentAlignment = Alignment.CenterStart) {
                    Text("Nada pendiente por hoy", style = TextStyle(color = C.suave, fontSize = 13.sp))
                }
            }
            visibles.forEach { item ->
                when (item) {
                    is Item.Ev -> FilaEvento(item, abrir)
                    is Item.Ta -> FilaTarea(item, abrir)
                }
            }
            if (faltan > 0) {
                Row(GlanceModifier.fillMaxWidth().height(ALTO_FILA).clickable(abrir), verticalAlignment = Alignment.CenterVertically) {
                    Text("y $faltan más", style = TextStyle(color = C.suave, fontSize = 12.sp))
                }
            }
        }
    }

    @Composable
    private fun FilaEvento(item: Item.Ev, abrir: androidx.glance.action.Action) {
        Row(GlanceModifier.fillMaxWidth().height(ALTO_FILA).clickable(abrir), verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.hora, maxLines = 1,
                style = TextStyle(color = C.acento, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.width(44.dp),
            )
            Text(item.e.titulo, maxLines = 1, style = TextStyle(color = C.tinta, fontSize = 13.sp), modifier = GlanceModifier.defaultWeight())
        }
    }

    @Composable
    private fun FilaTarea(item: Item.Ta, abrir: androidx.glance.action.Action) {
        Row(GlanceModifier.fillMaxWidth().height(ALTO_FILA), verticalAlignment = Alignment.CenterVertically) {
            // El círculo marca la tarea como hecha sin abrir la app.
            Box(
                GlanceModifier.width(44.dp).height(ALTO_FILA)
                    .clickable(actionRunCallback<CompletarTarea>(actionParametersOf(CompletarTarea.ID to item.t.id))),
                contentAlignment = Alignment.CenterStart,
            ) {
                Image(
                    ImageProvider(R.drawable.ic_circulo_widget), contentDescription = "Marcar como hecha",
                    modifier = GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(C.tinta),
                )
            }
            Text(
                item.t.texto, maxLines = 1,
                style = TextStyle(color = C.tinta, fontSize = 13.sp),
                modifier = GlanceModifier.defaultWeight().clickable(abrir),
            )
            if (item.vencida) {
                Spacer(GlanceModifier.width(6.dp))
                Text("vencida", style = TextStyle(color = C.alerta, fontSize = 11.sp, fontWeight = FontWeight.Bold))
            }
        }
    }

    companion object {
        /** Redibuja todos los widgets de pendientes (al cambiar tareas o eventos). */
        suspend fun actualizar(context: Context) = PendientesWidget().updateAll(context)
    }
}

/** Marca la tarea como hecha desde el widget. */
class CompletarTarea : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ID] ?: return
        val repo = context.app.repo
        repo.tareas.get(id)?.let { repo.marcar(it, true) }
        PendientesWidget.actualizar(context)
    }

    companion object {
        val ID = ActionParameters.Key<Long>("tarea")
    }
}

class PendientesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PendientesWidget()
}
