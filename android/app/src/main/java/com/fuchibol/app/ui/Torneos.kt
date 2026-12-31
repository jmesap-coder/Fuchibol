package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.normal
import com.fuchibol.app.juego.*
import com.fuchibol.app.motor.Prediccion
import kotlinx.coroutines.*

/** Un partido en una sola línea. Al tocarlo se abre para poner el marcador. [poner] con nulos lo quita. */
@Composable
fun FilaCotejo(local: String, visita: String, gl: Int?, gv: Int?, r: Prediccion?, nota: String? = null, tuyo: Boolean = false, poner: ((Int?, Int?) -> Unit)? = null) {
    val e = LocalEstado.current; var abierto by remember(local, visita, gl, gv) { mutableStateOf(false) }; val q = r?.let { pct3(it.p) }
    Column(Modifier.fillMaxWidth().background(C.hoja)) {
        Row(Modifier.fillMaxWidth().then(if (poner != null) Modifier.clickable(role = Role.Button, onClickLabel = "Poner tu marcador") { abierto = !abierto } else Modifier).padding(12.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(e.nombre(local), style = if (gl != null && gl > gv!!) T.fuerte else T.medio, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Escudo(local, 24.dp)
            Column(Modifier.width(78.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (gl != null) { Text("$gl - $gv", style = T.cifra(17), color = if (tuyo) C.local else C.tinta); if (tuyo) Text("Tuyo", style = T.chico, color = C.local) }
                else if (q != null) { Text("${q[0]}  ${q[1]}  ${q[2]}", style = T.chico, color = C.suave, modifier = Modifier.semantics { contentDescription = describir(e, local, visita, r.p) }); Spacer(Modifier.height(4.dp)); BarraTres(r.p, 3.dp, Modifier.padding(horizontal = 8.dp)) }
            }
            Escudo(visita, 24.dp); Spacer(Modifier.width(8.dp)); Text(e.nombre(visita), style = if (gl != null && gv!! > gl) T.fuerte else T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        if (nota != null) Text(nota, style = T.chico, color = C.suave, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp))
        if (abierto && poner != null) {
            var a by remember { mutableIntStateOf(gl ?: r?.marcador?.local ?: 1) }; var b by remember { mutableIntStateOf(gv ?: r?.marcador?.visita ?: 0) }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) { Pasos(e.nombre(local), a) { a = it }; Text("-", style = T.cifra(24, FontWeight.Normal), color = C.suave); Pasos(e.nombre(visita), b) { b = it } }
            Row(Modifier.padding(16.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { if (tuyo) BotonLinea("Quitar", Modifier.weight(1f)) { poner(null, null) }; Boton("Guardar $a-$b", Modifier.weight(1f)) { poner(a, b) } }
        }
        Linea()
    }
}

private class Paso(val nombre: String, val cotejos: List<Cotejo>, val ronda: RondaSim?, val turno: Boolean)

private fun pasos(s: Simulacion): List<Paso> {
    val out = ArrayList<Paso>()
    for ((i, t) in s.tablas.withIndex()) for ((k, f) in t.fechas.withIndex()) out += Paso((if (s.tablas.size > 1) "${t.nombre}, fecha " else "Fecha ") + "${t.desde + k + 1}", f, null, s.enTabla && s.campeon == null && i == s.tablas.lastIndex && k == t.porJugar)
    for (r in s.rondas) out += Paso(r.nombre, emptyList(), r, r === s.rondas.last() && r.porJugar)
    return out
}

@Composable
fun Torneos(vm: Modelo) {
    val e = LocalEstado.current; val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle(); val cod = vm.torneoSim; val propio = cod == PROPIO
    val dato by produceState<Simulable?>(null, e, cod) { value = null; value = withContext(Dispatchers.Default) { vm.torneador(e).lista.firstOrNull { it.codigo == cod } } }
    var solo by remember { mutableStateOf(false) }; var vista by remember(cod) { mutableStateOf("") }; var vez by remember { mutableIntStateOf(0) }
    LaunchedEffect(cod, vm.propioSel) { if (propio && (vm.propios.isEmpty() || e.esSeleccion(vm.propios[0]) != vm.propioSel)) vm.propios = sugeridos(e, vm.propioSel, 16) }
    LaunchedEffect(e, cod, vm.simHoy, vm.propios, vez) {
        solo = false; if (vm.sim != null) return@LaunchedEffect
        val f = withContext(Dispatchers.Default) { vm.torneador(e).let { t -> t.formato(cod, vm.simHoy, vm.propios) ?: t.formato(cod, !vm.simHoy, vm.propios)?.also { vm.simHoy = !vm.simHoy } } } ?: return@LaunchedEffect
        vm.poner(Simulacion(f))
    }
    // jugar todo de corrido, dejando ver cómo se mueve el torneo
    LaunchedEffect(solo) { while (solo) { val s = vm.sim ?: break; if (s.campeon != null) break; vm.poner(withContext(Dispatchers.Default) { s.avanzar() }); delay(if (s.enTabla) 260 else 700) }; solo = false }
    val s = vm.sim; val lista = rememberLazyListState()
    LaunchedEffect(s?.campeon) { if (s?.campeon != null) lista.animateScrollToItem(0) }
    val chances by produceState<List<Pair<String, Double>>?>(null, s) {
        value = null; if (s == null || solo) return@produceState
        value = withContext(Dispatchers.Default) { s.favoritos(600) { isActive } }.also { if (!s.empezada && s.campeon == null) vm.previa = it.toMap() }
    }
    val opciones = if (s == null) emptyList() else listOfNotNull("Equipos".takeIf { propio && !s.empezada }, "Partidos", "Tabla".takeIf { s.tablas.isNotEmpty() }, "Cuadro".takeIf { s.rondas.isNotEmpty() }, "Favoritos")
    val v = vista.takeIf { it in opciones } ?: opciones.firstOrNull().orEmpty()
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), lista, contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "sel") {
                Column(Modifier.padding(16.dp, 14.dp, 16.dp, 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val f = RoundedCornerShape(8.dp); val nombre = s?.formato?.nombre ?: dato?.nombre ?: "Cargando…"
                    Row(Modifier.fillMaxWidth().clip(f).background(C.hoja).border(1.dp, C.linea, f).tocar { vm.ir(Ruta.ElegirTorneo) }.semantics(true) { contentDescription = "$nombre. Cambiar de torneo" }.heightIn(min = 54.dp).padding(12.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Emblema(dato?.bandera, 26.dp); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(nombre, style = T.fuerte, maxLines = 1, overflow = TextOverflow.Ellipsis); dato?.let { Text(it.lugar, style = T.chico, color = C.suave) } }
                        Text("Cambiar", style = T.cifra(14), color = C.local)
                    }
                    if (dato?.let { it.hoy && it.cero } == true) Segmentos(listOf("Desde hoy", "Desde cero"), if (vm.simHoy) 0 else 1) { vm.abrirTorneo(cod, it == 0) }
                }
            }
            if (s == null) { item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = C.local) } }; return@LazyColumn }
            s.campeon?.let { g -> item(key = "campeon") { Campeon(vm, g) } }
            item(key = "vistas") { Pestanas(opciones, opciones.indexOf(v)) { vista = opciones[it] } }
            when (v) {
                "Equipos" -> equipos(vm)
                "Partidos" -> { val ps = pasos(s); item(key = "partidos") { Fechas(vm, s, ps) } }
                "Tabla" -> item(key = "tabla") { TablaSim(vm, s, fav) }
                "Cuadro" -> item(key = "cuadro") { Cuadro(s) }
                else -> favoritos(vm, s, chances)
            }
            s.formato.nota?.let { item(key = "nota") { Nota(it) } }
        }
        if (s != null) Column(Modifier.background(C.hoja)) {
            Linea()
            Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    s.campeon != null -> Boton("Simular de nuevo", Modifier.fillMaxWidth()) { vm.sim = null; vez++ }
                    solo -> { BotonLinea("Pausar", Modifier.weight(1f)) { solo = false }; Boton("Ir al final", Modifier.weight(1f)) { solo = false; vm.sim?.let { vm.poner(it.terminar()) } } }
                    else -> { BotonLinea("Jugar todo", Modifier.weight(1f)) { solo = true; if (v == "Equipos" || v == "Favoritos") vista = if (s.enTabla) "Tabla" else "Cuadro" }; Boton("Jugar ${s.turno}", Modifier.weight(1.5f)) { if (v == "Equipos") vista = "Partidos"; vm.poner(s.avanzar()) } }
                }
            }
        }
    }
}

/** Los más fuertes según el modelo; de clubes, a lo sumo dos por país para que haya variedad. Quedan sembrados. */
fun sugeridos(e: Estado, sel: Boolean, n: Int): List<String> {
    val l = if (sel) e.selecciones.equipos.values.filter { it.fifa && e.selecciones.ultima - it.ultimo < 500 }.sortedByDescending { it.elo }.map { it.clave }
        else e.ligas.values.filter { it.nivel == 1 && it.ultima != null }.flatMap { e.plantel(it.codigo) }.distinct().groupBy { it.substringBefore('|') }.values.flatMap { x -> x.sortedByDescending { e.copas.fuerza(it) }.take(2) }.sortedByDescending { e.copas.fuerza(it) }
    return l.take(n).let { x -> sembrado(n).map { x[it] } }
}

@Composable
private fun Campeon(vm: Modelo, g: String) {
    val e = LocalEstado.current; val veces = vm.palmares[vm.torneoSim].orEmpty().count { it == g }
    Column(Modifier.fillMaxWidth().cancha(true).padding(20.dp).semantics(true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Campeón", style = T.chico, color = C.cal.copy(alpha = .75f)); Spacer(Modifier.height(8.dp)); Escudo(g, 60.dp); Spacer(Modifier.height(8.dp)); Text(e.nombre(g), style = T.titulo, color = C.cal, textAlign = TextAlign.Center)
        val x = listOfNotNull(vm.previa[g]?.let { "Tenía ${pct(it)} de probabilidad al empezar." } ?: if (vm.previa.isNotEmpty()) "Tenía menos de 1% de probabilidad al empezar." else null, if (veces > 1) "Ya ganó $veces de tus simulaciones." else null)
        if (x.isNotEmpty()) Text(x.joinToString(" "), style = T.nota, color = C.cal.copy(alpha = .85f), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Fechas(vm: Modelo, s: Simulacion, ps: List<Paso>) {
    // después de jugar se queda en lo que se acaba de jugar; con las flechas se llega a lo que sigue
    val turno = ps.indexOfFirst { it.turno }; val base = if (turno < 0) ps.lastIndex else if (turno > 0 && s.empezada && ps[turno - 1].let { p -> p.cotejos.any { it.origen != Origen.REAL } || p.ronda != null } && ps[turno].cotejos.none { it.origen == Origen.TUYO } && ps[turno].ronda?.llaves.orEmpty().none { l -> l.partidos.any { it.origen == Origen.TUYO } }) turno - 1 else turno
    var i by remember(base, ps.size) { mutableIntStateOf(base) }; val p = ps[i.coerceIn(ps.indices)]
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ i-- }, enabled = i > 0) { Icono(R.drawable.ic_izquierda, "Anterior", color = if (i > 0) C.tinta else C.linea) }
            Text(p.nombre, style = T.seccion, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).semantics { heading() })
            IconButton({ i++ }, enabled = i < ps.lastIndex) { Icono(R.drawable.ic_derecha, "Siguiente", color = if (i < ps.lastIndex) C.tinta else C.linea) }
        }
        if (p.turno) Text("Toca un partido para poner tu marcador. Los demás los juega el modelo.", style = T.nota, color = C.suave, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 10.dp))
        @Composable fun fila(c: Cotejo, nota: String? = null, abierto: Boolean = p.turno) = key(c.local, c.visita) { FilaCotejo(c.local, c.visita, c.gl, c.gv, if (c.jugado) null else remember(s.formato, c) { s.formato.predecir(c) }, nota, c.origen == Origen.TUYO, if (abierto && c.origen != Origen.REAL) { a, b -> vm.poner(s.fijar(c, a, b)) } else null) }
        for (c in p.cotejos) fila(c)
        for (l in p.ronda?.llaves.orEmpty()) for ((k, c) in l.partidos.withIndex()) fila(c, if (k == l.partidos.lastIndex) pie(LocalEstado.current, l) else null, p.turno && l.pasa == null)
    }
}

private fun pie(e: Estado, l: LlaveSim): String? = when {
    l.b == null -> null
    l.pasa != null && l.partidos.size > 1 -> "Global ${l.goles(l.a)}-${l.goles(l.b)}. Pasa ${e.nombre(l.pasa)}" + if (l.penales) " por penales." else "."
    l.penales && l.pasa != null -> "Gana ${e.nombre(l.pasa)} por penales."
    l.partidos.size > 1 -> "Ida y vuelta."
    else -> null
}

@Composable
private fun TablaSim(vm: Modelo, s: Simulacion, fav: Set<String>) {
    var k by remember(s.tablas.size) { mutableIntStateOf(s.tablas.lastIndex) }; val t = s.tablas[k]; val filas = remember(s, k) { t.tablas(s.formato.orden) }
    val z = if (k > 0) null else Puestos.copa(s.formato.codigo) ?: if (s.formato.codigo == "ARG") null else Puestos.liga(s.formato.codigo)
    Column {
        if (s.tablas.size > 1) Segmentos(s.tablas.map { it.nombre }, k, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)) { k = it }
        for ((g, fs) in t.grupos.zip(filas)) {
            if (g.nombre.isNotEmpty()) Text(g.nombre.replace("Group", "Grupo"), style = T.seccion, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 2.dp).semantics { heading() })
            FilaTabla("", null, listOf("PJ", "G", "E", "P", "DG", "Pts"), titulo = true)
            fs.forEachIndexed { i, f -> key(f.clave) { FilaTabla("${i + 1}", f.clave, listOf("${f.pj}", "${f.g}", "${f.e}", "${f.p}", if (f.dif > 0) "+${f.dif}" else "${f.dif}", "${f.pts}"), f.clave in fav, tramo = z?.de(i + 1)) { vm.ir(Ruta.Equipo(f.clave)) } } }
        }
        if (z != null) Leyenda(z)
    }
}

/** El cuadro completo, con las rondas que faltan en blanco. Se desliza hacia los lados. */
@Composable
private fun Cuadro(s: Simulacion) {
    val e = LocalEstado.current; val n = s.rondas.first().llaves.size; val alto = 66.dp
    // el repechaje no forma parte del árbol: de ahí salen rivales para los que ya estaban en octavos
    val previa = s.rondas.size > 1 && s.rondas[1].llaves.size == n || s.rondas.size == 1 && s.rondas[0].nombre == "Repechaje"; val arbol = if (previa) s.rondas.drop(1) else s.rondas
    val base = arbol.firstOrNull()?.llaves?.size ?: n; val columnas = generateSequence(base) { if (it > 1) (it + 1) / 2 else null }.toList(); val cor = rememberScrollState()
    LaunchedEffect(s.rondas.size) { cor.animateScrollTo(cor.maxValue * (arbol.size - 1).coerceAtLeast(0) / columnas.size.coerceAtLeast(1)) }
    Column(Modifier.padding(top = 12.dp)) {
        if (previa) { Titulo(s.rondas[0].nombre); for (l in s.rondas[0].llaves) Box(Modifier.padding(16.dp, 4.dp)) { Caja(e, l, Modifier.fillMaxWidth()) } }
        Row(Modifier.horizontalScroll(cor).padding(horizontal = 16.dp, vertical = 8.dp)) {
            columnas.forEachIndexed { c, m ->
                val r = arbol.getOrNull(c); val linea = C.linea
                Column(Modifier.width(178.dp)) {
                    Text(r?.nombre ?: Formato.nombreRonda(m), style = T.chico, color = C.suave, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
                    for (i in 0 until m) Box(Modifier.width(178.dp).height(alto * base / m).drawBehind {
                        val g = 1.dp.toPx(); val y = size.height / 2; val x = 162.dp.toPx()
                        if (c < columnas.lastIndex) { drawLine(linea, Offset(x, y), Offset(x + 8.dp.toPx(), y), g); drawLine(linea, Offset(x + 8.dp.toPx(), y), Offset(x + 8.dp.toPx(), if (i % 2 == 0) size.height else 0f), g); if (i % 2 == 0) drawLine(linea, Offset(x + 8.dp.toPx(), size.height), Offset(size.width, size.height), g) }
                    }, Alignment.CenterStart) { Caja(e, r?.llaves?.getOrNull(i), Modifier.width(162.dp)) }
                }
            }
        }
    }
}

@Composable
private fun Caja(e: Estado, l: LlaveSim?, m: Modifier) {
    val f = RoundedCornerShape(6.dp)
    Column(m.clip(f).background(C.hoja).border(1.dp, C.linea, f).padding(horizontal = 8.dp, vertical = 5.dp)) {
        for (t in listOf(l?.a, l?.b)) Row(Modifier.fillMaxWidth().height(23.dp).semantics(true) { }, verticalAlignment = Alignment.CenterVertically) {
            if (t == null) { Text(if (l != null) "Pasa sin jugar" else "Por definir", style = T.chico, color = C.suave); return@Row }
            Escudo(t, 18.dp); Spacer(Modifier.width(6.dp)); val fuera = l!!.pasa != null && l.pasa != t
            Text(e.nombre(t), style = T.cifra(13, if (l.pasa == t) FontWeight.SemiBold else FontWeight.Normal), color = if (fuera) C.suave else C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (l.partidos.any { it.jugado }) Text("${l.goles(t)}" + if (l.penales && l.pasa == t) " (p)" else "", style = T.cifra(13), color = if (fuera) C.suave else C.tinta)
        }
    }
}

private fun LazyListScope.favoritos(vm: Modelo, s: Simulacion, l: List<Pair<String, Double>>?) {
    if (s.campeon == null) {
        item(key = "fav") { Titulo(if (s.empezada) "Probabilidad de ser campeón, ahora" else "Probabilidad de ser campeón", "Cambia con cada fecha que juegas y con los marcadores que pones.") }
        if (l == null) item(key = "carga") { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = C.local) } }
        else items(l.take(16), key = { "f" + it.first }) { (k, p) -> FilaChance(vm, k, p, pct(p)) }
    }
    val g = vm.palmares[s.formato.codigo].orEmpty(); if (g.isEmpty()) return
    item(key = "pal") { Titulo("Tus campeones", if (g.size == 1) "En la simulación que llevas" else "En las ${g.size} simulaciones que llevas") }
    items(g.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }, key = { "g" + it.first }) { (k, n) -> FilaChance(vm, k, n.toDouble() / g.size, "$n") }
}

@Composable
private fun FilaChance(vm: Modelo, k: String, p: Double, t: String) {
    val e = LocalEstado.current
    Row(Modifier.fillMaxWidth().background(C.hoja).tocar { vm.ir(Ruta.Equipo(k)) }.padding(16.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Escudo(k, 26.dp); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(e.nombre(k), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.height(5.dp)); Medidor(p) }
        Text(t, style = T.cifra(16), textAlign = TextAlign.End, modifier = Modifier.width(58.dp))
    }
    Linea()
}

private fun LazyListScope.equipos(vm: Modelo) {
    item(key = "armar") {
        Column(Modifier.padding(16.dp, 14.dp, 16.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val e = LocalEstado.current; val tam = listOf(4, 8, 16)
            Segmentos(listOf("Clubes", "Selecciones"), if (vm.propioSel) 1 else 0) { vm.propioSel = it == 1; vm.propios = sugeridos(e, it == 1, vm.propios.size.coerceAtLeast(4)); vm.sim = null }
            Segmentos(tam.map { "$it equipos" }, tam.indexOf(vm.propios.size)) { vm.propios = sugeridos(e, vm.propioSel, tam[it]); vm.sim = null }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Toca un equipo para cambiarlo.", style = T.nota, color = C.suave, modifier = Modifier.weight(1f)); TextButton({ vm.propios = vm.propios.shuffled(); vm.sim = null }) { Text("Sortear cruces", style = T.cifra(14), color = C.local) } }
        }
    }
    items(vm.propios.chunked(2).withIndex().toList(), key = { "x${it.index}" }) { (i, par) ->
        val e = LocalEstado.current
        Row(Modifier.fillMaxWidth().background(C.hoja), verticalAlignment = Alignment.CenterVertically) {
            for ((j, k) in par.withIndex()) Row(Modifier.weight(1f).tocar { vm.ir(Ruta.Elegir(100 + 2 * i + j)) }.heightIn(min = 52.dp).padding(horizontal = 12.dp), if (j == 0) Arrangement.End else Arrangement.Start, Alignment.CenterVertically) {
                val n: @Composable RowScope.() -> Unit = { Text(e.nombre(k), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false)) }
                if (j == 0) { n(); Spacer(Modifier.width(8.dp)); Escudo(k, 26.dp) } else { Escudo(k, 26.dp); Spacer(Modifier.width(8.dp)); n() }
            }
        }
        Linea()
    }
}

@Composable
fun ElegirTorneo(vm: Modelo) {
    val e = LocalEstado.current; var q by remember { mutableStateOf("") }
    val l by produceState<List<Simulable>?>(null, e) { value = withContext(Dispatchers.Default) { vm.torneador(e).lista } }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().cancha().statusBarsPadding()) { BarraArriba("Elegir torneo", vm::volver); CampoBuscar(q, "Liga, copa o país") { q = it } }
        val x = l
        if (x == null) Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = C.local) }
        else LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            val n = normal(q.trim()); val f = x.filter { n.isEmpty() || n in normal(it.nombre + " " + it.lugar) }
            if (f.isEmpty()) item { Vacio("Sin resultados", "Prueba con otro nombre.") }
            items(f, key = { it.codigo }) { t ->
                Row(Modifier.fillMaxWidth().background(C.hoja).tocar { vm.abrirTorneo(t.codigo, t.hoy); vm.volver() }.heightIn(min = 58.dp).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Emblema(t.bandera, 26.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text(t.nombre, style = if (t.codigo == vm.torneoSim) T.fuerte else T.medio, color = if (t.codigo == vm.torneoSim) C.local else C.tinta); Text(t.lugar, style = T.chico, color = C.suave) }
                    if (t.hoy) Text("En curso", style = T.chico, color = C.local)
                }
                Linea()
            }
        }
    }
}
