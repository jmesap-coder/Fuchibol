package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    Zona.ORO -> Color(0xFF2F6BD0); Zona.PLATA -> Color(0xFFE08A1E); Zona.BRONCE -> Color(0xFF7C5CC4); Zona.SUBE -> Color(0xFF1E8A5A)
    Zona.SIGUE -> Color(0xFF2F6BD0); Zona.PELIGRO -> Color(0xFFC9363E); Zona.BAJA -> Color(0xFFC9363E)
}.let { if (directo) it else it.copy(alpha = .45f) }

/** Una tabla con sus puestos de copa, playoff y descenso marcados. */
fun LazyListScope.posiciones(nombre: String, filas: List<Fila>, z: Puestos?, fav: Set<String>, vm: Modelo, forma: Map<String, List<Char>> = emptyMap(), viva: Movida = Movida()) {
    item(key = "t$nombre") { CabezaTabla(nombre, vm) }
    filas(filas, { it.clave }, sangria = 46.dp) { i, f -> FilaPuesto(i + 1, f, vm.tablaCompleta, forma[f.clave].orEmpty(), f.clave in fav, z?.de(i + 1), viva.movio[f.clave], viva.parciales[f.clave]) { vm.ir(Ruta.Equipo(f.clave)) } }
}

/** El nombre del grupo, el cambio entre la tabla resumida y la completa, y las columnas. */
@Composable
internal fun CabezaTabla(nombre: String, vm: Modelo) = Column(Modifier.padding(top = if (nombre.isEmpty()) 8.dp else 24.dp)) {
    if (nombre.isNotEmpty()) Filete(Modifier.padding(horizontal = MARGEN))
    Row(Modifier.padding(start = MARGEN, end = MARGEN - 8.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(nombre, style = T.seccion, modifier = Modifier.weight(1f).then(if (nombre.isEmpty()) Modifier else Modifier.semantics { heading() }))
        Text(if (vm.tablaCompleta) "Ver la forma" else "Ver tabla completa", style = T.cifra(13), modifier = Modifier.clip(ESQUINA).tocar { vm.tablaCompleta = !vm.tablaCompleta }.padding(8.dp, 10.dp))
    }
    FilaPuesto(0, null, vm.tablaCompleta, emptyList()); Linea()
}

/** Qué significa cada color, con los puestos escritos para no depender solo de él. */
@Composable
fun Leyenda(z: Puestos) {
    Column(Modifier.padding(MARGEN, 20.dp, MARGEN, 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in z.tramos) Row(Modifier.semantics(true) { }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(4.dp, 18.dp).background(t.color())); Spacer(Modifier.width(10.dp))
            Text(if (t.desde == t.hasta) "${t.desde}" else "${t.desde} a ${t.hasta}", style = T.cifra(18), modifier = Modifier.width(60.dp)); Text(t.texto, style = T.nota.copy(fontSize = T.cifra(14).fontSize))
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
    val x = c ?: run { Esqueleto(10, dice = "Cargando la competición"); return }
    val vivos = parcialesDe(e, cod); val van = remember(vivos, ed) { vivos.filter { it.partido.copa?.edicion == ed && deTabla(it.partido) } }
    val con by produceState<Pair<EnCurso, Movida>?>(null, x, van) { value = if (van.isEmpty()) null else withContext(Dispatchers.Default) { campana(e, cod, ed, van).let { c -> c to movida(x.grupos.map { it.filas }, c.grupos.map { it.filas }, van) } } }
    val grupos = con?.first?.grupos ?: x.grupos; val viva = con?.second ?: Movida()
    val forma = remember(x) { formas(e.partidos.filter { it.div == cod && it.copa!!.edicion == ed && it.jugado }.map { Jugado(cod, it.dia, it.local, it.visita, it.gl!!, it.gv!!, 0, 0) }) }
    val abierta = x.grupos.isNotEmpty() && x.grupos.any { it.pendientes.isNotEmpty() } && x.puestos != null
    val ch by produceState<List<Chance>?>(null, x) { value = null; if (abierta) value = withContext(Dispatchers.Default) { chances(e, x) } }
    val calculadas = ch
    val opciones = listOfNotNull("Posiciones".takeIf { x.grupos.isNotEmpty() }, "Probabilidades".takeIf { abierta }, "Llaves".takeIf { x.rondas.isNotEmpty() }, "Fuerza", "Partidos")
    // sin fase de tabla, lo primero que interesa son las llaves
    val vista = opciones.getOrElse(vm.vista) { opciones[0] }
    val cal = calendarioDe(e, cod, ed, vista == "Partidos")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        if (eds.size > 1) item { LazyRow(contentPadding = PaddingValues(MARGEN, 6.dp, MARGEN, 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(eds) { a -> Opcion(nombreEdicion(cod, a), a == ed) { vm.edicion = cod to a } } } }
        item { Pestanas(opciones, opciones.indexOf(vista), Modifier.padding(top = if (eds.size > 1) 10.dp else 0.dp)) { vm.vista = it } }
        when (vista) {
            "Posiciones" -> { if (viva.parciales.isNotEmpty()) item(key = "vivo") { NotaViva(viva) }; for (g in grupos) posiciones(g.nombre, g.filas, x.puestos, fav, vm, forma, viva); x.puestos?.let { item { Leyenda(it) } } }
            "Probabilidades" -> {
                val l = calculadas; val faltan = x.grupos.sumOf { it.pendientes.size }.let { if (cod == "LGC") x.grupos.flatMap { g -> g.pendientes }.distinct().size else it }
                if (l == null) { item { Esqueleto(10, dice = "Simulando lo que falta") }; return@LazyColumn }
                val europea = l.any { it.campeon >= 0 }; val directo = x.puestos!!.tramos[0]
                val como = if (faltan == 1) "Se jugó 4.000 veces el partido que falta." else "Se jugaron 4.000 veces los $faltan partidos que faltan" + if (europea) " y el cuadro hasta la final." else "."
                val dosPasos = europea || cod == "SUD"
                val orden = if (europea) l.sortedWith(compareBy({ -it.campeon }, { -it.sigue }, { -it.puntos })) else l.sortedWith(compareBy({ -it.directo }, { -it.puntos }))
                if (europea) item(key = "titulo") { TituloRepartido(orden.map { it.clave to it.campeon }, "es campeón", como) { vm.ir(Ruta.Equipo(it)) } } else item { Nota(como) }
                item { Column(Modifier.padding(top = if (europea) 26.dp else 8.dp)) { Filete(Modifier.padding(horizontal = MARGEN)); FilaTabla("", null, listOfNotNull("Pts", if (europea) "Gana" else null, directo.texto.substringBefore(' '), if (dosPasos) "Sigue" else null), titulo = true, ancho = 58.dp); Linea() } }
                filas(orden, { it.clave }) { i, f ->
                    FilaTabla("${i + 1}", f.clave, listOfNotNull("${f.puntos.roundToInt()}", if (europea) raya(f.campeon) else null, raya(f.directo), if (dosPasos) raya(f.sigue) else null), f.clave in fav, ancho = 58.dp, partes = listOf(null, if (europea) f.campeon else null, f.directo, if (dosPasos) f.sigue else null).filterIndexed { j, _ -> j != 1 || europea }) { vm.ir(Ruta.Equipo(f.clave)) }
                }
                if (europea) item { Nota("Gana: es campeón. Octavos: termina entre los 8 primeros. Sigue: termina entre los 24 primeros. Son estimaciones del modelo.") }
            }
            "Partidos" -> calendario(cal, vm, e)
            "Llaves" -> for (r in x.rondas) {
                item(key = "r${r.etapa}") { Titulo(r.nombre) }
                filas(r.llaves, { "l" + it.partidos.first().copa!!.id }) { _, it -> FilaLlave(it, fav) { p -> vm.ir(Ruta.Partido(p.cruce(e))) } }
            }
            else -> {
                val equipos = e.partidos.filter { it.div == cod && it.copa!!.edicion == ed }.flatMap { listOf(it.local, it.visita) }.toSet().map { it to e.copas.indice(e.torneos.getValue(cod).conf, it) }.sortedByDescending { it.second }
                item { Nota(if (e.torneos.getValue(cod).nacional) "Pone en la misma escala a clubes de todas las divisiones. Los que no juegan en una liga que siga la app parten del nivel típico de esos clubes." else "Fuerza internacional: pone en la misma escala a clubes de países distintos, según sus resultados en copas y en su liga.") }
                filas(equipos, { it.first }) { i, f -> FilaFuerza(i + 1, f.first, f.second, equipos.first().second, equipos.last().second) { vm.ir(Ruta.Equipo(f.first)) } }
            }
        }
    }
}

@Composable
internal fun FilaLlave(l: Eliminatoria, fav: Set<String>, alTocar: (Partido) -> Unit) {
    val e = LocalEstado.current; val abierto = l.partidos.firstOrNull { !it.jugado } ?: l.partidos.last(); val empezo = l.partidos.any { it.jugado }
    val tanda = l.partidos.last().copa!!.penales?.let { (x, y) -> if (l.partidos.last().local == l.a) x to y else y to x }
    val vivo = enVivo(abierto); val suma = vivo?.let { if (abierto.local == l.a) it.local.goles to it.visita.goles else it.visita.goles to it.local.goles } ?: (0 to 0)
    val pa = (l.probA * 100).roundToInt().coerceIn(1, 99)
    Column(Modifier.fillMaxWidth().tocar { alTocar(abierto) }.padding(16.dp, 11.dp)) {
        for ((t, g, k) in listOf(Triple(l.a, l.golesA, 0), Triple(l.b, l.golesB, 1))) Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Escudo(t, 26.dp); Spacer(Modifier.width(10.dp))
            Text(e.nombre(t), style = if (l.pasa == t || t in fav) T.fuerte else T.normal, color = if (l.pasa != null && l.pasa != t) C.suave else C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (l.pasa == null) Text("${if (k == 0) pa else 100 - pa}%", style = T.cifra(20, if ((k == 0) == (pa >= 50)) FontWeight.Bold else FontWeight.Medium), color = if ((k == 0) == (pa >= 50)) C.tinta else C.suave, modifier = Modifier.padding(end = 10.dp))
            if (empezo || vivo != null) Text("${g + if (k == 0) suma.first else suma.second}" + (tanda?.let { " (${if (k == 0) it.first else it.second})" } ?: ""), style = T.cifra(21), color = if (vivo?.terminado == false) C.vivo else C.tinta)
        }
        if (l.pasa == null) ConColores(l.a, l.b) { BarraTres(doubleArrayOf(l.probA, 0.0, 1 - l.probA), 8.dp, Modifier.padding(start = 36.dp, top = 4.dp, bottom = 4.dp)) }
        val txt = when {
            vivo != null -> (if (l.partidos.size > 1 && empezo) "Global con el partido de hoy, que va ${suma.first}-${suma.second}. " else "") + "La probabilidad de pasar es la de antes del partido."
            l.pasa != null && l.partidos.size > 1 -> l.partidos.joinToString(" y ", "Partidos: ") { p -> val (x, y) = p.copa!!.alargue ?: (p.gl!! to p.gv!!); if (p.local == l.a) "$x-$y" else "$y-$x" }
            l.pasa != null -> fechaCorta(l.partidos.last().dia)
            else -> "Probabilidad de pasar. ${if (empezo) "Vuelta" else if (l.partidos.size > 1) "Ida" else "Se juega"} el ${fechaLarga(abierto.fechaLocal(ZONA).toEpochDay().toInt())}"
        }
        if (vivo != null) Box(Modifier.padding(start = 36.dp, top = 2.dp)) { Ahora(vivo.minuto, vivo.terminado) }
        Text(txt, style = T.chico, color = C.suave, modifier = Modifier.padding(start = 36.dp, top = 2.dp))
    }
}
