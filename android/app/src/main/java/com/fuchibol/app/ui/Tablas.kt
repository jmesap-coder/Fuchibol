package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.vivo.Vivos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun Tablas(vm: Modelo) {
    val e = LocalEstado.current; val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    val b = remember(e) { Buscador(e) }; val mias by vm.repo.gustos.tablas.collectAsStateWithLifecycle()
    val mundo = vm.liga == MUNDO; val esCopa = vm.liga in e.torneos
    val t by produceState<Tabla?>(null, e, vm.liga) { value = null; if (!mundo && !esCopa) value = withContext(Dispatchers.Default) { tabla(e, vm.liga) } }
    val proy by produceState<List<Proyeccion>?>(null, t) { value = null; t?.takeIf { it.completa }?.let { x -> value = withContext(Dispatchers.Default) { proyectar(e, vm.liga, x) } } }
    // se leen antes de armar la lista: así no cambia mientras se mide
    val lista = t; val ps = proy
    val opciones = if (t?.completa == true) listOf("Posiciones", "Proyección", "Fuerza", "Partidos") else if (vm.liga == "COL") listOf("Posiciones", "Todo el año", "Fuerza", "Partidos") else listOf("Posiciones", "Fuerza", "Partidos")
    val vista = opciones.getOrElse(vm.vista) { opciones[0] }
    val cal = calendarioDe(e, vm.liga, null, vista == "Partidos" && !mundo && !esCopa)
    val vivos = if (mundo || esCopa) emptyList() else parcialesDe(e, vm.liga)
    // la proyección sigue saliendo de los partidos terminados; solo las posiciones cuentan los parciales
    val con by produceState<Pair<Tabla, Movida>?>(null, t, vivos) { val base = t; value = if (base == null || vivos.isEmpty()) null else withContext(Dispatchers.Default) { tabla(e, vm.liga, vivos).let { it to movida(zonas(vm.liga, base.filas).values.toList(), zonas(vm.liga, it.filas).values.toList(), if (it.soloRegular) emptyList() else vivos) } } }
    val conVivos = con
    val forma = remember(t) { t?.let { formas(it.jugados) }.orEmpty() }
    Column(Modifier.fillMaxSize()) {
        Cabecera("Competiciones", { BotonIcono(R.drawable.ic_buscar, "Buscar competición") { vm.ir(Ruta.BuscarTabla) } }) {
            val cerca = b.todas.filter { it.codigo in mias }
            if (cerca.isNotEmpty()) {
                val pos = rememberLazyListState((cerca.indexOfFirst { it.codigo == vm.liga } - 1).coerceAtLeast(0))
                LazyRow(state = pos, contentPadding = PaddingValues(MARGEN, 0.dp, MARGEN, 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(cerca, key = { it.codigo }) { d -> Opcion(d.nombre, d.codigo == vm.liga, d.bandera) { vm.liga = d.codigo } } }
            }
            b[vm.liga]?.let { SelectorTabla(vm, it) }
        }
        if (esCopa) TablasCopa(vm, vm.liga, fav)
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (mundo) {
                val r = e.selecciones.equipos.values.filter { it.fifa && e.selecciones.ultima - it.ultimo < 700 }.sortedByDescending { it.elo }
                item { Nota("Ranking de fuerza de las ${r.size} selecciones. Sube quien gana, y más si el rival era fuerte. Resultados hasta el ${fechaLarga(e.selecciones.ultima)}.") }
                filas(r, { it.clave }) { i, s -> FilaFuerza(i + 1, s.clave, s.elo, r.first().elo, r.last().elo) { vm.ir(Ruta.Equipo(s.clave)) } }
                return@LazyColumn
            }
            val x = lista ?: run { item { Esqueleto(10, dice = "Cargando la tabla") }; return@LazyColumn }
            item { Pestanas(opciones, opciones.indexOf(vista)) { vm.vista = it } }
            val viejo = x.hasta?.takeIf { LocalDate.now().toEpochDay() - it > 14 }
            when (vista) {
                "Posiciones" -> {
                    val y = conVivos?.first ?: x; val viva = conVivos?.second ?: Movida()
                    if (viva.parciales.isNotEmpty()) item(key = "vivo") { NotaViva(viva) }
                    else if (x.soloRegular) item { Nota("Así terminó la fase regular. La fase final no suma en esta tabla.") }
                    else if (viejo != null) item { Nota("Resultados hasta el ${fechaLarga(viejo)}.") }
                    val z = Puestos.liga(vm.liga, y.hasta)
                    for ((g, fs) in zonas(vm.liga, y.filas)) posiciones(g, fs, z, fav, vm, forma, viva)
                    if (z != null) item { Leyenda(z) }
                }
                "Todo el año" -> reclasificacion(e, vivos)?.let { (anio, filas) ->
                    val viva = movida(listOfNotNull(reclasificacion(e)?.second), listOf(filas), vivos)
                    if (viva.parciales.isNotEmpty()) item(key = "vivo") { NotaViva(viva) }
                    item { Nota("Reclasificación $anio: suma todos los partidos de liga del año, con sus fases finales. Sirve para repartir los cupos a la Libertadores y la Sudamericana entre quienes no salieron campeones.") }
                    posiciones("", filas, null, fav, vm, formas(e.jugadosClubes.filter { it.comp == "COL" }.takeLast(500)), viva)
                }
                "Proyección" -> {
                    val (n, _, _) = cupos(vm.liga)
                    if (ps == null) item { Esqueleto(10, dice = "Simulando lo que falta") }
                    else {
                        item(key = "titulo") { TituloRepartido(ps.map { it.clave to it.campeon }.sortedByDescending { it.second }, "gana la liga", "Se jugaron 4.000 veces los ${x.pendientes.size} partidos que faltan${if (viejo != null) ", con resultados hasta el ${fechaLarga(viejo)}" else ""}.") { vm.ir(Ruta.Equipo(it)) } }
                        item { Column(Modifier.padding(top = 26.dp)) { Filete(Modifier.padding(horizontal = MARGEN)); FilaTabla("", null, listOf("Pts", "Campeón", n, "Descenso"), titulo = true, ancho = 58.dp); Linea() } }
                        filas(ps, { it.clave }) { i, f ->
                            FilaTabla("${i + 1}", f.clave, listOf("${f.puntos.roundToInt()}", raya(f.campeon), raya(f.arriba), raya(f.descenso)), f.clave in fav, ancho = 58.dp, partes = listOf(null, f.campeon, f.arriba, f.descenso)) { vm.ir(Ruta.Equipo(f.clave)) }
                        }
                        item { Nota("Pts son los puntos que se esperan al final. El descenso cuenta solo los cupos directos, sin repechajes ni sanciones. Son estimaciones del modelo.") }
                    }
                }
                "Partidos" -> calendario(cal, vm, e)
                else -> {
                    val r = x.filas.mapNotNull { f -> e.motor.clubes[f.clave]?.let { f.clave to it.elo } }.sortedByDescending { it.second }
                    item { Nota("Ranking de fuerza. Sube quien gana, y más si el rival era fuerte. Solo se compara dentro del mismo país.") }
                    filas(r, { it.first }) { i, f -> FilaFuerza(i + 1, f.first, f.second, r.first().second, r.last().second) { vm.ir(Ruta.Equipo(f.first)) } }
                }
            }
        }
    }
}

internal fun raya(p: Double) = if (p == 0.0) "–" else pct(p)

/** Las filas de cada conferencia, o todas juntas donde no hay. */
internal fun zonas(div: String, filas: List<Fila>) = filas.groupBy { Puestos.zonaDe(div, it.clave) }.toSortedMap()

/** Los parciales de [div], al día mientras la pantalla esté a la vista. */
@Composable
internal fun parcialesDe(e: Estado, div: String): List<Parcial> {
    val ctx = androidx.compose.ui.platform.LocalContext.current; val vivos by Vivos.ahora.collectAsStateWithLifecycle(); val ahora = relojVivo()
    SeguirMarcadores(remember(e, div, ahora / 600) { div in Vivos.equivalencias(ctx).divisiones && hayCerca(e, div, ahora) })
    return remember(e, div, vivos) { parciales(e, div, vivos, ahora) }
}

/** Avisa que la tabla cuenta partidos sin terminar, para que nadie la tome por definitiva. */
@Composable
internal fun NotaViva(v: Movida) {
    val l = v.parciales.values.distinct(); val n = l.count { !it.terminado }
    Row(Modifier.padding(MARGEN, 12.dp).semantics(true) { }) {
        if (n > 0) { Box(Modifier.padding(top = 5.dp).size(7.dp).background(C.vivo, androidx.compose.foundation.shape.CircleShape)); Spacer(Modifier.width(8.dp)) }
        Text(if (n == 0) "Incluye los partidos que acaban de terminar." else "Posiciones en vivo: ${if (n == 1) "cuentan el partido en juego como va" else "cuentan los $n partidos en juego como van"} y cambian con cada gol.", style = T.nota, color = C.suave)
    }
}

@Composable
internal fun Nota(t: String) = Text(t, style = T.nota, color = C.suave, modifier = Modifier.padding(MARGEN, 12.dp))

private val PUESTO = 30.dp

/** El puesto, el escudo y el nombre, iguales en todas las tablas. La zona es una barra contra el borde: maciza si el cupo es directo, partida si pasa por una fase previa. */
@Composable
private fun RowScope.Inicio(n: String, clave: String?, mio: Boolean, movio: Int?, vivo: Parcial? = null) {
    val e = LocalEstado.current; Spacer(Modifier.width(MARGEN - 6.dp))
    Box(Modifier.width(PUESTO), Alignment.Center) { Text(n, style = T.cifra(18, if (mio) FontWeight.Bold else FontWeight.Medium), color = if (mio) C.tinta else C.suave) }
    if (clave == null) { Spacer(Modifier.weight(1f)); return }
    Escudo(clave, 23.dp); Spacer(Modifier.width(9.dp))
    Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) {
        Nombre(e.nombre(clave), if (mio) T.fuerte.copy(fontWeight = FontWeight.Bold) else T.medio, C.tinta, Modifier.weight(1f, false), lineas = 1, minimo = 11, centro = false)
        if (movio != null && movio != 0) Text((if (movio > 0) "▲" else "▼") + kotlin.math.abs(movio), style = T.chico.copy(fontSize = 11.sp), color = if (movio > 0) C.bien else C.mal, maxLines = 1, modifier = Modifier.padding(start = 5.dp).semantics { contentDescription = if (movio > 0) "Subió $movio" else "Bajó ${-movio}" })
    }
        // como va su partido, con sus goles primero
        if (vivo != null) Row(Modifier.padding(top = 1.dp, end = 4.dp).clearAndSetSemantics { contentDescription = "${if (vivo.terminado) "Terminó" else "Va"} ${vivo.marcador(clave)} contra ${e.nombre(vivo.rival(clave))}, ${vivo.minuto}" }, verticalAlignment = Alignment.CenterVertically) {
            Text(vivo.marcador(clave), style = T.cifra(13, FontWeight.Bold), color = if (vivo.terminado) C.tinta else sobre(C.vivo), maxLines = 1, softWrap = false, modifier = Modifier.background(if (vivo.terminado) C.hueco else C.vivo, ESQUINA).padding(horizontal = 5.dp))
            Text("vs. ${e.nombre(vivo.rival(clave))}", style = T.chico.copy(fontSize = 11.sp), color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 5.dp))
        }
    }
}

@Composable
private fun Modifier.zona(t: Tramo?): Modifier { val c = t?.color() ?: return this; return drawBehind { val w = 4.dp.toPx(); if (t.directo) drawRect(c, size = androidx.compose.ui.geometry.Size(w, size.height)) else { var y = 0f; val p = 6.dp.toPx(); while (y < size.height) { drawRect(c, Offset(0f, y), androidx.compose.ui.geometry.Size(w, p * .55f)); y += p } } } }

/** Una fila de posiciones. Sin [f] es la cabecera. */
@Composable
internal fun FilaPuesto(n: Int, f: Fila?, completa: Boolean, forma: List<Char>, mio: Boolean = false, tramo: Tramo? = null, movio: Int? = null, vivo: Parcial? = null, alTocar: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().background(if (mio) C.hueco else androidx.compose.ui.graphics.Color.Transparent).zona(tramo).then(if (f == null) Modifier else Modifier.tocar(alTocar = alTocar)).padding(end = MARGEN).heightIn(min = if (f == null) 32.dp else 44.dp), verticalAlignment = Alignment.CenterVertically) {
        // la tabla completa deja poco para el nombre: sin flechas y, en pantallas angostas o con letra grande, sin los goles (queda la diferencia)
        Inicio(if (f == null) "" else "$n", f?.clave, mio, movio.takeUnless { completa }, vivo); val conGoles = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp / it.fontScale } >= 330
        @Composable fun celda(t: String, x: String, ancho: Int, fuerte: Boolean = false) = Text(if (f == null) t else x, style = if (f == null) T.chico else if (fuerte) T.cifra(21) else T.cifra(18, FontWeight.Medium), color = if (f == null || !fuerte) C.suave else C.tinta, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(ancho.dp))
        val dif = f?.let { if (it.dif > 0) "+${it.dif}" else "${it.dif}".replace('-', '−') }.orEmpty()
        celda("PJ", "${f?.pj}", 26)
        if (completa) { celda("G", "${f?.g}", 24); celda("E", "${f?.e}", 24); celda("P", "${f?.p}", 24); if (conGoles) celda("Goles", "${f?.gf}-${f?.gc}", 46) }
        celda("DG", dif, if (completa) 32 else 36)
        if (!completa) Box(Modifier.width(58.dp), Alignment.CenterEnd) { if (f == null) Text("Forma", style = T.chico, color = C.suave) else Pulso(forma) }
        celda("Pts", "${f?.pts}", 36, true)
    }
}

/** Los últimos cinco resultados de cada equipo dentro de [js], del más viejo al más nuevo. */
internal fun formas(js: List<Jugado>): Map<String, List<Char>> {
    val m = HashMap<String, MutableList<Char>>()
    for (j in js.sortedBy { it.dia }) { m.getOrPut(j.local) { ArrayList() } += letra(j, j.local); m.getOrPut(j.visita) { ArrayList() } += letra(j, j.visita) }
    return m.mapValues { it.value.takeLast(5) }
}

/** Una fila con probabilidades. Debajo de cada porcentaje va su medida, para comparar sin leer los números. */
@Composable
internal fun FilaTabla(n: String, clave: String?, celdas: List<String>, mio: Boolean = false, titulo: Boolean = false, ancho: Dp, partes: List<Double?> = emptyList(), alTocar: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().background(if (mio) C.hueco else androidx.compose.ui.graphics.Color.Transparent).then(if (titulo) Modifier else Modifier.tocar(alTocar = alTocar)).padding(end = MARGEN).heightIn(min = if (titulo) 32.dp else 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Inicio(n, clave, mio, null)
        celdas.forEachIndexed { i, c ->
            Column(Modifier.width(if (i == 0) 34.dp else ancho).padding(start = if (i == 0) 0.dp else if (titulo) 2.dp else 9.dp), horizontalAlignment = Alignment.End) {
                Text(c, style = if (titulo) T.chico.copy(fontFamily = Angosta, fontSize = 13.sp) else T.cifra(19, if (i < 2) FontWeight.Bold else FontWeight.Medium), color = if (titulo || c == "–") C.suave else C.tinta, maxLines = 1, softWrap = false)
                partes.getOrNull(i)?.let { x -> val tintaDe = if (i == 1) C.tinta else C.suave; val pista = C.linea; Canvas(Modifier.fillMaxWidth().height(3.dp)) { val w = size.width * x.toFloat().coerceIn(0f, 1f); drawRect(pista); if (x > 0) drawRect(tintaDe, Offset.Zero, androidx.compose.ui.geometry.Size(w, size.height)) } }
            }
        }
    }
}

/**
 * El título como si fuera una franja de probabilidad más: entera es el 100% y cada candidato ocupa lo que le toca, con su escudo y su color.
 * Los que no llegan a verse quedan juntos en la parte rayada.
 */
@Composable
internal fun TituloRepartido(l: List<Pair<String, Double>>, que: String, nota: String, alTocar: (String) -> Unit) {
    val e = LocalEstado.current; val (k, p) = l.firstOrNull() ?: return; val vistos = l.filter { it.second >= .07 }.take(5); val resto = 1 - vistos.sumOf { it.second }; val otros = l.count { it.second > 0 } - vistos.size
    Column(Modifier.padding(MARGEN, 18.dp, MARGEN, 0.dp)) {
        Text("${e.nombre(k)} $que en ${pct(p)} de las simulaciones", style = T.titulo, modifier = Modifier.semantics { heading() }); Text(nota, style = T.nota, color = C.suave, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            for ((i, x) in vistos.withIndex()) Column(Modifier.weight(x.second.toFloat().coerceAtLeast(.11f)).tocar { alTocar(x.first) }.semantics(true) { contentDescription = "${e.nombre(x.first)}, ${pct(x.second)}" }, horizontalAlignment = Alignment.Start) {
                Row(verticalAlignment = Alignment.CenterVertically) { Escudo(x.first, if (i == 0) 30.dp else 22.dp) }
                Text(pct(x.second), style = T.cifra(if (i == 0) 28 else 20), maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics { })
                ConColores(x.first, x.first) { Box(Modifier.fillMaxWidth().height(if (i == 0) 30.dp else 18.dp).background(C.local)) }
            }
            if (resto > .005) Column(Modifier.weight(resto.toFloat().coerceAtLeast(.13f)).semantics(true) { contentDescription = "Otros $otros equipos, ${pct(resto)}" }) {
                Text("Otros", style = T.chico, color = C.suave, maxLines = 1, softWrap = false); Text(pct(resto), style = T.cifra(20, FontWeight.Medium), color = C.suave, maxLines = 1, softWrap = false)
                val c = C.empate; Canvas(Modifier.fillMaxWidth().height(18.dp)) { rayado(c, Offset.Zero, size, 6.dp.toPx(), 1.6.dp.toPx()) }
            }
        }
    }
}

class DeLiga(val proximos: List<Renglon>, val jugados: List<Renglon>)

/** Lo que viene y lo último de una competición, ya con sus pronósticos. */
@Composable
internal fun calendarioDe(e: Estado, div: String, edicion: Int?, activo: Boolean): DeLiga? {
    val d by produceState<DeLiga?>(null, e, div, edicion, activo) {
        value = null; if (!activo) return@produceState; val hoy = LocalDate.now().toEpochDay()
        value = withContext(Dispatchers.Default) {
            val l = e.partidos.filter { it.div == div && (edicion == null || it.copa?.edicion == edicion) }
            DeLiga(renglones(e, l.filter { !it.jugado && it.dia >= hoy - 1 }.sortedBy { it.inicio ?: (it.dia * 86400L) }.take(30)), renglones(e, l.filter { it.jugado }.takeLast(30).reversed()))
        }
    }
    return d
}

internal fun LazyListScope.calendario(c: DeLiga?, vm: Modelo, e: Estado) {
    if (c == null) { item { Esqueleto(8, dice = "Cargando los partidos") }; return }
    if (c.proximos.isEmpty() && c.jugados.isEmpty()) { item { Vacio("Sin partidos", "No hay partidos de esta competición en el calendario.") }; return }
    for ((t, l) in listOf("Próximos" to c.proximos, "Resultados" to c.jugados)) if (l.isNotEmpty()) {
        item(key = "cal$t") { Titulo(t) }
        for ((d, ps) in l.groupBy { it.p.fechaLocal(ZONA) }) {
            item(key = "cal$t$d") { Text(fechaLarga(d.toEpochDay().toInt()), style = T.fuerte, modifier = Modifier.fillMaxWidth().background(C.hueco).padding(MARGEN, 6.dp).semantics { heading() }) }
            filas(ps, { t + e.clave(it.p) }, sangria = 64.dp) { _, r -> FilaPartido(r) { vm.ir(Ruta.Partido(r.p.cruce(e))) } }
        }
    }
}

@Composable
internal fun FilaFuerza(n: Int, clave: String, elo: Double, max: Double, min: Double, alTocar: () -> Unit) {
    val f = ((elo - min) / (max - min).coerceAtLeast(1.0)).toFloat() * .92f + .08f
    Row(Modifier.fillMaxWidth().tocar(alTocar = alTocar).padding(end = MARGEN).heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Inicio("$n", clave, false, null); Spacer(Modifier.width(10.dp))
        ConColores(clave, clave) { Box(Modifier.width(96.dp).height(10.dp)) { Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(C.local)) } }
        Text("${elo.roundToInt()}", style = T.cifra(20), textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
    }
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
            Pizarra(arriba = true) { Column(Modifier.statusBarsPadding()) {
                BarraArriba(if (sel != null) "Selección" else e.lugar(clave), vm::volver) {
                    val si = clave in fav
                    BotonIcono(if (si) R.drawable.ic_estrella_llena else R.drawable.ic_estrella, if (si) "Quitar de tus equipos" else "Agregar a tus equipos") { vm.repo.gustos.alternar(clave) }
                }
                Row(Modifier.fillMaxWidth().padding(MARGEN, 10.dp, MARGEN, 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Escudo(clave, 92.dp); Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Nombre(e.nombre(clave), T.cifra(36), C.tinta, minimo = 22, centro = false)
                        if (elo != null) Text("Fuerza ${elo.roundToInt()}" + (puesto?.let { ", $it.º ${if (sel != null) "del mundo" else "de su liga"}" } ?: ""), style = T.nota, color = C.suave, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                        if (js.isNotEmpty()) Pulso(js.takeLast(10).map { letra(it, clave) }, cuantos = 10)
                    }
                }
                ConColores(clave, clave) { Box(Modifier.fillMaxWidth().height(5.dp).background(C.local)) }
            } }
        }
        if (elo != null) item {
            Seccion("Fuerza", if (sel == null && club == null) "Escala internacional" else null) {
                Text("${elo.roundToInt()}", style = T.cifra(44)); val s = js.takeLast(if (sel != null) 60 else 90).map { if (it.local == clave) it.eloL else it.eloV } + elo.roundToInt()
                if (s.size > 4 && (sel != null || club != null)) { Curva(s); Row { Text(fechaCorta(js[maxOf(0, js.size - s.size + 1)].dia), style = T.chico, color = C.suave, modifier = Modifier.weight(1f)); Text(fechaCorta(js.last().dia), style = T.chico, color = C.suave) } }
            }
        }
        if (js.isNotEmpty()) item {
            val u = js.takeLast(10); val gf = u.sumOf { if (it.local == clave) it.gl else it.gv }; val gc = u.sumOf { if (it.local == clave) it.gv else it.gl }
            Seccion("Últimos ${u.size}") {
                Text("$gf ${if (gf == 1) "gol" else "goles"} a favor y $gc en contra.", style = T.cifra(22)); Spacer(Modifier.height(8.dp))
                for (j in u.reversed()) { Linea(); ContraQuien(e, j, clave) { vm.ir(Ruta.Partido(e.partidoDe(j).cruce(e))) } }
            }
        }
        if (prox.isNotEmpty()) { item { Titulo("Próximos partidos") }
            filas(prox, { "p" + e.clave(it.p) }) { _, r -> Text("${e.competencia(r.p.div)}, ${fechaLarga(r.p.dia)}", style = T.chico, color = C.suave, modifier = Modifier.padding(start = MARGEN, top = 10.dp)); FilaPartido(r) { vm.ir(Ruta.Partido(r.p.cruce(e))) } } }
        item { if (js.size > 10) Seccion("Resultados anteriores") { js.dropLast(10).takeLast(15).reversed().forEachIndexed { i, j -> if (i > 0) Linea(); ContraQuien(e, j, clave) { vm.ir(Ruta.Partido(e.partidoDe(j).cruce(e))) } } } else if (js.isEmpty()) Vacio("Sin partidos registrados", "Los datos de la app no traen partidos de este equipo."); Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun Curva(s: List<Int>) {
    val c = C.tinta; val g = C.linea; val min = s.min(); val max = s.max()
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
