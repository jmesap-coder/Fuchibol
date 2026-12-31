package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

fun Tramo.color(): Color = when (zona) {
    Zona.ORO -> Color(0xFF4A7BC8); Zona.PLATA -> Color(0xFFCB8A3A); Zona.BRONCE -> Color(0xFF8468B3); Zona.SUBE -> Color(0xFF3C9468)
    Zona.SIGUE -> Color(0xFF4A7BC8); Zona.PELIGRO -> Color(0xFFC0504D); Zona.BAJA -> Color(0xFFC0504D)
}.let { if (directo) it else it.copy(alpha = .45f) }

/** Una tabla con sus puestos de copa, playoff y descenso marcados. */
fun LazyListScope.posiciones(nombre: String, filas: List<Fila>, z: Puestos?, fav: Set<String>, vm: Modelo) {
    if (nombre.isNotEmpty()) item(key = "g$nombre") { Text(nombre, style = T.seccion, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 2.dp).semantics { heading() }) }
    item(key = "t$nombre") { FilaTabla("", null, listOf("PJ", "G", "E", "P", "DG", "Pts"), titulo = true) }
    itemsIndexed(filas, key = { _, f -> f.clave }) { i, f ->
        FilaTabla("${i + 1}", f.clave, listOf("${f.pj}", "${f.g}", "${f.e}", "${f.p}", if (f.dif > 0) "+${f.dif}" else "${f.dif}", "${f.pts}"), f.clave in fav, tramo = z?.de(i + 1)) { vm.ir(Ruta.Equipo(f.clave)) }
    }
}

/** Qué significa cada color, con los puestos escritos para no depender solo de él. */
@Composable
fun Leyenda(z: Puestos) {
    Column(Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in z.tramos) Row(Modifier.semantics(true) { }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(3.dp, 20.dp).background(t.color())); Spacer(Modifier.width(10.dp))
            Text(if (t.desde == t.hasta) "${t.desde}" else "${t.desde} a ${t.hasta}", style = T.cifra(14), modifier = Modifier.width(64.dp)); Text(t.texto)
        }
        if (z.nota != null) Text(z.nota, style = T.nota, color = C.suave)
    }
}

@Composable
fun TablasCopa(vm: Modelo, cod: String, fav: Set<String>) {
    val e = LocalEstado.current; val hoy = LocalDate.now().toEpochDay().toInt()
    val eds = remember(e, cod) { ediciones(e, cod).take(4) }
    val ed = vm.edicion?.takeIf { it.first == cod && it.second in eds }?.second ?: remember(e, cod) { edicionActual(e, cod, hoy) } ?: return
    val c by produceState<EnCurso?>(null, e, cod, ed) { value = null; value = withContext(Dispatchers.Default) { campana(e, cod, ed) } }
    val x = c ?: return
    val abierta = x.grupos.isNotEmpty() && x.grupos.any { it.pendientes.isNotEmpty() } && x.puestos != null
    val ch by produceState<List<Chance>?>(null, x) { value = null; if (abierta) value = withContext(Dispatchers.Default) { chances(e, x) } }
    val calculadas = ch
    val opciones = listOfNotNull("Posiciones".takeIf { x.grupos.isNotEmpty() }, "Probabilidades".takeIf { abierta }, "Llaves".takeIf { x.rondas.isNotEmpty() }, "Fuerza")
    // sin fase de tabla, lo primero que interesa son las llaves
    val vista = opciones.getOrElse(vm.vista) { opciones[0] }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        if (eds.size > 1) item { LazyRow(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(eds) { a -> Opcion(nombreEdicion(cod, a), a == ed) { vm.edicion = cod to a } } } }
        item { Pestanas(opciones, opciones.indexOf(vista), Modifier.padding(top = if (eds.size > 1) 10.dp else 0.dp)) { vm.vista = it } }
        when (vista) {
            "Posiciones" -> { for (g in x.grupos) posiciones(g.nombre, g.filas, x.puestos, fav, vm); x.puestos?.let { item { Leyenda(it) } } }
            "Probabilidades" -> {
                val l = calculadas; val faltan = x.grupos.sumOf { it.pendientes.size }.let { if (cod == "LGC") x.grupos.flatMap { g -> g.pendientes }.distinct().size else it }
                if (l == null) { item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = C.local) } }; return@LazyColumn }
                val europea = l.any { it.campeon >= 0 }; val directo = x.puestos!!.tramos[0]
                item { Nota(if (faltan == 1) "Se juega 4.000 veces el partido que falta." else "Se juegan 4.000 veces los $faltan partidos que faltan." + if (europea) " Luego se arma el cuadro según los puestos, hasta la final." else "") }
                val dosPasos = europea || cod == "SUD"
                item { FilaTabla("", null, listOfNotNull("Pts", if (europea) "Gana" else null, directo.texto.substringBefore(' '), if (dosPasos) "Sigue" else null), titulo = true, ancho = 58.dp) }
                val orden = if (europea) l.sortedWith(compareBy({ -it.campeon }, { -it.sigue }, { -it.puntos })) else l.sortedWith(compareBy({ -it.directo }, { -it.puntos }))
                itemsIndexed(orden, key = { _, f -> f.clave }) { i, f ->
                    FilaTabla("${i + 1}", f.clave, listOfNotNull("${f.puntos.roundToInt()}", if (europea) raya(f.campeon) else null, raya(f.directo), if (dosPasos) raya(f.sigue) else null), f.clave in fav, ancho = 58.dp, corto = true) { vm.ir(Ruta.Equipo(f.clave)) }
                }
                if (europea) item { Nota("Gana: es campeón. Octavos: termina entre los 8 primeros. Sigue: termina entre los 24 primeros.") }
            }
            "Llaves" -> for (r in x.rondas) {
                item(key = "r${r.etapa}") { Text(r.nombre, style = T.seccion, modifier = Modifier.padding(16.dp, 18.dp, 16.dp, 8.dp).semantics { heading() }) }
                items(r.llaves, key = { "l" + it.partidos.first().copa!!.id }) { FilaLlave(it, fav) { p -> vm.ir(Ruta.Partido(p.cruce(e))) } }
            }
            else -> {
                val equipos = e.partidos.filter { it.div == cod && it.copa!!.edicion == ed }.flatMap { listOf(it.local, it.visita) }.toSet().map { it to e.copas.indice(e.torneos.getValue(cod).conf, it) }.sortedByDescending { it.second }
                item { Nota(if (e.torneos.getValue(cod).nacional) "Pone en la misma escala a clubes de todas las divisiones. Los que no juegan en una liga que siga la app parten del nivel típico de esos clubes." else "Fuerza internacional: pone en la misma escala a clubes de países distintos, según sus resultados en copas y en su liga.") }
                itemsIndexed(equipos, key = { _, f -> f.first }) { i, f -> FilaFuerza(i + 1, f.first, f.second, equipos.first().second, equipos.last().second) { vm.ir(Ruta.Equipo(f.first)) } }
            }
        }
    }
}

@Composable
private fun FilaLlave(l: Eliminatoria, fav: Set<String>, alTocar: (Partido) -> Unit) {
    val e = LocalEstado.current; val abierto = l.partidos.firstOrNull { !it.jugado } ?: l.partidos.last(); val empezo = l.partidos.any { it.jugado }
    val tanda = l.partidos.last().copa!!.penales?.let { (x, y) -> if (l.partidos.last().local == l.a) x to y else y to x }
    val pa = (l.probA * 100).roundToInt().coerceIn(1, 99)
    Column(Modifier.fillMaxWidth().background(C.hoja).tocar { alTocar(abierto) }.padding(14.dp, 10.dp)) {
        for ((t, g, k) in listOf(Triple(l.a, l.golesA, 0), Triple(l.b, l.golesB, 1))) Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Escudo(t, 26.dp); Spacer(Modifier.width(10.dp))
            Text(e.nombre(t), style = if (l.pasa == t || t in fav) T.fuerte else T.normal, color = if (l.pasa != null && l.pasa != t) C.suave else C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (l.pasa == null) Text("${if (k == 0) pa else 100 - pa}%", style = T.cifra(15), color = if (k == 0) C.local else C.visita, modifier = Modifier.padding(end = 10.dp))
            if (empezo) Text("$g" + (tanda?.let { " (${if (k == 0) it.first else it.second})" } ?: ""), style = T.cifra(16))
        }
        val txt = when {
            l.pasa != null && l.partidos.size > 1 -> l.partidos.joinToString(" y ", "Partidos: ") { p -> val (x, y) = p.copa!!.alargue ?: (p.gl!! to p.gv!!); if (p.local == l.a) "$x-$y" else "$y-$x" }
            l.pasa != null -> fechaCorta(l.partidos.last().dia)
            else -> "Probabilidad de pasar. ${if (empezo) "Vuelta" else if (l.partidos.size > 1) "Ida" else "Se juega"} el ${fechaLarga(abierto.fechaLocal(ZONA).toEpochDay().toInt())}"
        }
        Text(txt, style = T.chico, color = C.suave, modifier = Modifier.padding(start = 36.dp, top = 2.dp))
    }
    Linea()
}
