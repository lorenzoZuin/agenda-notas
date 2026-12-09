package ar.lorenzo.agenda.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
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
import ar.lorenzo.agenda.texto.ColorPersona
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Notas
import ar.lorenzo.agenda.ui.MainActivity
import ar.lorenzo.agenda.ui.tramo
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

// Medidas del mosaico.
private val MARGEN = 8.dp
private val SEPARACION = 6.dp
private val ALTO_CABECERA = 26.dp
private val PAD_H = 12.dp
private val PAD_V = 9.dp
private val ALTO_TITULO = 20.dp
private val ALTO_FILA = 20.dp
private val ALTO_FILA_DOBLE = 34.dp
private val ANCHO_HORA = 42.dp

/** Glance admite hasta 10 hijos por columna: título + 8 filas + "y N más" como máximo. */
private const val MAX_FILAS = 8

/** Hasta dónde se busca el próximo evento cuando hoy no queda nada. */
private const val DIAS_ADELANTE = 366L

private enum class Clase { AGENDA, TAREAS, NOTAS }

/** Una línea de un bloque. [detalle] (el lugar) va abajo, más chico, si sobra lugar. */
private class Fila(
    val texto: String,
    val hora: String? = null,
    val horaFuerte: Boolean = false,
    val detalle: String? = null,
    val etiqueta: String? = null,
    val tareaId: Long? = null,
    /** Evento de otra persona: su color. */
    val color: ColorPersona? = null,
)

private class Seccion(val clase: Clase, val titulo: String, val filas: List<Fila>)

/**
 * Widget "Tu día" en bloques Bento: agenda, pendientes y notas. La agenda muestra lo que queda de hoy; si no
 * queda nada, los eventos del próximo día que tenga alguno, con la fecha como título. Solo aparecen los bloques que tienen
 * algo y se reparten el lugar según cuántas cosas tiene cada uno: con tres, el más cargado es un
 * rectángulo a lo ancho y los otros dos van abajo; con dos, lado a lado (o uno arriba del otro si el
 * widget es alto).
 */
class PendientesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = context.app.repo
        val hoy = LocalDate.now()
        val d = hoy.toEpochDay()
        val ahora = LocalTime.now().let { it.hour * 60 + it.minute }
        val personas = context.app.ajustes.personas.associateBy { it.id }
        fun filaEvento(e: Evento, hora: String, fuerte: Boolean): Fila {
            val p = e.persona?.let { personas[it] }
            val detalle = listOfNotNull(p?.let { "de ${it.nombre}" }, e.lugar).joinToString(", ").ifEmpty { null }
            return Fila(e.titulo, hora = hora, horaFuerte = fuerte, detalle = detalle, color = p?.color)
        }

        // Agenda: lo que falta de hoy; si no queda nada, el próximo día con eventos (con su fecha).
        val deHoy = repo.eventos.enRango(d, d).mapNotNull { e ->
            val t = tramo(e, hoy)
            val hora = when {
                t == null -> "Hoy"
                t.second <= ahora -> return@mapNotNull null
                t.first <= ahora -> "Ahora"
                else -> Formato.hora(t.first) ?: ""
            }
            e to hora
        }
        val agenda = if (deHoy.isNotEmpty()) {
            Seccion(Clase.AGENDA, "Agenda", deHoy.mapIndexed { i, (e, hora) ->
                filaEvento(e, hora, i == 0)
            })
        } else {
            // Vienen ordenados por día: el primero marca el próximo día ocupado.
            val siguientes = repo.eventos.enRango(d + 1, d + DIAS_ADELANTE)
            val proximo = siguientes.firstOrNull()?.let { maxOf(it.dia, d + 1) }
            if (proximo == null) {
                Seccion(Clase.AGENDA, "Agenda", emptyList())
            } else {
                val dia = LocalDate.ofEpochDay(proximo)
                val filas = siguientes.filter { it.dia <= proximo && (it.diaFin ?: it.dia) >= proximo }
                    .mapIndexed { i, e ->
                        val hora = when {
                            e.dia < proximo -> "Sigue"
                            e.horaMin == null -> "Día"
                            else -> Formato.hora(tramo(e, dia)?.first) ?: ""
                        }
                        filaEvento(e, hora, i == 0)
                    }
                Seccion(Clase.AGENDA, Formato.dia(dia, hoy), filas)
            }
        }
        val tareas = Seccion(
            Clase.TAREAS, "Pendientes",
            repo.tareas.pendientesLista().map { Fila(it.texto, detalle = it.lugar, tareaId = it.id) },
        )
        // La nota General: lo último que anotaste primero (en una lista, solo lo que falta tildar).
        val general = repo.notas.general()
        val notas = Seccion(
            Clase.NOTAS, general?.titulo?.ifBlank { null } ?: "Notas",
            general?.let { g -> Notas.vistaPrevia(g.texto, g.lista, 50).reversed().map { Fila(it) } }.orEmpty(),
        )

        val secciones = listOf(agenda, tareas, notas).filter { it.filas.isNotEmpty() }
        val paleta = PaletaWidget.de(context)
        val mes = hoy.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.forLanguageTag("es"))
        val fecha = "${Formato.nombreDia(hoy.dayOfWeek)}, $mes"
        provideContent { Contenido(context, paleta, hoy.dayOfMonth, fecha, secciones) }
    }

    @Composable
    private fun Contenido(context: Context, p: PaletaWidget, numero: Int, fecha: String, secciones: List<Seccion>) {
        val abrir = actionStartActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        val tam = LocalSize.current
        val ancho = tam.width - MARGEN * 2
        val alto = tam.height - MARGEN * 2 - ALTO_CABECERA - SEPARACION

        Column(GlanceModifier.fillMaxSize().background(p.fondo).cornerRadius(22.dp).padding(MARGEN)) {
            Row(
                GlanceModifier.fillMaxWidth().height(ALTO_CABECERA).padding(horizontal = 4.dp).clickable(abrir),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("$numero", style = TextStyle(color = p.destacado, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(8.dp))
                Text(fecha, maxLines = 1, style = TextStyle(color = p.tinta, fontSize = 13.sp, fontWeight = FontWeight.Medium))
            }
            Spacer(GlanceModifier.height(SEPARACION))
            Mosaico(p, secciones, ancho, alto, abrir)
        }
    }

    @Composable
    private fun Mosaico(p: PaletaWidget, s: List<Seccion>, w: Dp, h: Dp, abrir: Action) {
        when (s.size) {
            0 -> Vacio(p, w, h, abrir)
            1 -> Bloque(p, s[0], w, h, abrir)
            2 -> {
                val (a, b) = s
                if (w >= h * 0.9f) {
                    val wa = parte(w - SEPARACION, peso(a), peso(b))
                    Row {
                        Bloque(p, a, wa, h, abrir)
                        Spacer(GlanceModifier.width(SEPARACION))
                        Bloque(p, b, w - SEPARACION - wa, h, abrir)
                    }
                } else {
                    val ha = parte(h - SEPARACION, peso(a), peso(b))
                    Column {
                        Bloque(p, a, w, ha, abrir)
                        Spacer(GlanceModifier.height(SEPARACION))
                        Bloque(p, b, w, h - SEPARACION - ha, abrir)
                    }
                }
            }
            else -> {
                when {
                    // Muy ancho: tres columnas.
                    w >= h * 2.2f -> {
                        val anchos = repartir(w - SEPARACION * 2, s.map { peso(it) })
                        Row {
                            s.forEachIndexed { i, sec ->
                                if (i > 0) Spacer(GlanceModifier.width(SEPARACION))
                                Bloque(p, sec, anchos[i], h, abrir)
                            }
                        }
                    }
                    // Muy alto: tres filas.
                    h >= w * 1.6f -> {
                        val altos = repartir(h - SEPARACION * 2, s.map { peso(it) })
                        Column {
                            s.forEachIndexed { i, sec ->
                                if (i > 0) Spacer(GlanceModifier.height(SEPARACION))
                                Bloque(p, sec, w, altos[i], abrir)
                            }
                        }
                    }
                    // Lo normal: el más cargado a lo ancho y los otros dos abajo, lado a lado.
                    else -> {
                        val grande = s.maxBy { peso(it) }
                        val (o1, o2) = s - grande
                        val hArriba = parte(h - SEPARACION, peso(grande), maxOf(peso(o1), peso(o2)), minimo = 0.4f)
                        val hAbajo = h - SEPARACION - hArriba
                        val w1 = parte(w - SEPARACION, peso(o1), peso(o2))
                        Column {
                            Bloque(p, grande, w, hArriba, abrir)
                            Spacer(GlanceModifier.height(SEPARACION))
                            Row {
                                Bloque(p, o1, w1, hAbajo, abrir)
                                Spacer(GlanceModifier.width(SEPARACION))
                                Bloque(p, o2, w - SEPARACION - w1, hAbajo, abrir)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Vacio(p: PaletaWidget, w: Dp, h: Dp, abrir: Action) {
        Column(
            GlanceModifier.size(w, h).background(p.bloque).cornerRadius(16.dp).padding(horizontal = PAD_H, vertical = PAD_V).clickable(abrir),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Nada pendiente", style = TextStyle(color = p.tinta, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Text("Ni eventos, ni tareas, ni notas por hoy", maxLines = 2, style = TextStyle(color = p.suave, fontSize = 12.sp))
        }
    }

    @Composable
    private fun Bloque(p: PaletaWidget, s: Seccion, w: Dp, h: Dp, abrir: Action) {
        val fondo = when (s.clase) {
            Clase.AGENDA -> p.bloque
            Clase.TAREAS -> p.tareas
            Clase.NOTAS -> p.notas
        }
        val disponible = h - PAD_V * 2 - ALTO_TITULO
        // Con lugar de sobra cada fila muestra también el lugar; si no, una línea por fila.
        val altoDoble = s.filas.sumOf { (if (it.detalle != null) ALTO_FILA_DOBLE else ALTO_FILA).value.toDouble() }
        val detallado = s.filas.size <= MAX_FILAS && altoDoble <= disponible.value
        val entran = if (detallado) s.filas.size
        else (disponible.value / ALTO_FILA.value).toInt().coerceIn(0, MAX_FILAS)
        val visibles = if (s.filas.size > entran) s.filas.take((entran - 1).coerceAtLeast(0)) else s.filas
        val faltan = s.filas.size - visibles.size

        Column(
            GlanceModifier.size(w, h).background(fondo).cornerRadius(16.dp)
                .padding(horizontal = PAD_H, vertical = PAD_V).clickable(abrir),
        ) {
            Row(GlanceModifier.fillMaxWidth().height(ALTO_TITULO), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s.titulo, maxLines = 1,
                    style = TextStyle(color = p.tinta, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.defaultWeight(),
                )
                Text("${s.filas.size}", style = TextStyle(color = p.suave, fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
            visibles.forEach { f -> FilaBloque(p, s.clase, f, detallado && f.detalle != null, abrir) }
            if (faltan > 0 && entran > 0) {
                Row(GlanceModifier.fillMaxWidth().height(ALTO_FILA), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (visibles.isEmpty()) "$faltan en total" else "y $faltan más", style = TextStyle(color = p.suave, fontSize = 12.sp))
                }
            }
        }
    }

    @Composable
    private fun FilaBloque(p: PaletaWidget, clase: Clase, f: Fila, conDetalle: Boolean, abrir: Action) {
        Row(
            GlanceModifier.fillMaxWidth().height(if (conDetalle) ALTO_FILA_DOBLE else ALTO_FILA),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (clase) {
                Clase.AGENDA -> Text(
                    f.hora ?: "", maxLines = 1,
                    style = TextStyle(color = if (f.horaFuerte) p.acento else p.suave, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.width(ANCHO_HORA),
                )
                // El círculo marca la tarea como hecha sin abrir la app.
                Clase.TAREAS -> Box(
                    GlanceModifier.width(24.dp).height(ALTO_FILA)
                        .clickable(actionRunCallback<CompletarTarea>(actionParametersOf(CompletarTarea.ID to (f.tareaId ?: 0L)))),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Image(
                        ImageProvider(iconoBitmap(LocalContext.current, R.drawable.ic_circulo_widget, 16)),
                        contentDescription = "Marcar como hecha",
                        modifier = GlanceModifier.size(15.dp), colorFilter = ColorFilter.tint(p.tinta),
                    )
                }
                Clase.NOTAS -> {
                    Box(GlanceModifier.size(5.dp).background(p.tinta).cornerRadius(3.dp)) {}
                    Spacer(GlanceModifier.width(9.dp))
                }
            }
            f.color?.let { k ->
                Box(GlanceModifier.width(3.dp).height(14.dp).background(p.persona(k)).cornerRadius(2.dp)) {}
                Spacer(GlanceModifier.width(6.dp))
            }
            Column(GlanceModifier.defaultWeight().clickable(abrir)) {
                Text(f.texto, maxLines = 1, style = TextStyle(color = p.tinta, fontSize = 13.sp))
                if (conDetalle) Text(f.detalle ?: "", maxLines = 1, style = TextStyle(color = p.suave, fontSize = 11.sp))
            }
            f.etiqueta?.let {
                Spacer(GlanceModifier.width(6.dp))
                Text(it, maxLines = 1, style = TextStyle(color = p.alerta, fontSize = 11.sp, fontWeight = FontWeight.Bold))
            }
        }
    }

    companion object {
        /** Redibuja todos los widgets del día (al cambiar tareas, eventos, notas o el tema). */
        suspend fun actualizar(context: Context) = PendientesWidget().updateAll(context)
    }
}

/** Peso de un bloque: cuántas filas tiene (con un piso, para que uno de 1 no quede mínimo). */
private fun peso(s: Seccion) = s.filas.size.coerceAtLeast(1)

/** La parte de [total] que le toca al primero de dos, entre [minimo] y 1 − [minimo]. */
private fun parte(total: Dp, a: Int, b: Int, minimo: Float = 0.35f): Dp =
    total * (a.toFloat() / (a + b)).coerceIn(minimo, 1 - minimo)

/** Reparte [total] entre varios según su peso, con un piso del 22 % para cada uno. */
private fun repartir(total: Dp, pesos: List<Int>): List<Dp> {
    val suma = pesos.sum().toFloat()
    val crudos = pesos.map { maxOf(it / suma, 0.22f) }
    val norm = crudos.sum()
    return crudos.map { total * (it / norm) }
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
