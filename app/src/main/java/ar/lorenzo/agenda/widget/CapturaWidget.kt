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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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

/** Widget de inicio: dos botones grandes para capturar rápido. */
class CapturaWidget : GlanceAppWidget() {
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
            Row(
                GlanceModifier.fillMaxWidth().height(48.dp).background(Color(0xFFE9E5DE)).cornerRadius(24.dp).padding(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Boton(context, "Dictar", R.drawable.ic_mic_widget, MainActivity.ACCION_DICTAR, Color(0xFFF2643F), GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(5.dp))
                Boton(context, "Escribir", R.drawable.ic_editar_widget, MainActivity.ACCION_ESCRIBIR, Color(0xFFFFFFFF), GlanceModifier.defaultWeight())
            }
        }
    }

    @Composable
    private fun Boton(context: Context, texto: String, icono: Int, accion: String, fondo: Color, modifier: GlanceModifier) {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("agenda://$accion"))
            .putExtra(MainActivity.EXTRA_ACCION, accion)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        Row(
            modifier.fillMaxHeight().background(fondo).cornerRadius(19.dp).clickable(actionStartActivity(intent)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(ImageProvider(iconoBitmap(context, icono)), contentDescription = null, modifier = GlanceModifier.size(20.dp))
            Spacer(GlanceModifier.width(8.dp))
            Text(
                texto,
                style = TextStyle(color = ColorProvider(Color(0xFF1B1B1B)), fontSize = 15.sp, fontWeight = FontWeight.Bold),
            )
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
        suspend fun actualizar(context: Context) = CapturaWidget().updateAll(context)
    }
}

class CapturaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CapturaWidget()
}
