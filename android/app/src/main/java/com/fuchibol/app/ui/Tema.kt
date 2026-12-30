package com.fuchibol.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.fuchibol.app.R

/** De día es la cancha a las 3 de la tarde; de noche, la misma cancha con reflectores. */
class Paleta(
    val fondo: Color, val hoja: Color, val tinta: Color, val suave: Color, val linea: Color,
    val cesped: Color, val cespedClaro: Color, val local: Color, val empate: Color, val visita: Color,
    val bien: Color, val mal: Color, val noche: Boolean,
) {
    val cal = Color(0xFFF7FAF5)
    val amarilla = Color(0xFFFFC91F)
    val tablero = if (noche) Color(0xFF050B08) else Color(0xFF0B1F16)
}

private val Dia = Paleta(
    Color(0xFFEDF1EA), Color(0xFFFFFFFF), Color(0xFF0B1F16), Color(0xFF56675D), Color(0xFFD5DDD2),
    Color(0xFF0C6B3B), Color(0xFF0F7A45), Color(0xFF0C7A42), Color(0xFFA3AEA6), Color(0xFF1D4FA3),
    Color(0xFF0C7A42), Color(0xFFC62B36), false,
)
private val Noche = Paleta(
    Color(0xFF0A1410), Color(0xFF12201A), Color(0xFFEAF2EA), Color(0xFF93A69A), Color(0xFF24362D),
    Color(0xFF0A4F2D), Color(0xFF0C5933), Color(0xFF34B36E), Color(0xFF62736A), Color(0xFF6C9BF0),
    Color(0xFF45C47F), Color(0xFFF0676F), true,
)

val LocalPaleta = staticCompositionLocalOf { Dia }
val C: Paleta @Composable @ReadOnlyComposable get() = LocalPaleta.current

private val Dorsal = FontFamily(Font(R.font.saira_extra_semibold, FontWeight.SemiBold), Font(R.font.saira_extra_bold, FontWeight.Bold), Font(R.font.saira_extra_extrabold, FontWeight.ExtraBold))
private val Cuerpo = FontFamily(Font(R.font.saira_semi_regular, FontWeight.Normal), Font(R.font.saira_semi_medium, FontWeight.Medium), Font(R.font.saira_semi_semibold, FontWeight.SemiBold), Font(R.font.saira_semi_bold, FontWeight.Bold))

/** Dos voces: la de los números en la espalda y la del programa del partido. */
object T {
    fun dorsal(tam: Int, peso: FontWeight = FontWeight.ExtraBold) = TextStyle(fontFamily = Dorsal, fontWeight = peso, fontSize = tam.sp, lineHeight = (tam * 1.08f).sp, fontFeatureSettings = "tnum")
    private fun c(tam: Float, peso: FontWeight, alto: Float) = TextStyle(fontFamily = Cuerpo, fontWeight = peso, fontSize = tam.sp, lineHeight = alto.sp, fontFeatureSettings = "tnum")
    val seccion = dorsal(23, FontWeight.Bold)
    val fuerte = c(15.5f, FontWeight.SemiBold, 20f)
    val normal = c(15f, FontWeight.Normal, 21f)
    val medio = c(15f, FontWeight.Medium, 20f)
    val chico = c(13f, FontWeight.Medium, 17f)
    val nota = c(13f, FontWeight.Normal, 18f)
}

@Composable
fun Tema(modo: Int, contenido: @Composable () -> Unit) {
    val noche = when (modo) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val p = if (noche) Noche else Dia
    val esquema = (if (noche) darkColorScheme() else lightColorScheme()).copy(
        primary = p.local, onPrimary = if (noche) Color(0xFF06140D) else Color.White, background = p.fondo, onBackground = p.tinta,
        surface = p.hoja, onSurface = p.tinta, onSurfaceVariant = p.suave, outline = p.suave, outlineVariant = p.linea,
        secondaryContainer = p.linea, onSecondaryContainer = p.tinta, surfaceVariant = p.linea, surfaceContainerHighest = p.linea,
        surfaceContainer = p.hoja, surfaceContainerHigh = p.hoja, surfaceContainerLow = p.hoja, error = p.mal,
    )
    CompositionLocalProvider(LocalPaleta provides p) {
        MaterialTheme(colorScheme = esquema) { CompositionLocalProvider(LocalContentColor provides p.tinta, LocalTextStyle provides T.normal, content = contenido) }
    }
}
