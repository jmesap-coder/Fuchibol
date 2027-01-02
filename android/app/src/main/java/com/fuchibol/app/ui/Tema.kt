package com.fuchibol.app.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.fuchibol.app.R

/**
 * Una hoja de resultados: papel blanco, tinta negra, letra con serifa, filetes que separan y cifras grandes. El color lo ponen los equipos.
 * El único color propio es el bermellón, y solo significa una cosa: se está jugando ahora.
 * No hay tarjetas: lo que importa va sobre la pizarra oscura ([Pizarra]) y el resto, directo sobre el papel.
 */
data class Paleta(
    val fondo: Color, val hoja: Color, val hueco: Color, val tinta: Color, val suave: Color, val linea: Color,
    /** Botones y lo elegido. */
    val acento: Color, val sobreAcento: Color,
    /** En la pantalla de un partido se cambian por los colores de los dos equipos; ver [ConColores]. */
    val local: Color, val empate: Color, val visita: Color,
    val vivo: Color, val bien: Color, val mal: Color, val amarilla: Color, val noche: Boolean,
)

internal val Dia = Paleta(
    fondo = Color(0xFFFFFFFF), hoja = Color(0xFFFFFFFF), hueco = Color(0xFFF1F2F3), tinta = Color(0xFF111315), suave = Color(0xFF5E646D), linea = Color(0xFFE0E2E5),
    acento = Color(0xFF111315), sobreAcento = Color(0xFFFFFFFF), local = Color(0xFF23272E), empate = Color(0xFFA6ACB5), visita = Color(0xFF7D8694),
    vivo = Color(0xFFD5320F), bien = Color(0xFF137A4F), mal = Color(0xFFC0323C), amarilla = Color(0xFFE0A800), noche = false,
)
internal val Noche = Paleta(
    fondo = Color(0xFF0B0C0E), hoja = Color(0xFF0B0C0E), hueco = Color(0xFF1E2125), tinta = Color(0xFFF1F2F4), suave = Color(0xFF9BA1AB), linea = Color(0xFF2A2D33),
    acento = Color(0xFFF1F2F4), sobreAcento = Color(0xFF111315), local = Color(0xFFE4E6EA), empate = Color(0xFF6C737E), visita = Color(0xFF8B94A3),
    vivo = Color(0xFFFF6B4A), bien = Color(0xFF45BF87), mal = Color(0xFFEE6E76), amarilla = Color(0xFFF0BE2E), noche = true,
)
/** El tablero del estadio: oscuro en los dos modos. De noche es un escalón más claro que el fondo, para que se siga distinguiendo. */
internal val Tablero = Noche.copy(fondo = Color(0xFF111315), hoja = Color(0xFF111315), hueco = Color(0xFF26292E), linea = Color(0xFF33373D))
internal val TableroNoche = Noche.copy(fondo = Color(0xFF17191D), hoja = Color(0xFF17191D), hueco = Color(0xFF282C31), linea = Color(0xFF34383F))

val LocalPaleta = staticCompositionLocalOf { Dia }
val C: Paleta @Composable @ReadOnlyComposable get() = LocalPaleta.current

/** Source Serif 4. Los archivos salen de herramientas/letras.py. */
private val Letra = FontFamily(Font(R.font.texto_400, FontWeight.Normal), Font(R.font.texto_500, FontWeight.Medium), Font(R.font.texto_600, FontWeight.SemiBold), Font(R.font.texto_700, FontWeight.Bold))
/** La misma letra en su corte para tamaños grandes, con más contraste: marcadores, porcentajes y títulos. */
internal val Grande = FontFamily(Font(R.font.cifra_500, FontWeight.Medium), Font(R.font.cifra_700, FontWeight.Bold))

object T {
    /** Números y etiquetas. Desde 18 usa el corte grande; las cifras son de ancho fijo para que las columnas queden alineadas. */
    fun cifra(tam: Int, peso: FontWeight = FontWeight.SemiBold) =
        if (tam >= 18) TextStyle(fontFamily = Grande, fontWeight = if (peso >= FontWeight.SemiBold) FontWeight.Bold else FontWeight.Medium, fontSize = tam.sp, lineHeight = (tam * if (tam > 30) 1.02f else 1.12f).sp, fontFeatureSettings = "tnum")
        else c(tam.toFloat(), peso, tam * 1.25f)
    private fun c(tam: Float, peso: FontWeight, alto: Float) = TextStyle(fontFamily = Letra, fontWeight = peso, fontSize = tam.sp, lineHeight = alto.sp, fontFeatureSettings = "tnum")
    val pantalla = cifra(34)
    val titulo = cifra(28)
    val seccion = cifra(21)
    val fuerte = c(15f, FontWeight.SemiBold, 20f)
    val normal = c(15f, FontWeight.Normal, 21.5f)
    val medio = c(15f, FontWeight.Medium, 20f)
    val chico = c(12.5f, FontWeight.Medium, 16f)
    val nota = c(13f, FontWeight.Normal, 18.5f)
}

@Composable
fun esNoche(modo: Int) = when (modo) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }

@Composable
fun Tema(modo: Int, contenido: @Composable () -> Unit) {
    val p = if (esNoche(modo)) Noche else Dia
    val esquema = (if (p.noche) darkColorScheme() else lightColorScheme()).copy(
        primary = p.acento, onPrimary = p.sobreAcento, background = p.fondo, onBackground = p.tinta,
        surface = p.hoja, onSurface = p.tinta, onSurfaceVariant = p.suave, outline = p.suave, outlineVariant = p.linea,
        secondaryContainer = p.hueco, onSecondaryContainer = p.tinta, surfaceVariant = p.hueco, surfaceContainerHighest = p.hueco,
        surfaceContainer = p.hoja, surfaceContainerHigh = p.hoja, surfaceContainerLow = p.hoja, error = p.mal,
    )
    CompositionLocalProvider(LocalPaleta provides p) {
        MaterialTheme(colorScheme = esquema) { CompositionLocalProvider(LocalContentColor provides p.tinta, LocalTextStyle provides T.normal, content = contenido) }
    }
}

private var pizarras = 0

/** El tablero: lo que hay adentro se pinta con la paleta oscura, sea de día o de noche. [arriba]: llega hasta la barra de estado, que pasa a íconos claros. */
@Composable
fun Pizarra(modifier: Modifier = Modifier, arriba: Boolean = false, contenido: @Composable ColumnScope.() -> Unit) {
    val p = if (C.noche) TableroNoche else Tablero; val dia = !C.noche
    if (arriba) {
        val v = LocalView.current
        DisposableEffect(v, dia) {
            fun poner() { (v.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, v).isAppearanceLightStatusBars = dia && pizarras == 0 } }
            pizarras++; poner(); onDispose { pizarras--; poner() }
        }
    }
    CompositionLocalProvider(LocalPaleta provides p, LocalContentColor provides p.tinta) { Column(modifier.fillMaxWidth().background(p.fondo), content = contenido) }
}
