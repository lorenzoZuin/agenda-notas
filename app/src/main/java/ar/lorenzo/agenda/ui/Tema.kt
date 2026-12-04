@file:OptIn(ExperimentalTextApi::class)

package ar.lorenzo.agenda.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.lorenzo.agenda.R

/*
 * Identidad "Bento": la pantalla se arma con bloques de color de esquinas redondeadas, sin bordes
 * ni sombras. Cada tema sale de un solo tono y sus vecinos en el círculo cromático (esquema análogo),
 * medidos en OKLCH para que los bloques de color tengan la misma luminosidad y saturación:
 *  - Coral (claro): todo cálido alrededor del coral (36°). Neutros crema teñidos de coral,
 *    pendientes en arena (72°), notas en rosa (355°) y eventos en durazno (36°).
 *  - Noche (oscuro): todo alrededor del violeta (286°). Neutros grafito teñidos de violeta,
 *    pendientes en índigo (262°), notas en ciruela (318°) y eventos en violeta (286°).
 * El único color fuerte es el del tono base (la fecha, el micrófono, lo próximo); el resto son
 * bloques suaves. La alerta es el único tono de afuera de la familia, para que se note.
 * Contraste (WCAG): la tinta pasa 12:1 sobre cualquier bloque y la tinta suave, 5:1.
 */

@Immutable
data class Colores(
    val oscuro: Boolean,
    /** Fondo de la pantalla, entre los bloques. */
    val fondo: Color,
    /** Bloques neutros (agenda, "ahora sigue", ajustes). */
    val bloque: Color,
    val tinta: Color,
    val tintaSuave: Color,
    /** Líneas finas y pistas vacías. */
    val regla: Color,
    /** Micrófono, lo próximo, la pestaña activa, botones. */
    val acento: Color,
    val acentoSuave: Color,
    val sobreAcento: Color,
    /** El bloque de la fecha y los eventos en la franja del día. */
    val destacado: Color,
    val sobreDestacado: Color,
    /** Texto secundario sobre el destacado. */
    val destacadoSuave: Color,
    /** Bloques suaves de cada tipo: misma luminosidad, tonos vecinos. */
    val bloqueEventos: Color,
    val bloqueTareas: Color,
    val bloqueNotas: Color,
    /** Barritas de color de los eventos, alternadas. */
    val barra1: Color,
    val barra2: Color,
    val alerta: Color,
)

val ColoresCoral = Colores(
    oscuro = false,
    fondo = Color(0xFFF6F1ED),
    bloque = Color(0xFFFFFFFF),
    tinta = Color(0xFF1B1B1B),
    tintaSuave = Color(0xFF655B56),
    regla = Color(0xFFE8DFD9),
    acento = Color(0xFFC2421F),
    acentoSuave = Color(0xFFFEE0D8),
    sobreAcento = Color(0xFFFFFFFF),
    destacado = Color(0xFFF2643F),
    sobreDestacado = Color(0xFF1B1B1B),
    destacadoSuave = Color(0xFF4E2116),
    bloqueEventos = Color(0xFFFDD8CD),
    bloqueTareas = Color(0xFFFEDFB9),
    bloqueNotas = Color(0xFFFCD3E1),
    barra1 = Color(0xFFF18B70),
    barra2 = Color(0xFFF7BF77),
    alerta = Color(0xFFAC3225),
)

val ColoresNoche = Colores(
    oscuro = true,
    fondo = Color(0xFF0E0D14),
    bloque = Color(0xFF181822),
    tinta = Color(0xFFEEEEF5),
    tintaSuave = Color(0xFFA5A5BD),
    regla = Color(0xFF292837),
    acento = Color(0xFFB3A6FF),
    acentoSuave = Color(0xFF2B2751),
    sobreAcento = Color(0xFF0E0D14),
    destacado = Color(0xFF7C5CFF),
    sobreDestacado = Color(0xFFFFFFFF),
    destacadoSuave = Color(0xFFECECFF),
    bloqueEventos = Color(0xFF2B2751),
    bloqueTareas = Color(0xFF1A2B49),
    bloqueNotas = Color(0xFF38213F),
    barra1 = Color(0xFF8072E6),
    barra2 = Color(0xFFB170BB),
    alerta = Color(0xFFF89996),
)

val LocalColores = staticCompositionLocalOf { ColoresCoral }

/** Tema elegido en Ajustes. */
enum class ModoTema(val clave: String, val etiqueta: String) {
    CLARO("claro", "Claro"),
    OSCURO("oscuro", "Oscuro"),
    SISTEMA("sistema", "Según el teléfono");

    companion object {
        fun de(clave: String?) = entries.firstOrNull { it.clave == clave } ?: SISTEMA
    }
}

// Fuentes variables (un solo archivo por familia; el peso se elige con la variación "wght").
private fun variable(res: Int, vararg pesos: Int) = FontFamily(
    pesos.map { w -> Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) }
)

val SpaceGrotesk = variable(R.font.space_grotesk, 400, 500, 600, 700)
val Sora = variable(R.font.sora, 400, 500, 600, 700, 800)

/** La familia del tema actual: Space Grotesk en Coral, Sora en Noche. */
val LocalFuente = staticCompositionLocalOf { SpaceGrotesk }

/** Horas con cifras tabulares para que las columnas queden alineadas. */
val EstiloHora: TextStyle
    @Composable get() = TextStyle(
        fontFamily = LocalFuente.current, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    )

private fun tipografia(f: FontFamily) = Typography(
    // El número del día, dentro del bloque de la fecha.
    displayLarge = TextStyle(fontFamily = f, fontWeight = FontWeight.ExtraBold, fontSize = 84.sp, lineHeight = 80.sp, letterSpacing = (-3).sp),
    headlineSmall = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = f, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = f, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = f, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp),
)

private val Formas = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun esOscuro(modo: ModoTema): Boolean = when (modo) {
    ModoTema.CLARO -> false
    ModoTema.OSCURO -> true
    ModoTema.SISTEMA -> isSystemInDarkTheme()
}

@Composable
fun TemaAgenda(modo: ModoTema, content: @Composable () -> Unit) {
    val c = if (esOscuro(modo)) ColoresNoche else ColoresCoral
    val fuente = if (c.oscuro) Sora else SpaceGrotesk
    val base = if (c.oscuro) darkColorScheme() else lightColorScheme()
    val esquema = base.copy(
        primary = c.acento, onPrimary = c.sobreAcento,
        primaryContainer = c.acentoSuave, onPrimaryContainer = c.tinta,
        secondary = c.destacado, onSecondary = c.sobreDestacado,
        secondaryContainer = c.acentoSuave, onSecondaryContainer = c.tinta,
        background = c.fondo, onBackground = c.tinta,
        surface = c.fondo, onSurface = c.tinta, onSurfaceVariant = c.tintaSuave,
        surfaceVariant = c.bloque, surfaceContainer = c.bloque, surfaceContainerHigh = c.bloque,
        surfaceContainerHighest = c.acentoSuave, surfaceContainerLow = c.bloque,
        outline = c.tintaSuave, outlineVariant = c.regla, error = c.alerta,
    )
    CompositionLocalProvider(LocalColores provides c, LocalFuente provides fuente) {
        MaterialTheme(colorScheme = esquema, typography = tipografia(fuente), shapes = Formas, content = content)
    }
}
