package com.fuchibol.app.ui

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.fuchibol.app.datos.Equipo
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.juego.pct3

val LocalEstado = staticCompositionLocalOf<Estado> { error("sin estado") }

private val TELAS = mapOf(
    "ro" to 0xFFB9232F, "bl" to 0xFFF0F1EF, "az" to 0xFF234F99, "am" to 0xFF14234B, "ce" to 0xFF7FB0D6, "ne" to 0xFF1B1B1D, "ve" to 0xFF17744A,
    "ye" to 0xFFE8BE34, "na" to 0xFFDB7426, "gr" to 0xFF7A1733, "mo" to 0xFF573485, "rs" to 0xFFE0A2B5, "gi" to 0xFF9AA0A4, "mr" to 0xFF6B3F24, "ma" to 0xFF5A3522,
)
private fun tela(k: String) = if (k.startsWith('#')) Color(0xFF000000 or (k.drop(1).toLongOrNull(16) ?: 0xC3C9C6)) else Color(TELAS[k] ?: 0xFFC3C9C6)

/** Mitad izquierda y su espejo: hombros caídos, manga corta y cuerpo apenas entallado. */
private fun DrawScope.silueta(): Path {
    val w = size.width / 100f; val h = size.height / 100f
    return Path().apply {
        moveTo(36f * w, 7f * h)
        cubicTo(29f * w, 10.5f * h, 22f * w, 12.5f * h, 17f * w, 16.5f * h); cubicTo(11f * w, 22f * h, 6f * w, 33f * h, 3f * w, 43f * h)
        lineTo(19f * w, 49.5f * h); cubicTo(21f * w, 45f * h, 23f * w, 41.5f * h, 25.5f * w, 38f * h)
        cubicTo(26.5f * w, 56f * h, 26f * w, 76f * h, 24.5f * w, 92f * h); cubicTo(40f * w, 95.5f * h, 60f * w, 95.5f * h, 75.5f * w, 92f * h)
        cubicTo(74f * w, 76f * h, 73.5f * w, 56f * h, 74.5f * w, 38f * h); cubicTo(77f * w, 41.5f * h, 79f * w, 45f * h, 81f * w, 49.5f * h)
        lineTo(97f * w, 43f * h); cubicTo(94f * w, 33f * h, 89f * w, 22f * h, 83f * w, 16.5f * h); cubicTo(78f * w, 12.5f * h, 71f * w, 10.5f * h, 64f * w, 7f * h)
        cubicTo(60f * w, 16f * h, 40f * w, 16f * h, 36f * w, 7f * h); close()
    }
}

private fun lado(der: Boolean, v: Float): Float = if (der) { 1f - v } else { v }

/** La camiseta del equipo con su patrón y colores, con costuras y caída de tela. Sin colores conocidos, una neutra con sus iniciales. */
@Composable
fun Camiseta(e: Equipo, tam: Dp, modifier: Modifier = Modifier) {
    val noche = C.noche; val medir = rememberTextMeasurer()
    Canvas(modifier.size(tam)) {
        val w = size.width; val h = size.height; val s = silueta(); val a = tela(e.c1); val b = tela(e.c2); val detalle = tam >= 40.dp
        fun manga(der: Boolean) = Path().apply { val x = { v: Float -> lado(der, v) * w }; moveTo(x(.33f), 0f); quadraticTo(x(.24f), h * .2f, x(.255f), h * .42f); lineTo(x(.255f), h * .6f); lineTo(x(-.02f), h * .6f); lineTo(x(-.02f), 0f); close() }
        clipPath(s) {
            drawRect(a)
            when (e.patron) {
                'R' -> for (i in 0..2) drawRect(b, Offset(w * (.305f + i * .155f), 0f), Size(w * .08f, h))
                'H' -> for (i in 0..3) drawRect(b, Offset(0f, h * (.2f + i * .2f)), Size(w, h * .1f))
                'M' -> drawRect(b, Offset(w / 2, 0f), Size(w / 2, h))
                'F' -> drawRect(b, Offset(0f, h * .42f), Size(w, h * .17f))
                'V' -> drawRect(b, Offset(w * .41f, 0f), Size(w * .18f, h))
                'B' -> drawLine(b, Offset(w * .2f, h * .1f), Offset(w * .82f, h * .92f), w * .13f)
                'G' -> { drawPath(manga(false), b); drawPath(manga(true), b) }
            }
            if (e.patron == 'L') { drawLine(b, Offset(w * .02f, h * .41f), Offset(w * .21f, h * .488f), w * .07f); drawLine(b, Offset(w * .98f, h * .41f), Offset(w * .79f, h * .488f), w * .07f) }
            // la luz entra por la izquierda y el cuerpo se oscurece hacia los costados
            drawRect(Brush.horizontalGradient(.0f to Color.Black.copy(.20f), .22f to Color.Black.copy(.04f), .40f to Color.White.copy(.09f), .62f to Color.Transparent, .78f to Color.Black.copy(.16f), 1f to Color.Black.copy(.28f)))
            drawRect(Brush.verticalGradient(0f to Color.Transparent, .7f to Color.Transparent, 1f to Color.Black.copy(.14f)))
            if (detalle) {
                val hilo = Stroke(maxOf(1f, w * .011f), cap = StrokeCap.Round); val sombra = Color.Black.copy(.20f)
                for (der in listOf(false, true)) { val x = { v: Float -> lado(der, v) * w }
                    drawPath(Path().apply { moveTo(x(.315f), h * .095f); quadraticTo(x(.245f), h * .22f, x(.255f), h * .385f) }, sombra, style = hilo)
                    drawPath(Path().apply { moveTo(x(.262f), h * .42f); quadraticTo(x(.33f), h * .52f, x(.31f), h * .66f) }, Color.Black.copy(.09f), style = Stroke(w * .03f, cap = StrokeCap.Round)) }
            }
        }
        // cuello: el interior de la espalda y el ribete
        val ribete = if (e.patron in "LRHFVB" && e.c2.isNotEmpty()) b else lerp(a, if (a.luminance() > .4f) Color.Black else Color.White, .16f)
        val abajo = Path().apply { moveTo(w * .36f, h * .07f); cubicTo(w * .40f, h * .16f, w * .60f, h * .16f, w * .64f, h * .07f) }
        drawPath(Path().apply { addPath(abajo); cubicTo(w * .57f, h * .045f, w * .43f, h * .045f, w * .36f, h * .07f); close() }, lerp(a, Color.Black, .45f))
        drawPath(abajo, ribete, style = Stroke(w * .042f, cap = StrokeCap.Round))
        drawPath(s, if (noche) Color.White.copy(.16f) else Color.Black.copy(.22f), style = Stroke(maxOf(1f, w * .012f), join = StrokeJoin.Round))
        if (e.patron == 'N') {
            val t = medir.measure(e.abr, T.cifra(1).copy(fontSize = (w * .19f).toSp(), lineHeight = (w * .22f).toSp(), color = Color(0xFF2A312E)))
            drawText(t, topLeft = Offset((w - t.size.width) / 2, h * .4f))
        }
    }
}

/** Camiseta para clubes, bandera para selecciones. */
@Composable
fun Escudo(clave: String, tam: Dp, modifier: Modifier = Modifier) {
    val e = LocalEstado.current
    if (e.esSeleccion(clave)) Box(modifier.size(tam), Alignment.Center) { Bandera(e.bandera(clave), tam * .94f) } else Camiseta(e.equipo(clave), tam, modifier)
}

private val cache = HashMap<String, ImageBitmap?>()

@Composable
fun Bandera(codigo: String?, ancho: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current; val forma = RoundedCornerShape(ancho * .08f)
    val img = remember(codigo) { codigo?.let { cache.getOrPut(it) { runCatching { ctx.assets.open("banderas/$it.webp").use(BitmapFactory::decodeStream).asImageBitmap() }.getOrNull() } } }
    val m = modifier.size(ancho, ancho * .75f).clip(forma).border(.5.dp, C.suave.copy(alpha = .35f), forma)
    if (img != null) Image(img, null, m, contentScale = ContentScale.Crop) else Box(m.background(C.linea))
}

/** La cancha vista desde arriba: corte del césped apenas visible, luz suave y, si se pide, las líneas del mediocampo y las áreas. */
@Composable
fun Modifier.cancha(lineas: Boolean = false): Modifier {
    val a = C.cesped; val b = C.cespedClaro; val cal = C.cal.copy(alpha = .13f)
    return drawBehind {
        drawRect(a); val n = maxOf(1, (size.width / 46.dp.toPx()).toInt() or 1); val f = size.width / n
        for (i in 0 until n step 2) drawRect(b, Offset(i * f, 0f), Size(f, size.height))
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(.035f), Color.Transparent, Color.Black.copy(.16f))))
        if (lineas) clipRect {
            val g = 1.2.dp.toPx(); val cx = size.width / 2; val cy = size.height * .52f; val r = 64.dp.toPx(); val trazo = Stroke(g)
            drawLine(cal, Offset(cx, 0f), Offset(cx, size.height), g); drawCircle(cal, r, Offset(cx, cy), style = trazo)
            for (i in 0..1) {
                val aw = 52.dp.toPx(); val ah = 156.dp.toPx(); val cw = 18.dp.toPx(); val ch = 76.dp.toPx()
                drawRect(cal, Offset(if (i == 0) -g else size.width - aw + g, cy - ah / 2), Size(aw, ah), style = trazo)
                drawRect(cal, Offset(if (i == 0) -g else size.width - cw + g, cy - ch / 2), Size(cw, ch), style = trazo)
                val d = 22.dp.toPx(); drawArc(cal, if (i == 0) -90f else 90f, 180f, false, Offset((if (i == 0) aw else size.width - aw) - d / 2, cy - d), Size(d, 2 * d), style = trazo)
            }
        }
    }
}

@Composable
fun BarraTres(p: DoubleArray, alto: Dp, modifier: Modifier = Modifier) {
    val c = listOf(C.local, C.empate, C.visita)
    Canvas(modifier.fillMaxWidth().height(alto)) {
        val hueco = 2.dp.toPx(); val util = size.width - 2 * hueco; var x = 0f
        for (i in 0..2) { val w = (util * p[i]).toFloat(); drawRoundRect(c[i], Offset(x, 0f), Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 4)); x += w + hueco }
    }
}

@Composable
fun Icono(@DrawableRes id: Int, texto: String?, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, tam: Dp = 24.dp) =
    Icon(painterResource(id), texto, modifier.size(tam), tint = color)

@Composable
fun BotonIcono(@DrawableRes id: Int, texto: String, color: Color = LocalContentColor.current, alTocar: () -> Unit) =
    IconButton(alTocar) { Icono(id, texto, color = color) }

@Composable
fun Hoja(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(C.hoja).padding(horizontal = 16.dp, vertical = 16.dp), content = contenido)

@Composable
fun Seccion(titulo: String, extra: String? = null, contenido: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(8.dp))
    Hoja {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(titulo, style = T.seccion, modifier = Modifier.weight(1f).semantics { heading() })
            if (extra != null) Text(extra, style = T.chico, color = C.suave)
        }
        Spacer(Modifier.height(10.dp)); contenido()
    }
}

@Composable
fun Linea(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(C.linea))

@Composable
fun Boton(texto: String, modifier: Modifier = Modifier, activo: Boolean = true, alTocar: () -> Unit) =
    Button(alTocar, modifier.heightIn(min = 48.dp), activo, RoundedCornerShape(8.dp), ButtonDefaults.buttonColors(C.local, MaterialTheme.colorScheme.onPrimary, C.linea, C.suave), contentPadding = PaddingValues(horizontal = 12.dp)) {
        Nombre(texto, T.cifra(16), LocalContentColor.current, lineas = 1, minimo = 11)
    }

@Composable
fun BotonLinea(texto: String, modifier: Modifier = Modifier, @DrawableRes icono: Int? = null, color: Color = C.tinta, alTocar: () -> Unit) =
    OutlinedButton(alTocar, modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, C.linea), contentPadding = PaddingValues(horizontal = 12.dp)) {
        if (icono != null) { Icono(icono, null, color = color, tam = 20.dp); Spacer(Modifier.width(8.dp)) }
        Nombre(texto, T.cifra(15), color, lineas = 1, minimo = 11)
    }

/** Pestañas de una pantalla: la elegida va subrayada. */
@Composable
fun Pestanas(opciones: List<String>, elegida: Int, modifier: Modifier = Modifier, alElegir: (Int) -> Unit) {
    Column(modifier.fillMaxWidth().background(C.hoja)) {
        Row(Modifier.fillMaxWidth()) {
            opciones.forEachIndexed { i, o ->
                val si = i == elegida; val c = C.local
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Tab) { alElegir(i) }.semantics { selected = si }.drawBehind { if (si) drawRect(c, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx())) }.padding(horizontal = 4.dp), Alignment.Center) {
                    Nombre(o, T.cifra(14, if (si) FontWeight.SemiBold else FontWeight.Medium), if (si) C.tinta else C.suave, lineas = 1, minimo = 10)
                }
            }
        }
        Linea()
    }
}

/** Elección corta dentro de un formulario. */
@Composable
fun Segmentos(opciones: List<String>, elegida: Int, modifier: Modifier = Modifier, alElegir: (Int) -> Unit) {
    val f = RoundedCornerShape(8.dp)
    Row(modifier.fillMaxWidth().clip(f).background(C.linea).padding(3.dp)) {
        opciones.forEachIndexed { i, o ->
            val si = i == elegida; val g = RoundedCornerShape(6.dp)
            Box(Modifier.weight(1f).heightIn(min = 42.dp).clip(g).background(if (si) (if (C.noche) C.fondo else C.hoja) else Color.Transparent).clickable(role = Role.RadioButton) { alElegir(i) }.semantics { selected = si }.padding(horizontal = 6.dp), Alignment.Center) {
                Text(o, style = T.cifra(14, if (si) FontWeight.SemiBold else FontWeight.Medium), color = if (si) C.tinta else C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Texto que se encoge antes de cortarse: hay clubes con nombres muy largos. */
@Composable
fun Nombre(texto: String, estilo: TextStyle, color: Color, modifier: Modifier = Modifier, lineas: Int = 2, minimo: Int = 13, centro: Boolean = true) =
    BasicText(texto, modifier, estilo.copy(color = color, textAlign = if (centro) TextAlign.Center else TextAlign.Start), maxLines = lineas, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = minimo.sp, maxFontSize = estilo.fontSize, stepSize = 1.sp))

/** Ficha de resultado: G, E o P. */
@Composable
fun Ficha(letra: Char, tam: Dp = 22.dp) {
    val c = when (letra) { 'G' -> C.bien; 'P' -> C.mal; else -> C.suave }
    Box(Modifier.size(tam).background(c.copy(alpha = if (C.noche) .20f else .13f), RoundedCornerShape(4.dp)).semantics { contentDescription = when (letra) { 'G' -> "Ganó"; 'P' -> "Perdió"; else -> "Empató" } }, Alignment.Center) {
        Text(letra.toString(), style = T.cifra((tam.value * .55f).toInt()), color = c, modifier = Modifier.clearAndSetSemantics { })
    }
}

/** El marcador, en cifras sobrias. Un pronóstico va más tenue que un resultado. */
@Composable
fun Tablero(a: String, b: String, tam: Int, modifier: Modifier = Modifier, color: Color = C.cal) =
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(a, style = T.cifra(tam), color = color); Text("-", style = T.cifra((tam * .8f).toInt(), FontWeight.Normal), color = color.copy(alpha = color.alpha * .55f), modifier = Modifier.padding(horizontal = (tam / 4).dp)); Text(b, style = T.cifra(tam), color = color)
    }

@Composable
fun BarraArriba(titulo: String, atras: () -> Unit, acciones: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BotonIcono(com.fuchibol.app.R.drawable.ic_atras, "Volver", C.cal, atras)
        Text(titulo, style = T.cifra(17), color = C.cal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        acciones()
    }
}

fun describir(e: Estado, l: String, v: String, p: DoubleArray): String = pct3(p).let { "Gana ${e.nombre(l)} ${it[0]} por ciento, empate ${it[1]} por ciento, gana ${e.nombre(v)} ${it[2]} por ciento" }

@Composable
fun Modifier.tocar(rol: Role = Role.Button, alTocar: () -> Unit) = clickable(role = rol, onClick = alTocar)
