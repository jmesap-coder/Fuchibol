package com.fuchibol.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.juego.pct3

val LocalEstado = staticCompositionLocalOf<Estado> { error("sin estado") }

/** Margen del texto contra el borde de la pantalla. Todo se alinea a esta columna. */
val MARGEN = 16.dp
/** Las esquinas de lo que se toca. Lo demás va recto. */
val ESQUINA = RoundedCornerShape(5.dp)

// ---- la hoja ----

/** Un tramo de la hoja, de borde a borde. No tiene fondo ni esquinas: lo que separa son los filetes. */
@Composable
fun Tarjeta(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth(), content = contenido)

/** Filas separadas por un filete fino. [queda]: después de la última sigue algo. */
fun <X> LazyListScope.filas(l: List<X>, clave: (X) -> Any, queda: Boolean = false, sangria: Dp = MARGEN, fila: @Composable (Int, X) -> Unit) =
    itemsIndexed(l, key = { _, x -> clave(x) }) { i, x -> Column(Modifier.fillMaxWidth()) { fila(i, x); if (i < l.lastIndex || queda) Linea(Modifier.padding(start = sangria)) } }

@Composable
fun Hoja(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().padding(MARGEN, 18.dp, MARGEN, 4.dp), content = contenido)

/** El filete grueso que abre cada sección, como en una página de resultados. */
@Composable
fun Filete(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(2.dp).background(C.tinta))

@Composable
fun Encabezado(titulo: String, extra: String? = null, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth()) {
    Filete(); Spacer(Modifier.height(9.dp))
    Row(verticalAlignment = Alignment.Bottom) {
        Text(titulo, style = T.seccion, modifier = Modifier.weight(1f).semantics { heading() })
        if (extra != null) Text(extra, style = T.chico, color = C.suave, textAlign = TextAlign.End, modifier = Modifier.padding(start = 12.dp, bottom = 2.dp))
    }
}

@Composable
fun Seccion(titulo: String, extra: String? = null, contenido: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(MARGEN, 26.dp, MARGEN, 0.dp)) { Encabezado(titulo, extra); Spacer(Modifier.height(12.dp)); contenido() }

/** Abre un grupo de filas. */
@Composable
internal fun Titulo(t: String, extra: String? = null) = Column(Modifier.fillMaxWidth().padding(MARGEN, 26.dp, MARGEN, 8.dp)) { Encabezado(t); if (extra != null) Text(extra, style = T.nota, color = C.suave, modifier = Modifier.padding(top = 2.dp)) }

@Composable
fun Linea(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(C.linea))

// ---- pronóstico ----

/** Rayado en diagonal: así se reconoce el empate aunque no se distingan los colores. */
fun DrawScope.rayado(c: Color, o: Offset, s: Size, paso: Float, grueso: Float) = clipRect(o.x, o.y, o.x + s.width, o.y + s.height) {
    drawRect(c.copy(alpha = .22f), o, s); var x = o.x - s.height
    while (x < o.x + s.width) { drawLine(c, Offset(x, o.y + s.height), Offset(x + s.height, o.y), grueso); x += paso }
}

/**
 * La franja: las tres probabilidades a escala. El resultado más probable se para más alto que los otros dos y el empate va rayado,
 * así que se lee sin depender del color.
 */
@Composable
fun BarraTres(p: DoubleArray, alto: Dp, modifier: Modifier = Modifier) {
    val cl = C.local; val ce = C.empate; val cv = C.visita
    Canvas(modifier.fillMaxWidth().height(alto)) {
        val hueco = (if (alto > 12.dp) 2.dp else 1.5.dp).toPx(); val util = size.width - 2 * hueco; var x = 0f; val k = p.indices.maxBy { p[it] }
        for (i in 0..2) {
            val w = (util * p[i]).toFloat(); val h = if (i == k) size.height else size.height * .55f; val o = Offset(x, size.height - h); val s = Size(w, h)
            if (i == 1) rayado(ce, o, s, if (alto > 12.dp) 6.dp.toPx() else 3.dp.toPx(), if (alto > 12.dp) 1.6.dp.toPx() else 1.dp.toPx()) else drawRect(if (i == 0) cl else cv, o, s)
            x += w + hueco
        }
    }
}

/** La regla de 0 a 100 que va debajo de la franja grande. */
@Composable
private fun Regla() {
    val c = C.suave
    Canvas(Modifier.fillMaxWidth().padding(top = 3.dp).height(7.dp)) { for (i in 0..20) { val x = (size.width - 1.dp.toPx()) * i / 20 + .5.dp.toPx(); drawLine(c.copy(alpha = if (i % 5 == 0) .9f else .4f), Offset(x, 0f), Offset(x, size.height * if (i % 10 == 0) 1f else if (i % 5 == 0) .75f else .45f), 1.dp.toPx()) } }
}

/** Muestra de cómo se pinta cada resultado en la franja. */
@Composable
fun Muestra(i: Int, tam: Dp = 9.dp) { val c = if (i == 0) C.local else if (i == 1) C.empate else C.visita; Canvas(Modifier.size(tam)) { if (i == 1) rayado(c, Offset.Zero, size, 3.dp.toPx(), 1.dp.toPx()) else drawRect(c) } }

/** La pieza central de la app: las tres cifras, la franja a escala y su regla. */
@Composable
fun Bloques(local: String, visita: String, p: DoubleArray, modifier: Modifier = Modifier, alto: Dp = 30.dp) {
    val e = LocalEstado.current; val n = pct3(p); val k = p.indices.maxBy { p[it] }; val grande = alto >= 30.dp
    val a by animateFloatAsState(p[0].toFloat(), tween(350), label = "local"); val v by animateFloatAsState(p[2].toFloat(), tween(350), label = "visita")
    Column(modifier.semantics(true) { contentDescription = describir(e, local, visita, p) }) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalAlignment = Alignment.Bottom) {
            for (i in 0..2) Column(Modifier.weight(if (i == 1) .8f else 1f), horizontalAlignment = listOf(Alignment.Start, Alignment.CenterHorizontally, Alignment.End)[i]) {
                Text("${n[i]}%", style = T.cifra(if (i == k) (if (grande) 44 else 32) else if (grande) 26 else 22, if (i == k) FontWeight.Bold else FontWeight.Medium), color = if (i == k) C.tinta else C.suave, maxLines = 1, softWrap = false)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i < 2) { Muestra(i); Spacer(Modifier.width(5.dp)) }
                    Nombre(if (i == 1) "Empate" else e.nombre(if (i == 0) local else visita), T.chico.copy(fontWeight = if (i == k) FontWeight.Bold else FontWeight.Medium), if (i == k) C.tinta else C.suave, Modifier.weight(1f, false), lineas = 1, minimo = 10, centro = false)
                    if (i == 2) { Spacer(Modifier.width(5.dp)); Muestra(i) }
                }
            }
        }
        Spacer(Modifier.height(8.dp)); BarraTres(doubleArrayOf(a.toDouble(), (1.0 - a - v).coerceAtLeast(0.0), v.toDouble()), alto); if (grande) Regla()
    }
}

/** Los últimos resultados, del más viejo al más nuevo: la victoria sube, la derrota baja y el empate queda en la línea. */
@Composable
fun Pulso(l: List<Char>, modifier: Modifier = Modifier, alto: Dp = 20.dp, cuantos: Int = 5) {
    val g = C.bien; val p = C.mal; val e = C.suave; val eje = C.linea
    Canvas(modifier.size(alto * .42f * cuantos, alto).semantics { if (l.isNotEmpty()) contentDescription = "Últimos ${l.size}: " + l.joinToString { when (it) { 'G' -> "ganó"; 'P' -> "perdió"; else -> "empató" } } }) {
        val paso = size.width / cuantos; val w = paso * .56f; val m = size.height / 2; val g1 = 1.dp.toPx()
        drawLine(eje, Offset(0f, m), Offset(size.width, m), g1)
        l.takeLast(cuantos).forEachIndexed { i, c ->
            val x = paso * (i + cuantos - minOf(l.size, cuantos)) + (paso - w) / 2
            when (c) { 'G' -> drawRect(g, Offset(x, 0f), Size(w, m - g1)); 'P' -> drawRect(p, Offset(x, m + g1), Size(w, m - g1)); else -> drawRect(e, Offset(x, m - 1.5.dp.toPx()), Size(w, 3.dp.toPx())) }
        }
    }
}

/** Nombres de los dos equipos con la muestra de su color, para leer las barras de abajo. */
@Composable
fun Bandos(local: String, visita: String, modifier: Modifier = Modifier) {
    val e = LocalEstado.current
    Row(modifier.fillMaxWidth().clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
        Muestra(0, 10.dp); Spacer(Modifier.width(7.dp)); Text(e.nombre(local), style = T.cifra(13), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(e.nombre(visita), style = T.cifra(13), textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Spacer(Modifier.width(7.dp)); Muestra(2, 10.dp)
    }
}

/** Una parte del total, de 0 a 1. */
@Composable
fun Medidor(p: Double, modifier: Modifier = Modifier, color: Color = C.acento) {
    Box(modifier.fillMaxWidth().height(4.dp).background(C.hueco)) { Box(Modifier.fillMaxWidth(p.toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(color)) }
}

// ---- controles ----

@Composable
fun Icono(@DrawableRes id: Int, texto: String?, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, tam: Dp = 24.dp) =
    Icon(painterResource(id), texto, modifier.size(tam), tint = color)

@Composable
fun BotonIcono(@DrawableRes id: Int, texto: String, color: Color = LocalContentColor.current, alTocar: () -> Unit) =
    IconButton(alTocar) { Icono(id, texto, color = color) }

private val FORMA = ESQUINA

@Composable
fun Boton(texto: String, modifier: Modifier = Modifier, activo: Boolean = true, alTocar: () -> Unit) =
    Button(alTocar, modifier.heightIn(min = 48.dp), activo, FORMA, ButtonDefaults.buttonColors(C.acento, C.sobreAcento, C.hueco, C.suave), contentPadding = PaddingValues(horizontal = 12.dp)) {
        Nombre(texto, T.cifra(15), LocalContentColor.current, lineas = 1, minimo = 11)
    }

/** El botón secundario: solo el contorno. */
@Composable
fun BotonLinea(texto: String, modifier: Modifier = Modifier, @DrawableRes icono: Int? = null, color: Color = C.tinta, alTocar: () -> Unit) =
    Button(alTocar, modifier.heightIn(min = 48.dp), shape = FORMA, colors = ButtonDefaults.buttonColors(Color.Transparent, color), border = BorderStroke(1.dp, if (C.noche) C.suave.copy(alpha = .6f) else C.tinta), contentPadding = PaddingValues(horizontal = 12.dp)) {
        if (icono != null) { Icono(icono, null, color = color, tam = 20.dp); Spacer(Modifier.width(8.dp)) }
        Nombre(texto, T.cifra(15), color, lineas = 1, minimo = 11)
    }

/** Vistas de una pantalla. Si no caben se deslizan, en lugar de encoger la letra. */
@Composable
fun Pestanas(opciones: List<String>, elegida: Int, modifier: Modifier = Modifier, alElegir: (Int) -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = MARGEN - 10.dp)) {
            opciones.forEachIndexed { i, o ->
                val si = i == elegida; val c = C.tinta; val largo by animateFloatAsState(if (si) 1f else 0f, tween(180), label = "pestaña")
                Box(Modifier.heightIn(min = 46.dp).clickable(role = Role.Tab) { alElegir(i) }.semantics { selected = si }
                    .drawBehind { val m = 10.dp.toPx(); val g = 3.dp.toPx(); if (largo > 0) drawRect(c, Offset(m, size.height - g), Size((size.width - 2 * m) * largo, g)) }.padding(horizontal = 10.dp), Alignment.Center) {
                    Text(o, style = T.cifra(15, if (si) FontWeight.Bold else FontWeight.Medium), color = if (si) C.tinta else C.suave, maxLines = 1, softWrap = false)
                }
            }
        }
        Linea()
    }
}

/** Elección corta dentro de un formulario: casillas pegadas, con la elegida en tinta. */
@Composable
fun Segmentos(opciones: List<String>, elegida: Int, modifier: Modifier = Modifier, alElegir: (Int) -> Unit) {
    val b = if (C.noche) C.linea else C.tinta
    Row(modifier.fillMaxWidth().clip(FORMA).border(1.dp, b, FORMA)) {
        opciones.forEachIndexed { i, o ->
            val si = i == elegida; if (i > 0) Box(Modifier.width(1.dp).height(42.dp).background(b))
            Box(Modifier.weight(1f).heightIn(min = 42.dp).background(if (si) C.acento else Color.Transparent).clickable(role = Role.RadioButton) { alElegir(i) }.semantics { selected = si }.padding(horizontal = 6.dp), Alignment.Center) {
                Text(o, style = T.cifra(14, if (si) FontWeight.SemiBold else FontWeight.Medium), color = if (si) C.sobreAcento else C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Una opción entre varias que se deslizan de lado. */
@Composable
fun Opcion(t: String, si: Boolean, bandera: String? = null, descripcion: String? = null, vivo: Boolean = false, alTocar: () -> Unit) {
    Row(Modifier.heightIn(min = 40.dp).clip(ESQUINA).background(if (si) C.acento else Color.Transparent).border(1.dp, if (si) C.acento else C.linea, ESQUINA).tocar(Role.RadioButton, alTocar).semantics { selected = si; if (descripcion != null) contentDescription = descripcion }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (bandera != null) { Bandera(bandera, 18.dp); Spacer(Modifier.width(8.dp)) }
        if (vivo) { Box(Modifier.size(7.dp).background(C.vivo, CircleShape)); Spacer(Modifier.width(7.dp)) }
        Text(t, style = T.cifra(14, FontWeight.SemiBold), color = if (si) C.sobreAcento else C.tinta, maxLines = 1)
    }
}

/** Texto que se encoge antes de cortarse: hay clubes con nombres muy largos. */
@Composable
fun Nombre(texto: String, estilo: TextStyle, color: Color, modifier: Modifier = Modifier, lineas: Int = 2, minimo: Int = 13, centro: Boolean = true) {
    val t = estilo.copy(color = color, textAlign = if (centro) TextAlign.Center else TextAlign.Start)
    @Composable fun texto(m: Modifier, max: TextUnit) = BasicText(texto, m, t, maxLines = lineas, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(minFontSize = minOf(minimo.toFloat(), max.value).sp, maxFontSize = max, stepSize = 1.sp))
    // con varias líneas, la letra baja hasta que la palabra más larga quepa entera: un nombre nunca se parte por la mitad
    if (lineas == 1) texto(modifier, estilo.fontSize) else BoxWithConstraints(modifier, if (centro) Alignment.Center else Alignment.CenterStart) {
        val regla = rememberTextMeasurer(); val ancho = constraints.maxWidth
        val max = remember(texto, t, ancho) { var n = estilo.fontSize.value; while (n > 9f && texto.split(' ').any { regla.measure(it, t.copy(fontSize = n.sp), softWrap = false).size.width >= ancho }) n -= 1f; n }
        texto(if (centro) Modifier.fillMaxWidth() else Modifier, max.sp)
    }
}

/** Resultado de un partido: G, E o P. */
@Composable
fun Ficha(letra: Char, tam: Dp = 24.dp) {
    val c = when (letra) { 'G' -> C.bien; 'P' -> C.mal; else -> if (C.noche) Color(0xFF4A505B) else Color(0xFF9AA1AC) }
    Box(Modifier.size(tam).background(c, RoundedCornerShape(2.dp)).semantics { contentDescription = when (letra) { 'G' -> "Ganó"; 'P' -> "Perdió"; else -> "Empató" } }, Alignment.Center) {
        Text(letra.toString(), style = T.cifra((tam.value * .5f).toInt(), FontWeight.Bold), color = if (letra == 'E') Color.White else sobre(c), modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
fun Tablero(a: String, b: String, tam: Int, modifier: Modifier = Modifier, color: Color = C.tinta) =
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(a, style = T.cifra(tam), color = color); Box(Modifier.padding(horizontal = (tam * .28f).dp).size((tam * .22f).dp, (tam * .07f).dp.coerceAtLeast(2.dp)).background(color.copy(alpha = .5f))); Text(b, style = T.cifra(tam), color = color)
    }

/** Lo que se está jugando ahora: el minuto con un punto. */
@Composable
fun Ahora(minuto: String, terminado: Boolean, tam: Int = 13) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (!terminado) { Box(Modifier.size(6.dp).background(C.vivo, CircleShape)); Spacer(Modifier.width(5.dp)) }
    Text(minuto, style = T.cifra(tam, FontWeight.Bold), color = if (terminado) C.suave else C.vivo, maxLines = 1, softWrap = false)
}

@Composable
fun Lado(clave: String, modifier: Modifier, tam: Int = 60) {
    val e = LocalEstado.current; val n = e.nombre(clave)
    // en pantallas angostas o con letra grande una palabra larga se partiría: mejor más chica y entera
    val justo = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp / it.fontScale } < 300 && n.split(' ').maxOf { it.length } > 7
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Escudo(clave, tam.dp); Spacer(Modifier.height(8.dp))
        Nombre(n, T.cifra(20), C.tinta, Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 26.dp), minimo = if (justo) 12 else 15)
    }
}

/** Arriba en las pantallas que se abren encima de otra. */
@Composable
fun BarraArriba(titulo: String, atras: () -> Unit, acciones: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BotonIcono(com.fuchibol.app.R.drawable.ic_atras, "Volver", C.tinta, atras)
        Text(titulo, style = T.cifra(16), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 2.dp).semantics { heading() })
        acciones()
    }
}

/** La marca: una F hecha con tres barras, las tres probabilidades de un partido. */
@Composable
fun Marca(tam: Dp, modifier: Modifier = Modifier) {
    val a = C.tinta; val b = C.vivo
    Canvas(modifier.size(tam)) {
        val u = size.width / 20; val r = CornerRadius(u * .4f)
        drawRoundRect(a, Offset(2.5f * u, u), Size(5f * u, 18 * u), r); drawRoundRect(a, Offset(8.5f * u, u), Size(9.5f * u, 5 * u), r); drawRoundRect(b, Offset(8.5f * u, 7.5f * u), Size(6 * u, 5 * u), r)
    }
}

fun describir(e: Estado, l: String, v: String, p: DoubleArray): String = pct3(p).let { "Gana ${e.nombre(l)} ${it[0]} por ciento, empate ${it[1]} por ciento, gana ${e.nombre(v)} ${it[2]} por ciento" }

@Composable
fun Modifier.tocar(rol: Role = Role.Button, alTocar: () -> Unit) = clickable(role = rol, onClick = alTocar)

// ---- mientras llega, cuando falla y cuando no hay ----

/** El lugar que van a ocupar las filas, mientras se calculan o se bajan. */
@Composable
fun Esqueleto(filas: Int = 6, modifier: Modifier = Modifier, dice: String = "Cargando") {
    val t = rememberInfiniteTransition(label = "carga"); val a by t.animateFloat(1f, .45f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "carga")
    Column(modifier.fillMaxWidth().padding(MARGEN, 12.dp).semantics { contentDescription = dice }.graphicsLayer { alpha = a }) {
        repeat(filas) { i ->
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).background(C.hueco, CircleShape)); Spacer(Modifier.width(12.dp))
                Box(Modifier.fillMaxWidth(listOf(.46f, .6f, .38f, .52f)[i % 4]).height(12.dp).background(C.hueco)); Spacer(Modifier.weight(1f)); Box(Modifier.size(44.dp, 12.dp).background(C.hueco))
            }
            Linea()
        }
    }
}

/** No hay nada que mostrar: qué pasa y qué se puede hacer. */
@Composable
fun Vacio(titulo: String, texto: String, accion: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(MARGEN, 36.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(titulo, style = T.cifra(24)); Text(texto, style = T.normal, color = C.suave); Spacer(Modifier.height(8.dp)); accion()
    }
}

/** Dos barras que salen del centro: cada una mide la parte que puso ese equipo. El mayor va en negrita. */
@Composable
fun Enfrentado(nombre: String, a: Double, b: Double, ta: String, tb: String, mejorMenos: Boolean = false, dice: String) {
    val cl = C.local; val cv = C.visita; val base = C.hueco; val total = a + b; val x = if (total > 0) a / total else 0.0; val y = if (total > 0) b / total else 0.0
    val ga = if (mejorMenos) a <= b else a >= b; val gb = if (mejorMenos) b <= a else b >= a
    Column(Modifier.padding(vertical = 7.dp).clearAndSetSemantics { contentDescription = dice }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ta, style = T.cifra(20, if (ga) FontWeight.Bold else FontWeight.Medium), color = if (ga) C.tinta else C.suave, maxLines = 1, modifier = Modifier.width(64.dp))
            Text(nombre, style = T.cifra(14, FontWeight.Medium), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(tb, style = T.cifra(20, if (gb) FontWeight.Bold else FontWeight.Medium), color = if (gb) C.tinta else C.suave, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(64.dp))
        }
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(5.dp)) {
            val h = 2.dp.toPx(); val m = size.width / 2 - h / 2; val w1 = m * x.toFloat(); val w2 = m * y.toFloat()
            drawRect(base, Offset.Zero, Size(m, size.height)); drawRect(base, Offset(m + h, 0f), Size(m, size.height)); drawRect(cl, Offset(m - w1, 0f), Size(w1, size.height)); drawRect(cv, Offset(m + h, 0f), Size(w2, size.height))
        }
    }
}
