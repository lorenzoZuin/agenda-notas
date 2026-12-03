package ar.lorenzo.agenda.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ar.lorenzo.agenda.R
import ar.lorenzo.agenda.ui.MainActivity

/** Widget de inicio: cuatro botones para capturar rápido (dictar, escribir, tarea y nota). */
class CapturaWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Contenido(context) }
    }

    /**
     * La celda del launcher es alta: se deja transparente y se dibuja una barra delgada al medio,
     * como los widgets de búsqueda.
     */
    @Composable
    private fun Contenido(context: Context) {
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // Con lugar alcanza para ícono y nombre; en un widget angosto quedan solo los íconos.
            val conTexto = LocalSize.current.width >= ANCHO_CON_TEXTO
            Row(
                GlanceModifier.fillMaxWidth().height(48.dp).background(Color(0xFFE9E5DE)).cornerRadius(24.dp).padding(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BOTONES.forEachIndexed { i, b ->
                    if (i > 0) Spacer(GlanceModifier.width(5.dp))
                    Boton(context, b, conTexto, GlanceModifier.defaultWeight())
                }
            }
        }
    }

    @Composable
    private fun Boton(context: Context, b: BotonCaptura, conTexto: Boolean, modifier: GlanceModifier) {
        val accion = b.accion
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("agenda://$accion"))
            .putExtra(MainActivity.EXTRA_ACCION, accion)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        Row(
            modifier.fillMaxHeight().background(b.fondo).cornerRadius(19.dp).clickable(actionStartActivity(intent)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(ImageProvider(iconoBitmap(context, b.icono)), contentDescription = b.texto, modifier = GlanceModifier.size(20.dp))
            if (conTexto) {
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    b.texto, maxLines = 1,
                    style = TextStyle(color = ColorProvider(Color(0xFF1B1B1B)), fontSize = 14.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
    }

    /**
     * El ícono va como imagen dentro del widget y no como ID de recurso: al actualizar el APK los
     * IDs se corren y el launcher, con el dibujo viejo guardado, dejaba los botones sin ícono.
     */
    private fun iconoBitmap(context: Context, icono: Int) =
        ContextCompat.getDrawable(context, icono)!!.let { d ->
            val px = (20 * context.resources.displayMetrics.density).toInt()
            d.toBitmap(px, px)
        }

    companion object {
        /** Ancho desde el que entran ícono y nombre en los cuatro botones. */
        private val ANCHO_CON_TEXTO = 340.dp

        private val BOTONES = listOf(
            BotonCaptura("Dictar", R.drawable.ic_mic_widget, MainActivity.ACCION_DICTAR, Color(0xFFF2643F)),
            BotonCaptura("Escribir", R.drawable.ic_editar_widget, MainActivity.ACCION_ESCRIBIR, Color(0xFFFFFFFF)),
            BotonCaptura("Tarea", R.drawable.ic_tarea_widget, MainActivity.ACCION_TAREA, Color(0xFFFBE38E)),
            BotonCaptura("Nota", R.drawable.ic_nota_widget, MainActivity.ACCION_NOTA, Color(0xFFC9E4F5)),
        )

        suspend fun actualizar(context: Context) = CapturaWidget().updateAll(context)
    }
}

private class BotonCaptura(val texto: String, val icono: Int, val accion: String, val fondo: Color)

class CapturaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CapturaWidget()
}
