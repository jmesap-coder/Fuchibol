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
import androidx.compose.ui.unit.*
import com.fuchibol.app.datos.Equipo
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.juego.pct3

val LocalEstado = staticCompositionLocalOf<Estado> { error("sin estado") }

private val TELAS = mapOf(
    "ro" to 0xFFCF2230, "bl" to 0xFFFAFAF7, "az" to 0xFF1D55B0, "am" to 0xFF14234B, "ce" to 0xFF79B7E6, "ne" to 0xFF1B1B1D, "ve" to 0xFF0C8A45,
    "ye" to 0xFFFFD021, "na" to 0xFFF27A1A, "gr" to 0xFF7A1733, "mo" to 0xFF5B2C8C, "rs" to 0xFFF2A3BC, "gi" to 0xFF9AA0A4, "mr" to 0xFF6B3F24, "ma" to 0xFF5A3522,
)
private fun tela(k: String) = if (k.startsWith('#')) Color(0xFF000000 or (k.drop(1).toLongOrNull(16) ?: 0xB9C4BC)) else Color(TELAS[k] ?: 0xFFB9C4BC)

private fun DrawScope.siluetaCamiseta(): Path {
    val w = size.width; val h = size.height
    return Path().apply {
        moveTo(w * .34f, h * .06f); lineTo(w * .02f, h * .24f); lineTo(w * .13f, h * .47f); lineTo(w * .25f, h * .41f); lineTo(w * .25f, h * .95f)
        lineTo(w * .75f, h * .95f); lineTo(w * .75f, h * .41f); lineTo(w * .87f, h * .47f); lineTo(w * .98f, h * .24f); lineTo(w * .66f, h * .06f)
        cubicTo(w * .60f, h * .19f, w * .40f, h * .19f, w * .34f, h * .06f); close()
    }
}

/** La camiseta del equipo, dibujada con su patrón y colores. Sin colores conocidos, camiseta de entrenamiento con sus iniciales. */
@Composable
fun Camiseta(e: Equipo, tam: Dp, modifier: Modifier = Modifier) {
    val borde = C.suave; val medir = rememberTextMeasurer()
    Canvas(modifier.size(tam)) {
        val w = size.width; val h = size.height; val s = siluetaCamiseta(); val a = tela(e.c1); val b = tela(e.c2)
        clipPath(s) {
            drawRect(a)
            when (e.patron) {
                'R' -> for (i in 0..2) drawRect(b, Offset(w * (.315f + i * .15f), 0f), Size(w * .07f, h))
                'H' -> for (i in 0..3) drawRect(b, Offset(0f, h * (.18f + i * .21f)), Size(w, h * .105f))
                'M' -> drawRect(b, Offset(w / 2, 0f), Size(w / 2, h))
                'F' -> drawRect(b, Offset(0f, h * .43f), Size(w, h * .2f))
                'V' -> drawRect(b, Offset(w * .4f, 0f), Size(w * .2f, h))
                'B' -> drawLine(b, Offset(w * .2f, h * .12f), Offset(w * .8f, h * .9f), w * .15f)
                'G' -> { drawRect(b, Offset(0f, 0f), Size(w * .25f, h)); drawRect(b, Offset(w * .75f, 0f), Size(w * .25f, h)) }
                'L' -> {
                    drawPath(Path().apply { moveTo(w * .34f, h * .06f); cubicTo(w * .40f, h * .19f, w * .60f, h * .19f, w * .66f, h * .06f) }, b, style = Stroke(w * .075f))
                    drawLine(b, Offset(w * .02f, h * .24f), Offset(w * .13f, h * .47f), w * .09f); drawLine(b, Offset(w * .98f, h * .24f), Offset(w * .87f, h * .47f), w * .09f)
                }
            }
            drawRect(Color.Black.copy(alpha = .10f), Offset(w * .66f, 0f), Size(w * .09f, h))
        }
        drawPath(s, borde.copy(alpha = .75f), style = Stroke(maxOf(1f, w * .022f), join = StrokeJoin.Round))
        if (e.patron == 'N') {
            val t = medir.measure(e.abr, T.dorsal(1).copy(fontSize = (w * .27f).toSp(), lineHeight = (w * .3f).toSp(), color = Color(0xFF24332B)))
            drawText(t, topLeft = Offset((w - t.size.width) / 2, h * .37f))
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
    val ctx = LocalContext.current; val forma = RoundedCornerShape(ancho * .06f)
    val img = remember(codigo) { codigo?.let { cache.getOrPut(it) { runCatching { ctx.assets.open("banderas/$it.webp").use(BitmapFactory::decodeStream).asImageBitmap() }.getOrNull() } } }
    val m = modifier.size(ancho, ancho * .75f).clip(forma).border(.8.dp, C.suave.copy(alpha = .45f), forma)
    if (img != null) Image(img, null, m, contentScale = ContentScale.Crop) else Box(m.background(C.linea))
}

/** Césped cortado a franjas; opcionalmente con las líneas de cal del mediocampo. */
@Composable
fun Modifier.cancha(lineas: Boolean = false): Modifier {
    val a = C.cesped; val b = C.cespedClaro; val cal = C.cal.copy(alpha = .22f)
    return drawBehind {
        drawRect(a); val f = 34.dp.toPx(); var x = f
        while (x < size.width) { drawRect(b, Offset(x, 0f), Size(f, size.height)); x += 2 * f }
        if (lineas) clipRect {
            val g = 1.6.dp.toPx(); val cx = size.width / 2; val cy = size.height * .47f; val r = 62.dp.toPx()
            drawLine(cal, Offset(cx, 0f), Offset(cx, cy - r), g); drawLine(cal, Offset(cx, cy + r), Offset(cx, size.height), g)
            drawCircle(cal, r, Offset(cx, cy), style = Stroke(g))
            for (i in 0..1) {
                val aw = 38.dp.toPx(); val ah = 150.dp.toPx(); val x0 = if (i == 0) -g else size.width - aw + g
                drawRect(cal, Offset(x0, cy - ah / 2), Size(aw, ah), style = Stroke(g))
            }
        }
    }
}

@Composable
fun BarraTres(p: DoubleArray, alto: Dp, modifier: Modifier = Modifier) {
    val c = listOf(C.local, C.empate, C.visita)
    Canvas(modifier.fillMaxWidth().height(alto)) {
        val hueco = 2.dp.toPx(); val util = size.width - 2 * hueco; var x = 0f
        for (i in 0..2) { val w = (util * p[i]).toFloat(); drawRect(c[i], Offset(x, 0f), Size(w, size.height)); x += w + hueco }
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
    Button(alTocar, modifier.heightIn(min = 52.dp), activo, RoundedCornerShape(6.dp), ButtonDefaults.buttonColors(C.amarilla, Color(0xFF0B1F16), C.linea, C.suave), contentPadding = PaddingValues(horizontal = 20.dp)) {
        Text(texto, style = T.dorsal(21, androidx.compose.ui.text.font.FontWeight.Bold))
    }

@Composable
fun BotonLinea(texto: String, modifier: Modifier = Modifier, @DrawableRes icono: Int? = null, color: Color = C.tinta, alTocar: () -> Unit) =
    OutlinedButton(alTocar, modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(6.dp), border = BorderStroke(1.5.dp, color.copy(alpha = .55f)), contentPadding = PaddingValues(horizontal = 14.dp)) {
        if (icono != null) { Icono(icono, null, color = color, tam = 20.dp); Spacer(Modifier.width(8.dp)) }
        Text(texto, style = T.dorsal(19, androidx.compose.ui.text.font.FontWeight.Bold), color = color, maxLines = 1)
    }

/** Selector de dos o más opciones, como las pestañas de un tablero. */
@Composable
fun Pestanas(opciones: List<String>, elegida: Int, modifier: Modifier = Modifier, alElegir: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().border(1.5.dp, C.linea, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp)).background(C.hoja)) {
        opciones.forEachIndexed { i, o ->
            val si = i == elegida
            Box(Modifier.weight(1f).heightIn(min = 46.dp).background(if (si) C.tinta else C.hoja).clickable(role = Role.Tab) { alElegir(i) }.semantics { selected = si }, Alignment.Center) {
                Text(o, style = T.dorsal(18, androidx.compose.ui.text.font.FontWeight.Bold), color = if (si) C.hoja else C.suave, maxLines = 1)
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
    val c = when (letra) { 'G' -> C.bien; 'P' -> C.mal; else -> C.empate }
    Box(Modifier.size(tam).background(c, RoundedCornerShape(3.dp)).semantics { contentDescription = when (letra) { 'G' -> "Ganó"; 'P' -> "Perdió"; else -> "Empató" } }, Alignment.Center) {
        Text(letra.toString(), style = T.dorsal((tam.value * .72f).toInt(), androidx.compose.ui.text.font.FontWeight.Bold), color = if (C.noche || letra == 'E') Color(0xFF0B1F16) else Color.White, modifier = Modifier.clearAndSetSemantics { })
    }
}

/** Marcador de estadio: números claros sobre tablero oscuro. */
@Composable
fun Tablero(a: String, b: String, tam: Int, modifier: Modifier = Modifier, color: Color = C.amarilla) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy((tam / 14).dp)) {
        for (n in listOf(a, b)) Box(Modifier.background(C.tablero, RoundedCornerShape(4.dp)).widthIn(min = (tam * .72f).dp).padding(horizontal = (tam / 9).dp), Alignment.Center) {
            Text(n, style = T.dorsal(tam), color = color)
        }
    }
}

@Composable
fun BarraArriba(titulo: String, atras: () -> Unit, acciones: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BotonIcono(com.fuchibol.app.R.drawable.ic_atras, "Volver", C.cal, atras)
        Text(titulo, style = T.dorsal(21, androidx.compose.ui.text.font.FontWeight.Bold), color = C.cal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        acciones()
    }
}

fun describir(e: Estado, l: String, v: String, p: DoubleArray): String = pct3(p).let { "Gana ${e.nombre(l)} ${it[0]} por ciento, empate ${it[1]} por ciento, gana ${e.nombre(v)} ${it[2]} por ciento" }

@Composable
fun Modifier.tocar(rol: Role = Role.Button, alTocar: () -> Unit) = clickable(role = rol, onClick = alTocar)
