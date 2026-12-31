package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
        if (cos == null) Text("Comparando con los partidos anteriores…", color = C.suave)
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
    Segmentos(claves.map { e.nombre(it) }, lado, Modifier.padding(16.dp, 8.dp)) { lado = it }
    val o = onces[lado]; val c = cs[lado]
    if (o != null) {
        Column(Modifier.fillMaxWidth().campo().padding(vertical = 14.dp).semantics { contentDescription = "Once de ${e.nombre(claves[lado])}" }) {
            if (o.formacion.isNotEmpty()) Text(o.formacion, style = T.cifra(14), color = C.cal.copy(alpha = .8f), modifier = Modifier.padding(start = 16.dp))
            for (l in o.lineas.asReversed()) Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                for (j in l) Column(Modifier.weight(1f).semantics(true) { contentDescription = "${j.numero}, ${j.nombre}" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Escudo(claves[lado], 32.dp); Spacer(Modifier.height(3.dp)); Nombre(listOf(j.numero, j.corto).filter { it.isNotEmpty() }.joinToString(" "), T.chico, C.cal, Modifier.padding(horizontal = 2.dp).clearAndSetSemantics { }, lineas = 1, minimo = 9)
                }
            }
        }
        if (o.banco.isNotEmpty()) Seccion("Suplentes") { Text(o.banco.joinToString(", ") { it.nombre } + ".", style = T.normal) }
    } else if (f.hayOnces) Hoja { Text("La alineación de ${e.nombre(claves[lado])} aún no está publicada.", color = C.suave) }
    else if (cos == null) Hoja { Text("Cargando los partidos anteriores…", color = C.suave) }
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
    val a = C.cesped; val b = C.cespedClaro; val cal = C.cal.copy(alpha = .13f)
    return drawBehind {
        drawRect(a); val f = size.height / 8; for (i in 0 until 8 step 2) drawRect(b, Offset(0f, i * f), Size(size.width, f))
        clipRect {
            val g = 1.2.dp.toPx(); val t = Stroke(g); val m = 10.dp.toPx(); val cx = size.width / 2; val y = size.height - m
            drawRect(cal, Offset(m, -g), Size(size.width - 2 * m, y + g), style = t); drawCircle(cal, 58.dp.toPx(), Offset(cx, 0f), style = t)
            for ((w, h) in listOf(190.dp.toPx() to 74.dp.toPx(), 92.dp.toPx() to 28.dp.toPx())) drawRect(cal, Offset(cx - w / 2, y - h), Size(w, h), style = t)
        }
    }
}

/** El otro pronóstico: lo que dicen las cuotas. No toca el del modelo. */
@Composable
fun SegunCuotas(e: Estado, p: Partido, f: Ficha, verOnce: () -> Unit) {
    val q = f.cuotas; val ctx = LocalContext.current; if (q == null && !f.hayOnces) return
    Seccion(if (q != null) "Según las cuotas" else "Alineaciones confirmadas") {
        if (q != null) {
            val a = q.ahora.toDoubleArray(); val n = pct3(a); val nombres = listOf(e.nombre(p.local), "Empate", e.nombre(p.visita))
            Row(Modifier.semantics(true) { contentDescription = "Cuotas: " + describir(e, p.local, p.visita, a) }) {
                for (i in 0..2) Column(Modifier.weight(if (i == 1) .7f else 1f), horizontalAlignment = listOf(Alignment.Start, Alignment.CenterHorizontally, Alignment.End)[i]) {
                    Text("${n[i]}%", style = T.cifra(22), color = listOf(C.local, C.suave, C.visita)[i]); Text(if (i == 1) "Empate" else "Gana ${nombres[i]}", style = T.chico, color = C.suave, textAlign = listOf(TextAlign.Start, TextAlign.Center, TextAlign.End)[i])
                }
            }
            Spacer(Modifier.height(8.dp)); BarraTres(a, 4.dp); Spacer(Modifier.height(10.dp))
            // con alineaciones, contra lo último que se vio sin ellas; si no se vio, contra la apertura
            val antes = if (f.hayOnces) remember(p) { Previas.de(ctx, Vivos.campana(p.local, p.visita, p.dia)) } else null
            val base = antes ?: q.abrio
            if (base != null) {
                val i = (0..2).maxBy { abs(q.ahora[it] - base[it]) }; val x = (base[i] * 100).roundToInt(); val y = (q.ahora[i] * 100).roundToInt()
                val cuando = if (antes != null) "Antes de las alineaciones" else "Al abrir las apuestas"; val quien = if (i == 1) "el empate" else "la victoria de ${nombres[i]}"
                Text(if (abs(x - y) < 2) "$cuando daban casi lo mismo." else "$cuando, $quien tenía $x%. ${if (y > x) "Subió" else "Bajó"} a $y%.", style = T.fuerte); Spacer(Modifier.height(6.dp))
            }
            Text("Sale de las cuotas de ${q.casa}, sin el margen de la casa. Es aparte del modelo, que no usa las alineaciones.", style = T.nota, color = C.suave)
        }
        if (f.hayOnces) { Spacer(Modifier.height(12.dp)); BotonLinea("Ver quién falta en cada once", Modifier.fillMaxWidth(), alTocar = verOnce) }
    }
}
