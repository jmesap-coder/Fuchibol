package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

private const val MUNDO = "MUNDO"

@Composable
fun Tablas(vm: Modelo) {
    val e = LocalEstado.current; val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    val ligas = remember(e) { e.ligas.values.filter { it.ultima != null }.sortedWith(compareBy({ Estado.orden(it.codigo) }, { it.pais }, { it.nivel })) }
    val codigos = remember(e) { (ligas.map { it.codigo } + e.torneos.values.filter { t -> !t.supercopa && e.partidos.any { it.div == t.codigo } }.map { it.codigo }).sortedBy { Estado.orden(it) } }
    val mundo = vm.liga == MUNDO; val esCopa = vm.liga in e.torneos
    val t by produceState<Tabla?>(null, e, vm.liga) { value = null; if (!mundo && !esCopa) value = withContext(Dispatchers.Default) { tabla(e, vm.liga) } }
    val proy by produceState<List<Proyeccion>?>(null, t) { value = null; t?.takeIf { it.completa }?.let { x -> value = withContext(Dispatchers.Default) { proyectar(e, vm.liga, x) } } }
    val opciones = if (t?.completa == true) listOf("Posiciones", "Proyección", "Fuerza") else if (vm.liga == "COL") listOf("Posiciones", "Todo el año", "Fuerza") else listOf("Posiciones", "Fuerza")
    val vista = opciones.getOrElse(vm.vista) { opciones[0] }
    Column(Modifier.fillMaxSize()) {
        Cabecera("Tablas", vm) {
            val pos = rememberLazyListState((codigos.indexOf(vm.liga) + 1).coerceAtLeast(0).let { if (mundo) 0 else (it - 1).coerceAtLeast(0) })
            LazyRow(state = pos, contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Opcion("Selecciones", mundo) { vm.liga = MUNDO } }
                items(codigos, key = { it }) { k -> Opcion(e.competencia(k), k == vm.liga, e.banderaDe(k)) { vm.liga = k } }
            }
        }
        if (esCopa) TablasCopa(vm, vm.liga, fav)
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (mundo) {
                val r = e.selecciones.equipos.values.filter { it.fifa && e.selecciones.ultima - it.ultimo < 700 }.sortedByDescending { it.elo }
                item { Nota("Ranking de fuerza de las ${r.size} selecciones. Sube quien gana, y más si el rival era fuerte. Resultados hasta el ${fechaLarga(e.selecciones.ultima)}.") }
                itemsIndexed(r, key = { _, s -> s.clave }) { i, s -> FilaFuerza(i + 1, s.clave, s.elo, r.first().elo, r.last().elo) { vm.ir(Ruta.Equipo(s.clave)) } }
                return@LazyColumn
            }
            val x = t ?: return@LazyColumn
            item { Pestanas(opciones, opciones.indexOf(vista), Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)) { vm.vista = it } }
            val viejo = x.hasta?.takeIf { LocalDate.now().toEpochDay() - it > 14 }
            when (vista) {
                "Posiciones" -> {
                    if (x.soloRegular) item { Nota("Así terminó la fase regular. La fase final no suma en esta tabla.") }
                    else if (viejo != null) item { Nota("Resultados hasta el ${fechaLarga(viejo)}.") }
                    val z = Puestos.liga(vm.liga, x.hasta); val grupos = x.filas.groupBy { Puestos.zonaDe(vm.liga, it.clave) }.toSortedMap()
                    for ((g, fs) in grupos) posiciones(g, fs, z, fav, vm)
                    if (z != null) item { Leyenda(z) }
                }
                "Todo el año" -> reclasificacion(e)?.let { (anio, filas) ->
                    item { Nota("Reclasificación $anio: suma todos los partidos de liga del año, con sus fases finales. Sirve para repartir los cupos a la Libertadores y la Sudamericana entre quienes no salieron campeones.") }
                    posiciones("", filas, null, fav, vm)
                }
                "Proyección" -> {
                    val (n, _, _) = cupos(vm.liga); val ps = proy
                    item { Nota("Se juegan 4.000 veces los ${x.pendientes.size} partidos que faltan. Así termina cada equipo${if (viejo != null) ", con resultados hasta el ${fechaLarga(viejo)}" else ""}.") }
                    if (ps == null) item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = C.local) } }
                    else {
                        item { FilaTabla("", null, listOf("Pts", "Campeón", n, "Descenso"), titulo = true, ancho = 58.dp) }
                        itemsIndexed(ps, key = { _, f -> f.clave }) { i, f ->
                            FilaTabla("${i + 1}", f.clave, listOf("${f.puntos.roundToInt()}", raya(f.campeon), raya(f.arriba), raya(f.descenso)), f.clave in fav, ancho = 58.dp, corto = true) { vm.ir(Ruta.Equipo(f.clave)) }
                        }
                        item { Nota("El descenso cuenta solo los cupos directos. No incluye repechajes ni sanciones de puntos.") }
                    }
                }
                else -> {
                    val r = x.filas.mapNotNull { f -> e.motor.clubes[f.clave]?.let { f.clave to it.elo } }.sortedByDescending { it.second }
                    item { Nota("Ranking de fuerza. Sube quien gana, y más si el rival era fuerte. Solo se compara dentro del mismo país.") }
                    itemsIndexed(r, key = { _, f -> f.first }) { i, f -> FilaFuerza(i + 1, f.first, f.second, r.first().second, r.last().second) { vm.ir(Ruta.Equipo(f.first)) } }
                }
            }
        }
    }
}

internal fun raya(p: Double) = if (p == 0.0) "–" else pct(p)

@Composable
internal fun Nota(t: String) = Text(t, style = T.nota, color = C.suave, modifier = Modifier.padding(16.dp, 10.dp))

@Composable
internal fun FilaTabla(n: String, clave: String?, celdas: List<String>, mio: Boolean = false, titulo: Boolean = false, ancho: Dp? = null, corto: Boolean = false, tramo: Tramo? = null, alTocar: () -> Unit = {}) {
    val e = LocalEstado.current
    Row(Modifier.fillMaxWidth().background(if (titulo) C.fondo else C.hoja).background(if (mio) C.amarilla.copy(alpha = .20f) else androidx.compose.ui.graphics.Color.Transparent).then(if (titulo) Modifier else Modifier.tocar(alTocar = alTocar)).padding(end = 12.dp).heightIn(min = if (titulo) 30.dp else 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(6.dp).height(if (titulo) 1.dp else 46.dp).background(tramo?.color() ?: androidx.compose.ui.graphics.Color.Transparent))
        Text(n, style = T.dorsal(18, FontWeight.Bold), color = C.suave, textAlign = TextAlign.Center, modifier = Modifier.width(32.dp))
        if (clave != null) { Escudo(clave, 26.dp); Spacer(Modifier.width(8.dp)); Text(if (corto) e.equipo(clave).let { if (it.c1.isEmpty()) it.nombre else it.nombre } else e.nombre(clave), style = if (mio) T.fuerte else T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)) } else Spacer(Modifier.weight(1f))
        celdas.forEachIndexed { i, c ->
            val fin = i == celdas.lastIndex
            Text(c, style = if (titulo) T.chico else if (ancho == null && fin || ancho != null && i == 0) T.dorsal(20) else T.dorsal(18, FontWeight.SemiBold), color = if (titulo || (!titulo && c == "–")) C.suave else C.tinta, textAlign = TextAlign.End, maxLines = 1,
                modifier = Modifier.width(if (ancho != null) (if (i == 0) 32.dp else ancho) else if (c.length > 2 || i >= 4) 34.dp else 26.dp))
        }
    }
    if (!titulo) Linea()
}

@Composable
internal fun FilaFuerza(n: Int, clave: String, elo: Double, max: Double, min: Double, alTocar: () -> Unit) {
    val e = LocalEstado.current; val f = ((elo - min) / (max - min).coerceAtLeast(1.0)).toFloat() * .92f + .08f
    Row(Modifier.fillMaxWidth().background(C.hoja).tocar(alTocar = alTocar).padding(12.dp, 8.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$n", style = T.dorsal(18, FontWeight.Bold), color = C.suave, textAlign = TextAlign.Center, modifier = Modifier.width(30.dp)); Escudo(clave, 28.dp); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) { Text(e.nombre(clave), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.height(4.dp)); Box(Modifier.fillMaxWidth(f).height(4.dp).background(C.local)) }
        Spacer(Modifier.width(12.dp)); Text("${elo.roundToInt()}", style = T.dorsal(22))
    }
    Linea()
}

@Composable
fun PantallaEquipo(vm: Modelo, clave: String) {
    val e = LocalEstado.current; val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    val js = remember(e, clave) { e.jugados(clave).sortedBy { it.dia } }; val sel = e.selecciones.equipos[clave]; val club = e.motor.clubes[clave]; val liga = e.ligaDe(clave)
    val elo = sel?.elo ?: club?.elo ?: if (e.copas.conoce(clave)) e.copas.indice(clave) else null
    val puesto = remember(e, clave) {
        if (sel != null) 1 + e.selecciones.equipos.values.count { it.fifa && e.selecciones.ultima - it.ultimo < 700 && it.elo > sel.elo }
        else if (club != null && liga != null) 1 + e.plantel(liga.codigo).count { e.motor.clubes.getValue(it).elo > club.elo } else null
    }
    val hoy = LocalDate.now().toEpochDay().toInt()
    val prox = remember(e, clave) { renglones(e, e.partidos.filter { !it.jugado && it.dia >= hoy && (it.local == clave || it.visita == clave) }.take(5)) }
    LazyColumn(Modifier.fillMaxSize().background(C.fondo), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
        item {
            Column(Modifier.fillMaxWidth().cancha(true).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                BarraArriba(if (sel != null) "Selección" else e.lugar(clave), vm::volver) {
                    val si = clave in fav
                    BotonIcono(if (si) R.drawable.ic_estrella_llena else R.drawable.ic_estrella, if (si) "Quitar de tus equipos" else "Agregar a tus equipos", if (si) C.amarilla else C.cal) { vm.repo.gustos.alternar(clave) }
                }
                Escudo(clave, 112.dp); Spacer(Modifier.height(6.dp)); Nombre(e.nombre(clave), T.dorsal(36), C.cal, Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 40.dp)); Spacer(Modifier.height(14.dp))
            }
        }
        if (elo != null) item {
            Seccion("Fuerza", puesto?.let { "$it.º ${if (sel != null) "del mundo" else "de su liga"}" } ?: "Escala internacional") {
                Text("${elo.roundToInt()}", style = T.dorsal(48)); val s = js.takeLast(if (sel != null) 60 else 90).map { if (it.local == clave) it.eloL else it.eloV } + elo.roundToInt()
                if (s.size > 4 && (sel != null || club != null)) { Curva(s); Row { Text(fechaCorta(js[maxOf(0, js.size - s.size + 1)].dia), style = T.chico, color = C.suave, modifier = Modifier.weight(1f)); Text(fechaCorta(js.last().dia), style = T.chico, color = C.suave) } }
            }
        }
        if (js.isNotEmpty()) item {
            val u = js.takeLast(10); val gf = u.sumOf { if (it.local == clave) it.gl else it.gv }; val gc = u.sumOf { if (it.local == clave) it.gv else it.gl }
            Seccion("Últimos ${u.size}") {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { for (j in u) Ficha(letra(j, clave), 26.dp) }
                Spacer(Modifier.height(10.dp)); Text("$gf ${if (gf == 1) "gol" else "goles"} a favor y $gc en contra.", color = C.suave)
            }
        }
        if (prox.isNotEmpty()) { item { Spacer(Modifier.height(8.dp)); Column(Modifier.fillMaxWidth().background(C.hoja).padding(16.dp, 14.dp, 16.dp, 4.dp)) { Text("Lo que viene", style = T.seccion) } }
            items(prox, key = { "p" + e.clave(it.p) }) { r -> Text(fechaLarga(r.p.dia), style = T.chico, color = C.suave, modifier = Modifier.fillMaxWidth().background(C.hoja).padding(start = 16.dp, top = 8.dp)); FilaPartido(r) { vm.ir(Ruta.Partido(r.p.cruce(e))) }; Linea() } }
        item { Seccion("Resultados") { if (js.isEmpty()) Text("Sin partidos registrados.", color = C.suave); js.takeLast(15).reversed().forEachIndexed { i, j -> if (i > 0) Linea(); Resultado(e, j, clave) } }; Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun Curva(s: List<Int>) {
    val c = C.local; val g = C.linea; val min = s.min(); val max = s.max()
    Row(Modifier.padding(vertical = 8.dp)) {
        Canvas(Modifier.weight(1f).height(110.dp).semantics { contentDescription = "La fuerza se movió entre $min y $max" }) {
            fun y(v: Int) = size.height * (.06f + .88f * (1 - (v - min).toFloat() / (max - min).coerceAtLeast(1)))
            for (v in listOf(min, max)) drawLine(g, Offset(0f, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            val p = Path(); val paso = (size.width - 5.dp.toPx()) / (s.size - 1); s.forEachIndexed { i, v -> if (i == 0) p.moveTo(0f, y(v)) else p.lineTo(i * paso, y(v)) }
            drawPath(p, c, style = Stroke(2.4.dp.toPx(), join = StrokeJoin.Round)); drawCircle(c, 5.dp.toPx(), Offset((s.size - 1) * paso, y(s.last())))
        }
        Column(Modifier.height(110.dp).padding(start = 8.dp), Arrangement.SpaceBetween) { Text("$max", style = T.chico, color = C.suave); Text("$min", style = T.chico, color = C.suave) }
    }
}
