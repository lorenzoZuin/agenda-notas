package ar.lorenzo.agenda.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.unit.ColorProvider
import ar.lorenzo.agenda.app
import ar.lorenzo.agenda.texto.ColorPersona
import ar.lorenzo.agenda.ui.Colores
import ar.lorenzo.agenda.ui.ColoresCoral
import ar.lorenzo.agenda.ui.ColoresNoche
import ar.lorenzo.agenda.ui.ModoTema
import androidx.glance.color.ColorProvider as ColorDiaNoche

/**
 * Colores de los widgets: los mismos roles que la app (`Colores`), según el tema elegido en Ajustes.
 * Con "Según el teléfono" cada color trae su versión de día (Coral) y de noche (Noche).
 */
class PaletaWidget(private val modo: ModoTema) {
    private fun rol(r: (Colores) -> Color): ColorProvider = when (modo) {
        ModoTema.CLARO -> ColorProvider(r(ColoresCoral))
        ModoTema.OSCURO -> ColorProvider(r(ColoresNoche))
        ModoTema.SISTEMA -> ColorDiaNoche(day = r(ColoresCoral), night = r(ColoresNoche))
    }

    val fondo = rol { it.fondo }
    val bloque = rol { it.bloque }
    val tinta = rol { it.tinta }
    val suave = rol { it.tintaSuave }
    val regla = rol { it.regla }
    val acento = rol { it.acento }
    val destacado = rol { it.destacado }
    val sobreDestacado = rol { it.sobreDestacado }
    val tareas = rol { it.bloqueTareas }
    val notas = rol { it.bloqueNotas }
    val alerta = rol { it.alerta }

    /** Barrita de los eventos de otra persona, con su color. */
    fun persona(k: ColorPersona) = rol { if (it.oscuro) Color(k.fuerteNoche) else Color(k.fuerteCoral) }

    companion object {
        fun de(context: Context) = PaletaWidget(ModoTema.de(context.app.ajustes.tema))
    }
}

/**
 * Los íconos van como imagen dentro del widget y no como ID de recurso: al actualizar el APK los
 * IDs se corren y el launcher, con el dibujo viejo guardado, dejaba los botones sin ícono.
 * Se dibujan en un solo color y se tiñen con la paleta.
 */
fun iconoBitmap(context: Context, icono: Int, dp: Int = 20) =
    ContextCompat.getDrawable(context, icono)!!.let { d ->
        val px = (dp * context.resources.displayMetrics.density).toInt()
        d.toBitmap(px, px)
    }
