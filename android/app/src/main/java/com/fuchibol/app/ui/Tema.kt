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

/** Superficies neutras y un solo color propio, el verde. El azul solo distingue al visitante. */
class Paleta(
    val fondo: Color, val hoja: Color, val tinta: Color, val suave: Color, val linea: Color,
    val cesped: Color, val cespedClaro: Color, val local: Color, val empate: Color, val visita: Color,
    val bien: Color, val mal: Color, val noche: Boolean,
) {
    /** Texto y líneas sobre la cancha. */
    val cal = Color(0xFFF1F4F2)
    /** Solo para tarjetas amarillas y advertencias. */
    val amarilla = Color(0xFFD9AE3C)
}

private val Dia = Paleta(
    Color(0xFFF2F4F3), Color(0xFFFFFFFF), Color(0xFF151A18), Color(0xFF5C6661), Color(0xFFE1E5E3),
    Color(0xFF17392A), Color(0xFF1A3F2F), Color(0xFF1F7550), Color(0xFFAEB6B2), Color(0xFF3B5E9B),
    Color(0xFF1F7550), Color(0xFFB23A42), false,
)
private val Noche = Paleta(
    Color(0xFF0B0E0D), Color(0xFF141817), Color(0xFFE9ECEA), Color(0xFF97A19C), Color(0xFF242A28),
    Color(0xFF10251B), Color(0xFF132B20), Color(0xFF56B286), Color(0xFF59625E), Color(0xFF82A0D4),
    Color(0xFF56B286), Color(0xFFDB6C72), true,
)

val LocalPaleta = staticCompositionLocalOf { Dia }
val C: Paleta @Composable @ReadOnlyComposable get() = LocalPaleta.current

private val Letra = FontFamily(Font(R.font.barlow_regular, FontWeight.Normal), Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold), Font(R.font.barlow_bold, FontWeight.Bold))

/** Una sola familia y pocos tamaños. Las cifras son de ancho fijo para que las columnas queden alineadas. */
object T {
    fun cifra(tam: Int, peso: FontWeight = FontWeight.SemiBold) = c(tam.toFloat(), peso, tam * 1.22f)
    private fun c(tam: Float, peso: FontWeight, alto: Float) = TextStyle(fontFamily = Letra, fontWeight = peso, fontSize = tam.sp, lineHeight = alto.sp, fontFeatureSettings = "tnum")
    val titulo = c(20f, FontWeight.SemiBold, 25f)
    val seccion = c(16f, FontWeight.SemiBold, 21f)
    val fuerte = c(15f, FontWeight.SemiBold, 20f)
    val normal = c(15f, FontWeight.Normal, 21f)
    val medio = c(15f, FontWeight.Medium, 20f)
    val chico = c(12.5f, FontWeight.Medium, 16f)
    val nota = c(13f, FontWeight.Normal, 18f)
}

@Composable
fun Tema(modo: Int, contenido: @Composable () -> Unit) {
    val noche = when (modo) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val p = if (noche) Noche else Dia
    val esquema = (if (noche) darkColorScheme() else lightColorScheme()).copy(
        primary = p.local, onPrimary = if (noche) Color(0xFF07130D) else Color.White, background = p.fondo, onBackground = p.tinta,
        surface = p.hoja, onSurface = p.tinta, onSurfaceVariant = p.suave, outline = p.suave, outlineVariant = p.linea,
        secondaryContainer = p.linea, onSecondaryContainer = p.tinta, surfaceVariant = p.linea, surfaceContainerHighest = p.linea,
        surfaceContainer = p.hoja, surfaceContainerHigh = p.hoja, surfaceContainerLow = p.hoja, error = p.mal,
    )
    CompositionLocalProvider(LocalPaleta provides p) {
        MaterialTheme(colorScheme = esquema) { CompositionLocalProvider(LocalContentColor provides p.tinta, LocalTextStyle provides T.normal, content = contenido) }
    }
}
