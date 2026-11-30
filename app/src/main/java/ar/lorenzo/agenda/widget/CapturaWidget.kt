package ar.lorenzo.agenda.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ar.lorenzo.agenda.ui.MainActivity

/** Widget de inicio: dos botones grandes para capturar rápido. */
class CapturaWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Contenido(context) }
    }

    @Composable
    private fun Contenido(context: Context) {
        Row(
            GlanceModifier.fillMaxSize().background(Color(0xFF2F5D50)).cornerRadius(24.dp).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Boton(context, "🎙  Dictar", MainActivity.ACCION_DICTAR, Color(0xFF8FD3B6), GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(8.dp))
            Boton(context, "✏️  Escribir", MainActivity.ACCION_ESCRIBIR, Color(0xFFE3F2EC), GlanceModifier.defaultWeight())
        }
    }

    @Composable
    private fun Boton(context: Context, texto: String, accion: String, fondo: Color, modifier: GlanceModifier) {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("agenda://$accion"))
            .putExtra(MainActivity.EXTRA_ACCION, accion)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        Box(
            modifier.fillMaxHeight().background(fondo).cornerRadius(18.dp).clickable(actionStartActivity(intent)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                texto,
                style = TextStyle(color = ColorProvider(Color(0xFF12332A)), fontSize = 17.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

class CapturaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CapturaWidget()
}
