package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lo que no está en el calendario: un partido entre dos equipos cualesquiera o un torneo entero. */
@Composable
fun Simulador(vm: Modelo) {
    Column(Modifier.fillMaxSize()) {
        Cabecera("Simulador")
        Pestanas(listOf("Partido", "Torneo"), vm.vistaPron) { vm.vistaPron = it }
        if (vm.vistaPron == 0) Predecir(vm) else Torneos(vm)
    }
}

/** Lo propio: marcadores, aciertos y equipos. Desde aquí se llega a los ajustes. */
@Composable
fun Tu(vm: Modelo) {
    Column(Modifier.fillMaxSize()) {
        Cabecera("Tú", { BotonIcono(R.drawable.ic_ajustes, "Ajustes") { vm.ir(Ruta.Ajustes) } })
        val orden = if (vm.amigos != null) listOf(0, 3, 1, 2) else listOf(0, 1, 2)
        Pestanas(orden.map { listOf("Marcadores", "Aciertos", "Equipos", "Amigos")[it] }, orden.indexOf(vm.vistaTu)) { vm.vistaTu = orden[it] }
        when (vm.vistaTu) { 2 -> Equipos(vm); 3 -> PestanaAmigos(vm); else -> Juego(vm) }
    }
}

/** Los equipos favoritos, cada uno con lo próximo que juega. */
@Composable
private fun Equipos(vm: Modelo) {
    val e = LocalEstado.current; val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle(); val hoy = java.time.LocalDate.now().toEpochDay()
    val l = remember(e, fav) { fav.sortedBy { normal(e.nombre(it)) }.map { k -> k to e.partidos.filter { !it.jugado && !it.aplazado && it.dia >= hoy && (it.local == k || it.visita == k) }.minByOrNull { it.inicio ?: (it.dia * 86400L) } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp)) {
        if (l.isEmpty()) { item { Vacio("Sin equipos", "Elige los tuyos para verlos primero en Partidos y recibir sus avisos.", accion = { Opcion("Elegir equipos", true) { vm.ir(Ruta.Elegir(2)) } }) }; return@LazyColumn }
        filas(l, { it.first }) { _, (k, p) ->
            Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Equipo(k)) }.heightIn(min = 76.dp).padding(MARGEN, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Escudo(k, 48.dp); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.nombre(k), style = T.seccion, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (p == null) "Sin partidos programados" else "${if (p.local == k) "Recibe a ${e.nombre(p.visita)}" else "Visita a ${e.nombre(p.local)}"}, ${fechaCorta(p.fechaLocal(ZONA).toEpochDay().toInt()).substringBeforeLast(' ')}" + (p.hora(ZONA)?.let { ", $it" } ?: ""), style = T.nota, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(10.dp)); Pulso(remember(e, k) { e.jugados(k).sortedBy { it.dia }.takeLast(5).map { letra(it, k) } }, alto = 24.dp)
            }
        }
        item { Column(Modifier.padding(MARGEN, 14.dp)) {
            BotonLinea("Agregar o quitar", Modifier.fillMaxWidth()) { vm.ir(Ruta.Elegir(2)) }; Spacer(Modifier.height(20.dp)); Filete()
            val puestos by vm.repo.gustos.avisos.collectAsStateWithLifecycle(); val si = puestos && AvisoPermiso.concedido(androidx.compose.ui.platform.LocalContext.current)
            Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Ajustes) }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icono(if (si) R.drawable.ic_campana_llena else R.drawable.ic_campana, null); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(if (si) "Avisos activos" else "Avisos apagados", style = T.seccion); Text(if (si) "Elige qué se avisa de estos equipos" else "Actívalos para enterarte de goles, penaltis y rojas", style = T.nota, color = C.suave) }; Icono(R.drawable.ic_derecha, null, color = C.suave)
            }
        } }
    }
}

/** Los próximos partidos sin marcador propio: primero los de los equipos favoritos y luego los de las competiciones más seguidas. */
private fun porPronosticar(e: Estado, fav: Set<String>, ya: Set<String>): List<Partido> {
    val ahora = System.currentTimeMillis() / 1000; val hoy = (ahora / 86400).toInt()
    val l = e.partidos.filter { !it.jugado && !it.aplazado && it.dia in hoy - 1..hoy + 10 && (it.inicio?.let { t -> t > ahora } ?: (it.dia > hoy)) && e.clave(it) !in ya }
    return l.sortedWith(compareBy({ if (it.local in fav || it.visita in fav) 0 else 1 }, { it.dia > hoy + 5 }, { Estado.orden(it.div) }, { it.inicio ?: Long.MAX_VALUE })).take(6).sortedBy { it.inicio ?: (it.dia * 86400L) }
}

@Composable
private fun PorPronosticar(vm: Modelo, p: Partido) {
    val e = LocalEstado.current; val r = remember(e, p) { e.predecir(p) }; val k = e.clave(p)
    val cuando = fechaCorta(p.fechaLocal(ZONA).toEpochDay().toInt()).substringBeforeLast(' ') + (p.hora(ZONA)?.let { ", $it" } ?: "")
    FilaCotejo(p.local, p.visita, null, null, r, "${e.competencia(p.div)} · $cuando") { a, b -> if (a != null && b != null) vm.repo.gustos.guardar(Pronostico(k, p.div, p.local, p.visita, p.dia, a, b, r.marcador.local, r.marcador.visita)) }
}

@Composable
fun Juego(vm: Modelo) {
    val e = LocalEstado.current; val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle(); val g by vm.repo.gustos.pronosticos.collectAsStateWithLifecycle()
    val l = remember(g, e) { g.values.map { it to e.buscar(it.clave) }.sortedByDescending { it.first.dia } }
    val listos = l.filter { it.second?.jugado == true }; val abiertos = l.filter { it.second?.jugado != true }.reversed()
    val ahora = System.currentTimeMillis() / 1000
    SeguirMarcadores(abiertos.any { (_, r) -> r?.inicio != null && ahora - r.inicio in -600..4 * 3600 })
    val yo = listos.sumOf { (p, r) -> puntos(p.gl, p.gv, r!!) }; val el = listos.sumOf { (p, r) -> puntos(p.ml, p.mv, r!!) }
    val modelo by produceState<List<Resuelto>>(emptyList(), e) { value = withContext(Dispatchers.Default) { resueltosModelo(e) } }; val propios = remember(g, e) { resueltosPropios(e, g.values) }; val delModelo = modelo
    val pendientes = remember(e, fav, g.keys) { porPronosticar(e, fav, g.keys) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        if (vm.vistaTu == 1) { aciertos(vm, delModelo, propios, e); return@LazyColumn }
        if (listos.isNotEmpty()) item(key = "marcador") { Duelo(listos.map { it.first to it.second!! }.sortedBy { it.second.inicio ?: (it.second.dia * 86400L) }, yo, el) }
        if (pendientes.isNotEmpty()) {
            item { Titulo("Próximos partidos", "Toca uno y pon tu marcador") }
            filas(pendientes, { "n" + e.clave(it) }, sangria = 0.dp) { _, p -> PorPronosticar(vm, p) }
        } else if (l.isEmpty()) item { Vacio("Sin pronósticos", "Cuando haya partidos por jugar, aquí podrás poner tu marcador y compararte con el modelo.") }
        if (abiertos.isNotEmpty()) { item { Titulo("Por definirse") }; filas(abiertos, { it.first.clave }, sangria = MARGEN) { _, (p, r) -> FilaJuego(p, r) { r?.let { vm.ir(Ruta.Partido(it.cruce(e))) } } }
            item { Text("Se cierran solos unos minutos después del final. En las ligas sin marcador en vivo pueden tardar unos días.", style = T.nota, color = C.suave, modifier = Modifier.padding(MARGEN, 10.dp)) } }
        if (listos.isNotEmpty()) { item { Titulo("Cerrados") }; filas(listos, { it.first.clave }, sangria = MARGEN) { _, (p, r) -> FilaJuego(p, r) { r?.let { vm.ir(Ruta.Partido(it.cruce(e))) } } } }
    }
}

/** La persona contra el modelo: los puntos de cada uno y cómo se fueron sumando. */
@Composable
private fun Duelo(l: List<Pair<Pronostico, Partido>>, yo: Int, el: Int) = Pizarra { Column(Modifier.padding(MARGEN, 18.dp, MARGEN, 20.dp)) {
    fun suma(f: (Pronostico) -> Pair<Int, Int>) = l.runningFold(0) { s, (p, r) -> s + f(p).let { (a, b) -> puntos(a, b, r) } }
    val a = suma { it.gl to it.gv }; val b = suma { it.ml to it.mv }; val n = l.size
    fun bien(f: (Pronostico) -> Pair<Int, Int>): Int = l.count { (p, r) -> val (x, y) = f(p); puntos(x, y, r) > 0 }
    Text(if (yo > el) "Le ganas al modelo por ${yo - el}" else if (yo < el) "El modelo te gana por ${el - yo}" else "Van empatados", style = T.titulo); Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth()) {
        for ((i, x) in listOf(Triple("Tú", yo, bien { it.gl to it.gv }), Triple("Modelo", el, bien { it.ml to it.mv })).withIndex()) Column(Modifier.weight(1f).semantics(true) { }) {
            Row(verticalAlignment = Alignment.Bottom) { Text("${x.second}", style = T.cifra(72), color = if (i == 0) C.tinta else C.suave); Text(if (x.second == 1) "punto" else "puntos", style = T.chico, color = C.suave, modifier = Modifier.padding(start = 6.dp, bottom = 14.dp)) }
            Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(16.dp, 3.dp).background(if (i == 0) C.tinta else C.suave)); Spacer(Modifier.width(7.dp)); Text(x.first, style = T.fuerte) }
            Text(if (i == 0) "Acertaste ${x.third} de $n" else "Acertó ${x.third} de $n", style = T.nota, color = C.suave)
        }
    }
    if (n > 1) {
        val t = C.tinta; val s = C.suave; val g = C.linea; val max = maxOf(a.last(), b.last(), 1)
        Canvas(Modifier.fillMaxWidth().padding(top = 18.dp).height(96.dp).semantics { contentDescription = "Puntos acumulados en $n partidos: tú ${a.last()}, modelo ${b.last()}" }) {
            val m = 4.dp.toPx(); fun punto(i: Int, v: Int) = androidx.compose.ui.geometry.Offset((size.width - 2 * m) * i / n + m, m + (size.height - 2 * m) * (1 - v.toFloat() / max))
            for (i in 0..2) drawLine(g, androidx.compose.ui.geometry.Offset(0f, m + (size.height - 2 * m) * i / 2), androidx.compose.ui.geometry.Offset(size.width, m + (size.height - 2 * m) * i / 2), 1.dp.toPx())
            for ((v, c, guion) in listOf(Triple(b, s, true), Triple(a, t, false))) {
                val k = androidx.compose.ui.graphics.Path().apply { v.forEachIndexed { i, x -> val o = punto(i, x); if (i == 0) moveTo(o.x, o.y) else { lineTo(o.x, punto(i - 1, v[i - 1]).y); lineTo(o.x, o.y) } } }
                drawPath(k, c, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx(), pathEffect = if (guion) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null)); drawCircle(c, m, punto(n, v.last()))
            }
        }
        Text("Puntos acumulados, partido a partido", style = T.nota, color = C.suave, modifier = Modifier.padding(top = 6.dp))
    }
} }

@Composable
private fun FilaJuego(p: Pronostico, r: Partido?, alTocar: () -> Unit) {
    val e = LocalEstado.current; val fin = r?.jugado == true; val vivo = enVivo(r)
    Row(Modifier.fillMaxWidth().tocar(alTocar = alTocar).padding(MARGEN, 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Escudo(p.local, 26.dp); Spacer(Modifier.width(4.dp)); Escudo(p.visita, 26.dp); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("${e.nombre(p.local)} - ${e.nombre(p.visita)}", style = T.fuerte, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (fin) "Final ${r.gl}-${r.gv}" else if (vivo != null) "${vivo.minuto}, ${vivo.local.goles}-${vivo.visita.goles}" else fechaCorta(p.dia)) + ". Tú ${p.gl}-${p.gv}, modelo ${p.ml}-${p.mv}", style = T.nota, color = C.suave)
        }
        if (fin) { val n = puntos(p.gl, p.gv, r); Text(if (n > 0) "+$n" else "0", style = T.cifra(28), color = if (n > 0) C.bien else C.suave) }
    }
}

