package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.pct3
import com.fuchibol.app.vivo.*
import kotlinx.coroutines.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt

private class DeAmbos(val local: Costumbre?, val visita: Costumbre?, val fallo: Boolean = false)

@Composable
private fun costumbres(e: Estado, p: Partido, f: Ficha, intento: Int): DeAmbos? {
    val ctx = LocalContext.current
    return produceState<DeAmbos?>(null, f.vivo.id, intento) {
        value = null
        value = try { DeAmbos(Costumbres.de(ctx, e, p.local, f.vivo.local.id, f.vivo.inicio), Costumbres.de(ctx, e, p.visita, f.vivo.visita.id, f.vivo.inicio)) } catch (x: CancellationException) { throw x } catch (_: Exception) { DeAmbos(null, null, true) }
    }.value
}

/** Quiénes faltan, el once dibujado en la cancha y el banco. Antes de que salga, los que más arrancan. */
@Composable
fun Alineaciones(vm: Modelo, e: Estado, p: Partido, f: Ficha) {
    var intento by remember { mutableIntStateOf(0) }; var lado by remember { mutableIntStateOf(0) }; val cos = costumbres(e, p, f, intento)
    val onces = listOf(f.onces.first, f.onces.second); val cs = listOf(cos?.local, cos?.visita); val claves = listOf(p.local, p.visita)
    if (!f.hayOnces && f.vivo.estado != "pre") { Hoja { Text("La fuente no publicó las alineaciones de este partido.", color = C.suave) }; return }
    if (!f.hayOnces) Hoja { Text("Aún no hay alineaciones", style = T.fuerte); Text("Suelen salir cerca de una hora antes del partido. Mientras tanto, estos son los que más arrancan en cada equipo.", style = T.nota, color = C.suave) }
    else Seccion("Titulares habituales que no arrancan") {
        if (cos == null) Esqueleto(2, dice = "Comparando con los partidos anteriores")
        else if (cos.fallo) { Text("No se pudieron cargar los partidos anteriores. Revisa tu conexión.", style = T.normal); Spacer(Modifier.height(12.dp)); BotonLinea("Intentar de nuevo", Modifier.fillMaxWidth()) { intento++ } }
        else for (i in 0..1) {
            if (i > 0) { Spacer(Modifier.height(10.dp)); Linea(); Spacer(Modifier.height(10.dp)) }
            Row(verticalAlignment = Alignment.CenterVertically) { Escudo(claves[i], 22.dp); Spacer(Modifier.width(8.dp)); Text(e.nombre(claves[i]), style = T.fuerte) }
            val o = onces[i]; val c = cs[i]
            if (o == null) Text("Su alineación aún no está publicada.", style = T.nota, color = C.suave)
            else if (c == null) Text("No hay suficientes partidos anteriores para comparar.", style = T.nota, color = C.suave)
            else {
                val l = c.ausentes(o); if (l.isEmpty()) Text("Arrancan todos sus habituales.", style = T.nota, color = C.suave)
                for (h in l) Row(Modifier.fillMaxWidth().padding(top = 8.dp).semantics(true) { }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(h.nombre, style = T.medio); Text("Titular en ${h.veces} de los últimos ${c.partidos} de liga", style = T.chico, color = C.suave) }
                    val banco = o.banco.any { it.id == h.id }; Text(if (banco) "Suplente" else "No está en la lista", style = T.cifra(13), color = if (banco) C.suave else C.mal)
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Segmentos(claves.map { e.nombre(it) }, lado, Modifier.padding(MARGEN, 16.dp, MARGEN, 12.dp)) { lado = it }
    val o = onces[lado]; val c = cs[lado]
    if (o != null) {
        Column(Modifier.padding(horizontal = MARGEN).fillMaxWidth().campo().padding(vertical = 16.dp).semantics { contentDescription = "Once de ${e.nombre(claves[lado])}" }) {
            if (o.formacion.isNotEmpty()) Text(o.formacion, style = T.cifra(22), modifier = Modifier.padding(start = 20.dp))
            for (l in o.lineas.asReversed()) Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                for (j in l) Column(Modifier.weight(1f).semantics(true) { contentDescription = "${j.numero}, ${j.nombre}" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val color = if (lado == 0) C.local else C.visita
                    Box(Modifier.size(36.dp).background(color, CircleShape), Alignment.Center) { Text(j.numero, style = T.cifra(19, FontWeight.Bold), color = sobre(color), modifier = Modifier.clearAndSetSemantics { }) }
                    Spacer(Modifier.height(4.dp)); Nombre(j.corto, T.chico, C.tinta, Modifier.padding(horizontal = 2.dp).clearAndSetSemantics { }, lineas = 1, minimo = 9)
                }
            }
        }
        if (o.banco.isNotEmpty()) Seccion("Suplentes") { Text(o.banco.joinToString(", ") { it.nombre } + ".", style = T.normal) }
    } else if (f.hayOnces) Hoja { Text("La alineación de ${e.nombre(claves[lado])} aún no está publicada.", color = C.suave) }
    else if (cos == null) Esqueleto(8, dice = "Cargando los partidos anteriores")
    else if (cos.fallo) Hoja { Text("No se pudieron cargar los partidos anteriores. Revisa tu conexión.", style = T.normal); Spacer(Modifier.height(12.dp)); BotonLinea("Intentar de nuevo", Modifier.fillMaxWidth()) { intento++ } }
    else if (c == null) Hoja { Text("No hay suficientes partidos anteriores de ${e.nombre(claves[lado])}.", color = C.suave) }
    else Hoja {
        Text("Veces de titular en los últimos ${c.partidos} de liga", style = T.nota, color = C.suave); Spacer(Modifier.height(6.dp))
        for (h in c.jugadores.take(11)) Row(Modifier.fillMaxWidth().padding(vertical = 7.dp).semantics(true) { }, verticalAlignment = Alignment.CenterVertically) { Text(h.nombre, style = T.medio, modifier = Modifier.weight(1f)); Text("${h.veces}", style = T.cifra(16)) }
    }
}

/** Media cancha vista desde arriba, con el arco abajo. */
@Composable
private fun Modifier.campo(): Modifier {
    val a = C.hueco; val cal = C.suave.copy(alpha = .35f)
    return drawBehind {
        drawRect(a)
        clipRect {
            val g = 1.5.dp.toPx(); val t = Stroke(g); val m = 10.dp.toPx(); val cx = size.width / 2; val y = size.height - m
            drawRect(cal, Offset(m, -g), Size(size.width - 2 * m, y + g), style = t); drawCircle(cal, 58.dp.toPx(), Offset(cx, 0f), style = t)
            for ((w, h) in listOf(190.dp.toPx() to 74.dp.toPx(), 92.dp.toPx() to 28.dp.toPx())) drawRect(cal, Offset(cx - w / 2, y - h), Size(w, h), style = t)
        }
    }
}

/**
 * Las cuotas de las casas al lado del modelo. Se ven distintas a propósito: lo del modelo va relleno y lo de las casas, solo en contorno.
 * No toca el pronóstico.
 */
@Composable
fun ModeloYCuotas(e: Estado, p: Partido, f: Ficha, modelo: DoubleArray, verOnce: () -> Unit) {
    val q = f.cuotas ?: return; val ctx = LocalContext.current; val nombres = listOf("Gana ${e.nombre(p.local)}", "Empate", "Gana ${e.nombre(p.visita)}"); val a = q.ahora.toDoubleArray(); val n = pct3(modelo); val m = pct3(a)
    Seccion("El modelo y las casas") {
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(18.dp, 9.dp).background(C.tinta)); Spacer(Modifier.width(6.dp)); Text("Modelo de Fuchibol", style = T.chico); Spacer(Modifier.width(18.dp))
            Box(Modifier.size(18.dp, 9.dp).border(1.5.dp, C.suave)); Spacer(Modifier.width(6.dp)); Text(q.casa, style = T.chico, color = C.suave)
        }
        val colores = listOf(C.local, C.empate, C.visita)
        for (i in 0..2) Column(Modifier.padding(vertical = 10.dp).clearAndSetSemantics { contentDescription = "${nombres[i]}: el modelo dice ${n[i]} por ciento y las cuotas ${m[i]} por ciento" }) {
            Row(verticalAlignment = Alignment.Bottom) { Text(nombres[i], style = T.medio, modifier = Modifier.weight(1f).padding(bottom = 3.dp)); val d = n[i] - m[i]; Text(if (d == 0) "igual" else "${if (d > 0) "+" else "−"}${abs(d)} ${if (abs(d) == 1) "punto" else "puntos"}", style = T.chico, color = C.suave, modifier = Modifier.padding(bottom = 3.dp)) }
            for ((k, v) in listOf(modelo[i], a[i]).withIndex()) Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth(v.toFloat().coerceIn(.01f, 1f)).height(14.dp).then(if (k == 0) Modifier.background(colores[i]) else Modifier.border(1.5.dp, C.suave))) }
                Text("${v0(k, n[i], m[i])}%", style = T.cifra(20, if (k == 0) FontWeight.Bold else FontWeight.Medium), color = if (k == 0) C.tinta else C.suave, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
            }
        }
    }
    // con alineaciones, contra lo último que se vio sin ellas; si no se vio, contra la apertura
    val antes = if (f.hayOnces) remember(p) { Previas.de(ctx, Vivos.campana(p.local, p.visita, p.dia)) } else null; val base = antes ?: q.abrio
    Hoja {
        if (base != null) {
            val i = (0..2).maxBy { abs(q.ahora[it] - base[it]) }; val x = (base[i] * 100).roundToInt(); val y = (q.ahora[i] * 100).roundToInt()
            val cuando = if (antes != null) "Antes de las alineaciones" else "Al abrir las apuestas"; val quien = if (i == 1) "el empate" else "la victoria de ${e.nombre(if (i == 0) p.local else p.visita)}"
            Text(if (abs(x - y) < 2) "$cuando daban casi lo mismo." else "$cuando, $quien tenía $x%. ${if (y > x) "Subió" else "Bajó"} a $y%.", style = T.fuerte); Spacer(Modifier.height(6.dp))
        }
        Text("Lo de ${q.casa} sale de sus cuotas, sin el margen de la casa. El modelo no las usa para calcular, ni tampoco las alineaciones. Fuchibol no es una app de apuestas: están aquí solo para comparar.", style = T.nota, color = C.suave)
        if (f.hayOnces) { Spacer(Modifier.height(12.dp)); BotonLinea("Ver quién falta en cada once", Modifier.fillMaxWidth(), alTocar = verOnce) }
    }
}
private fun v0(k: Int, a: Int, b: Int) = if (k == 0) a else b
