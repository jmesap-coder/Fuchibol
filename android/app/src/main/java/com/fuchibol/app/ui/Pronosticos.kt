package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Todo lo de pronosticar en un solo lugar: un partido, un torneo entero, los marcadores propios y qué tanto se acierta. */
@Composable
fun Pronosticos(vm: Modelo) {
    Column(Modifier.fillMaxSize()) {
        Cabecera("Pronósticos", vm)
        Pestanas(listOf("Partido", "Torneo", "Marcadores", "Aciertos"), vm.vistaPron) { vm.vistaPron = it }
        when (vm.vistaPron) { 0 -> Predecir(vm); 1 -> Torneos(vm); else -> Juego(vm) }
    }
}

@Composable
internal fun Titulo(t: String, extra: String? = null) = Column(Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp)) { Text(t, style = T.seccion, modifier = Modifier.semantics { heading() }); if (extra != null) Text(extra, style = T.nota, color = C.suave) }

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
        if (vm.vistaPron == 3) { aciertos(vm, delModelo, propios, e); return@LazyColumn }
        if (listos.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().cancha()) {
                Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 18.dp), Arrangement.Center, Alignment.CenterVertically) {
                    Text("Tú", style = T.cifra(16), color = C.cal, textAlign = TextAlign.End, modifier = Modifier.weight(1f)); Spacer(Modifier.width(14.dp)); Tablero("$yo", "$el", 40); Spacer(Modifier.width(14.dp)); Text("Modelo", style = T.cifra(16), color = C.cal, modifier = Modifier.weight(1f))
                }
            }
        }
        if (pendientes.isNotEmpty()) {
            item { Titulo("Próximos partidos", "Toca uno y pon tu marcador") }
            items(pendientes, key = { "n" + e.clave(it) }) { p -> PorPronosticar(vm, p) }
        } else if (l.isEmpty()) item { Vacio("Sin pronósticos", "Cuando haya partidos por jugar, aquí podrás poner tu marcador y compararte con el modelo.") }
        if (abiertos.isNotEmpty()) { item { Titulo("Por definirse") }; items(abiertos, key = { it.first.clave }) { (p, r) -> FilaJuego(p, r) { r?.let { vm.ir(Ruta.Partido(it.cruce(e))) } } }
            item { Text("Se cierran solos unos minutos después del final. En las ligas sin marcador en vivo pueden tardar unos días.", style = T.nota, color = C.suave, modifier = Modifier.padding(16.dp, 8.dp)) } }
        if (listos.isNotEmpty()) { item { Titulo("Cerrados") }; items(listos, key = { it.first.clave }) { (p, r) -> FilaJuego(p, r) { r?.let { vm.ir(Ruta.Partido(it.cruce(e))) } } } }
    }
}

@Composable
private fun FilaJuego(p: Pronostico, r: Partido?, alTocar: () -> Unit) {
    val e = LocalEstado.current; val fin = r?.jugado == true; val vivo = enVivo(r)
    Row(Modifier.fillMaxWidth().background(C.hoja).tocar(alTocar = alTocar).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Escudo(p.local, 26.dp); Spacer(Modifier.width(4.dp)); Escudo(p.visita, 26.dp); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("${e.nombre(p.local)} - ${e.nombre(p.visita)}", style = T.fuerte, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (fin) "Final ${r.gl}-${r.gv}" else if (vivo != null) "${vivo.minuto}, ${vivo.local.goles}-${vivo.visita.goles}" else fechaCorta(p.dia)) + ". Tú ${p.gl}-${p.gv}, modelo ${p.ml}-${p.mv}", style = T.nota, color = C.suave)
        }
        if (fin) { val n = puntos(p.gl, p.gv, r); Text(if (n > 0) "+$n" else "0", style = T.cifra(20), color = if (n > 0) C.bien else C.suave) }
    }
    Linea()
}

