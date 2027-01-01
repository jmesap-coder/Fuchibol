package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.Sincro
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.motor.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.random.Random

private class Gol(val minuto: Int, val local: Boolean)
private class Guion(val goles: List<Gol>)

private fun guion(p: Prediccion, r: Random): Guion {
    val (a, b) = Bombo(p).sacar(r); val ms = generateSequence { r.nextInt(1, 91) }.distinct().take(a + b).toList()
    return Guion(ms.mapIndexed { i, m -> Gol(m, i < a) }.sortedBy { it.minuto })
}

/** Una versión posible del partido, sacada de las probabilidades del modelo y jugada en un cuarto de minuto. */
@Composable
fun Jugar(vm: Modelo, c: Cruce) {
    val e = LocalEstado.current; val p = remember(c) { predecir(e, c) }
    var vez by remember { mutableIntStateOf(0) }; val g = remember(vez) { guion(p, Random.Default) }
    var minuto by remember(vez) { mutableIntStateOf(0) }; var balon by remember(vez) { mutableStateOf(Offset(.5f, .5f)) }
    LaunchedEffect(vez) {
        val r = Random.Default; val empuje = (p.p[0] - p.p[2]).toFloat() * .10f
        while (minuto < 90) {
            delay(165); minuto++
            val gol = g.goles.firstOrNull { it.minuto == minuto }
            balon = when { gol != null -> Offset(if (gol.local) .985f else .015f, .5f); g.goles.any { it.minuto == minuto - 1 } -> Offset(.5f, .5f)
                else -> Offset((balon.x + (r.nextFloat() - .5f) * .34f + empuje * .3f + (.5f - balon.x) * .12f).coerceIn(.06f, .94f), (balon.y + (r.nextFloat() - .5f) * .5f + (.5f - balon.y) * .12f).coerceIn(.08f, .92f)) }
            if (gol != null) delay(900)
        }
    }
    val x by androidx.compose.animation.core.animateOffsetAsState(balon, androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.LinearEasing), label = "balon")
    val van = g.goles.filter { it.minuto <= minuto }; val a = van.count { it.local }; val b = van.size - a
    Column(Modifier.fillMaxSize().background(C.fondo)) {
        Column(Modifier.fillMaxWidth().cancha().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            BarraArriba(if (minuto < 90) "Simulación" else "Final", vm::volver)
            Row(Modifier.padding(8.dp, 0.dp, 8.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Lado(c.local, Modifier.weight(1f)); Column(horizontalAlignment = Alignment.CenterHorizontally) { Tablero("$a", "$b", 40); Text("$minuto'", style = T.cifra(20), color = C.cal) }; Lado(c.visita, Modifier.weight(1f))
            }
        }
        val cal = C.cal; val bola = C.cal
        Canvas(Modifier.fillMaxWidth().padding(16.dp).aspectRatio(1.5f).cancha()) {
            val s = Stroke(2.dp.toPx()); val w = size.width; val h = size.height; val m = 8.dp.toPx(); val cc = cal.copy(alpha = .75f)
            drawRect(cc, Offset(m, m), Size(w - 2 * m, h - 2 * m), style = s); drawLine(cc, Offset(w / 2, m), Offset(w / 2, h - m), s.width); drawCircle(cc, h * .14f, Offset(w / 2, h / 2), style = s)
            for (i in 0..1) { val ax = w * .15f; val ch = w * .055f; drawRect(cc, Offset(if (i == 0) m else w - m - ax, h * .22f), Size(ax, h * .56f), style = s); drawRect(cc, Offset(if (i == 0) m else w - m - ch, h * .37f), Size(ch, h * .26f), style = s) }
            drawCircle(androidx.compose.ui.graphics.Color.Black.copy(alpha = .3f), 7.dp.toPx(), Offset(x.x * w + 2.dp.toPx(), x.y * h + 3.dp.toPx())); drawCircle(bola, 7.dp.toPx(), Offset(x.x * w, x.y * h))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var i = 0; var j = 0
            val lineas = van.map { if (it.local) i++ else j++; Triple(it, i, j) }
            for ((q, n, k) in lineas.reversed()) Row(verticalAlignment = Alignment.CenterVertically) { Text("${q.minuto}'", style = T.cifra(16), modifier = Modifier.width(44.dp)); Escudo(if (q.local) c.local else c.visita, 26.dp); Spacer(Modifier.width(10.dp)); Text("Gol de ${e.nombre(if (q.local) c.local else c.visita)}", style = T.fuerte, modifier = Modifier.weight(1f)); Text("$n-$k", style = T.cifra(16)) }
            if (minuto >= 90) Text("Es una simulación entre muchas posibles. Este marcador tiene una probabilidad de ${pct(p.matriz[a][b])}.", style = T.nota, color = C.suave)
        }
        Boton(if (minuto < 90) "Ir al final" else "Simular de nuevo", Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) { if (minuto < 90) minuto = 90 else vez++ }
    }
}

@Composable
fun Ajustes(vm: Modelo) {
    val e = LocalEstado.current; val gu = vm.repo.gustos; val tema by gu.tema.collectAsStateWithLifecycle(); val fav by gu.favoritos.collectAsStateWithLifecycle(); val s by vm.repo.sincro.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().cancha().statusBarsPadding()) { BarraArriba("Ajustes", vm::volver) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Seccion("Tus equipos") {
                for (k in fav.sortedBy { e.nombre(it) }) Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Equipo(k)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Escudo(k, 28.dp); Spacer(Modifier.width(10.dp)); Text(e.nombre(k), style = T.medio) }
                if (fav.isEmpty()) Text("Elige los tuyos para verlos primero en Partidos.", color = C.suave)
                Spacer(Modifier.height(10.dp)); BotonLinea(if (fav.isEmpty()) "Elegir equipos" else "Agregar o quitar", Modifier.fillMaxWidth(), R.drawable.ic_estrella) { vm.ir(Ruta.Elegir(2)) }
            }
            SeccionAvisos(vm)
            Seccion("Apariencia") { Segmentos(listOf("Automática", "Claro", "Oscuro"), tema) { gu.ponerTema(it) } }
            Seccion("Resultados") {
                val u = gu.revisado; val salud by vm.repo.salud.collectAsStateWithLifecycle()
                Text(when (s) { Sincro.BAJANDO -> "Buscando resultados nuevos…"; Sincro.SIN_RED -> "No hubo conexión. Se intentará de nuevo más tarde."
                    else -> if (u == 0L) "Todavía no se ha actualizado." else "Última revisión: ${cuando(u)}." }, style = T.medio)
                Text("Se actualiza solo varias veces al día cuando hay internet. Los pronósticos se calculan en tu teléfono, también sin conexión.", style = T.nota, color = C.suave)
                if (salud.isNotEmpty()) for (o in Sitio.entries) {
                    val q = parte(o, salud[o])
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp).semantics(mergeDescendants = true) {}) {
                        Box(Modifier.padding(top = 6.dp).size(8.dp).background(if (q.bien) C.bien else C.amarilla, androidx.compose.foundation.shape.CircleShape)); Spacer(Modifier.width(10.dp))
                        Column { Text(o.nombre, style = T.medio); Text(o.aporta, style = T.nota, color = C.suave); Text(q.texto, style = T.nota, color = if (q.bien) C.suave else C.tinta) }
                    }
                }
                Spacer(Modifier.height(14.dp)); BotonLinea("Actualizar ahora", Modifier.fillMaxWidth(), R.drawable.ic_refrescar) { if (s != Sincro.BAJANDO) vm.actualizar() }
            }
            val paquete by vm.repo.paquete.collectAsStateWithLifecycle()
            Seccion("Modelo") {
                Text("Versión del ${fechaLarga(paquete.fecha)}.", style = T.medio)
                Text(if (paquete.bajado) "La app la descargó sola y comprobó que fuera auténtica." else "Es la que trae la app.", style = T.nota, color = C.suave)
                Text("Cuando sale un modelo mejor, se descarga sin instalar la app otra vez. Tus equipos y pronósticos no cambian.", style = T.nota, color = C.suave)
            }
            Seccion("Cómo funciona") {
                Text("Cada equipo tiene un nivel de fuerza, ataque y defensa que cambia después de cada partido. Con eso, su forma reciente y la localía, el modelo calcula la probabilidad de cada resultado y de cada marcador.")
                Spacer(Modifier.height(10.dp)); Text("En pruebas con partidos que no conocía acertó el resultado en 61% de los partidos de selecciones y en 49% de los de clubes. Cuando dice 70%, pasa cerca de 7 de cada 10 veces.")
                Spacer(Modifier.height(10.dp)); Text("No sabe de lesiones, alineaciones ni fichajes recientes. Son estimaciones, no consejos para apostar.")
                Spacer(Modifier.height(14.dp)); Text("Datos: football-data.co.uk, ESPN (marcadores en vivo y Liga BetPlay), datahub.io, openfootball, martj42/international_results y Transfermarkt. Banderas: flag-icons. Letra: Barlow. Íconos: Material Symbols. Fuchibol no tiene relación con ningún club ni liga.", style = T.nota, color = C.suave)
                Spacer(Modifier.height(8.dp)); Text("Fuchibol ${androidx.compose.ui.platform.LocalContext.current.let { it.packageManager.getPackageInfo(it.packageName, 0).versionName }}", style = T.nota, color = C.suave)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
