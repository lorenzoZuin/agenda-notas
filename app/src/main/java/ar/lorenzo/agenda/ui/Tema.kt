package ar.lorenzo.agenda.ui

import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import ar.lorenzo.agenda.R

/*
 * Identidad: una agenda de bolsillo de tapa verde.
 * Pino para la estructura, hoja gris salvia de fondo, reglas finas como las de una agenda,
 * y bronce (el broche) solo para el micrófono y lo que viene a continuación.
 */

@Immutable
data class Colores(
    val pino: Color,
    val pinoSuave: Color,
    val hoja: Color,
    val papel: Color,
    val tinta: Color,
    val tintaSuave: Color,
    val regla: Color,
    val bronce: Color,
    val bronceSuave: Color,
    val sobreBronce: Color,
    val alerta: Color,
)

val ColoresClaros = Colores(
    pino = Color(0xFF1F4A3F),
    pinoSuave = Color(0xFFD5E4DC),
    hoja = Color(0xFFEEF2EE),
    papel = Color(0xFFF8FAF7),
    tinta = Color(0xFF17241F),
    tintaSuave = Color(0xFF55675F),
    regla = Color(0xFFCFD9D3),
    bronce = Color(0xFFC99A2E),
    bronceSuave = Color(0xFFF2E4BF),
    sobreBronce = Color(0xFF14332B),
    alerta = Color(0xFFB3412E),
)

val ColoresOscuros = Colores(
    pino = Color(0xFF8CC4AE),
    pinoSuave = Color(0xFF203A32),
    hoja = Color(0xFF0F1E19),
    papel = Color(0xFF162A23),
    tinta = Color(0xFFE3EBE6),
    tintaSuave = Color(0xFF9DB0A7),
    regla = Color(0xFF2A4038),
    bronce = Color(0xFFE0B656),
    bronceSuave = Color(0xFF3B3220),
    sobreBronce = Color(0xFF14332B),
    alerta = Color(0xFFF08A73),
)

val LocalColores = staticCompositionLocalOf { ColoresClaros }

val Bricolage = FontFamily(
    Font(R.font.bricolage_medium, FontWeight.Medium),
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
    Font(R.font.bricolage_extrabold, FontWeight.ExtraBold),
)

val Atkinson = FontFamily(
    Font(R.font.atkinson_regular, FontWeight.Normal),
    Font(R.font.atkinson_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.atkinson_bold, FontWeight.Bold),
)

/** Horas con cifras tabulares para que la columna de la línea de tiempo quede alineada. */
val EstiloHora = TextStyle(
    fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp,
    fontFeatureSettings = "tnum",
)

private val Tipografia = Typography(
    // El número del día: la pieza memorable de la pantalla.
    displayLarge = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold, fontSize = 76.sp, lineHeight = 72.sp, letterSpacing = (-3).sp),
    headlineSmall = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Atkinson, fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Atkinson, fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Atkinson, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
)

private val Formas = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TemaAgenda(content: @Composable () -> Unit) {
    val oscuro = isSystemInDarkTheme()
    val c = if (oscuro) ColoresOscuros else ColoresClaros
    val esquema = if (oscuro) {
        darkColorScheme(
            primary = c.pino, onPrimary = Color(0xFF0D2A22),
            primaryContainer = c.pinoSuave, onPrimaryContainer = c.tinta,
            secondary = c.bronce, onSecondary = c.sobreBronce,
            secondaryContainer = c.bronceSuave, onSecondaryContainer = c.tinta,
            background = c.hoja, onBackground = c.tinta,
            surface = c.hoja, onSurface = c.tinta, onSurfaceVariant = c.tintaSuave,
            surfaceVariant = c.papel, surfaceContainer = c.papel, surfaceContainerHigh = c.papel,
            surfaceContainerHighest = c.pinoSuave, surfaceContainerLow = c.papel,
            outline = c.tintaSuave, outlineVariant = c.regla, error = c.alerta,
        )
    } else {
        lightColorScheme(
            primary = c.pino, onPrimary = Color.White,
            primaryContainer = c.pinoSuave, onPrimaryContainer = c.tinta,
            secondary = c.bronce, onSecondary = c.sobreBronce,
            secondaryContainer = c.bronceSuave, onSecondaryContainer = c.tinta,
            background = c.hoja, onBackground = c.tinta,
            surface = c.hoja, onSurface = c.tinta, onSurfaceVariant = c.tintaSuave,
            surfaceVariant = c.papel, surfaceContainer = c.papel, surfaceContainerHigh = c.papel,
            surfaceContainerHighest = c.pinoSuave, surfaceContainerLow = c.papel,
            outline = c.tintaSuave, outlineVariant = c.regla, error = c.alerta,
        )
    }
    CompositionLocalProvider(LocalColores provides c) {
        MaterialTheme(colorScheme = esquema, typography = Tipografia, shapes = Formas, content = content)
    }
}
