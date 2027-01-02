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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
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
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().then(if (poner != null) Modifier.clickable(role = Role.Button, onClickLabel = "Poner tu marcador") { abierto = !abierto } else Modifier).padding(12.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), Alignment.CenterEnd) { Nombre(e.nombre(local), if (gl != null && gl > gv!!) T.fuerte else T.medio, C.tinta, lineas = 1, minimo = 12, centro = false) }; Spacer(Modifier.width(8.dp)); Escudo(local, 24.dp)
            Column(Modifier.width(78.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (gl != null) { Text("$gl-$gv", style = T.cifra(24)); if (tuyo) Text("Tuyo", style = T.chico.copy(fontSize = 11.sp), color = C.sobreAcento, modifier = Modifier.background(C.acento).padding(5.dp, 1.dp)) }
                else if (q != null) { Text("${q[0]}  ${q[1]}  ${q[2]}", style = T.chico, color = C.suave, modifier = Modifier.semantics { contentDescription = describir(e, local, visita, r.p) }); Spacer(Modifier.height(3.dp)); ConColores(local, visita) { BarraTres(r.p, 7.dp, Modifier.padding(horizontal = 6.dp)) } }
            }
            Escudo(visita, 24.dp); Spacer(Modifier.width(8.dp)); Nombre(e.nombre(visita), if (gl != null && gv!! > gl) T.fuerte else T.medio, C.tinta, Modifier.weight(1f), lineas = 1, minimo = 12, centro = false)
        }
        if (nota != null) Text(nota, style = T.chico, color = C.suave, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp))
        if (abierto && poner != null) {
            var a by remember { mutableIntStateOf(gl ?: r?.marcador?.local ?: 1) }; var b by remember { mutableIntStateOf(gv ?: r?.marcador?.visita ?: 0) }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) { Pasos(e.nombre(local), a) { a = it }; Pasos(e.nombre(visita), b) { b = it } }
            Row(Modifier.padding(16.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { if (tuyo) BotonLinea("Quitar", Modifier.weight(1f)) { poner(null, null) }; Boton("Guardar $a-$b", Modifier.weight(1f)) { poner(a, b) } }
        }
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
    val dato by produceState<Simulable?>(null, e, cod) { value = null; value = withContext(Dispatchers.Default) { vm.torneador(e).uno(cod) } }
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
    val chances by produceState<List<Porvenir>?>(null, s, solo) {
        value = null; if (s == null || solo) return@produceState
        value = withContext(Dispatchers.Default) { s.panorama(600) { isActive } }.also { l -> if (!s.empezada && s.campeon == null) vm.previa = l.filter { it.campeon > 0 }.associate { it.clave to it.campeon } }
    }
    val opciones = if (s == null) emptyList() else listOfNotNull("Equipos".takeIf { propio && !s.empezada }, "Partidos", "Tabla".takeIf { s.tablas.isNotEmpty() }, "Cuadro".takeIf { s.rondas.isNotEmpty() }, "Favoritos")
    val v = vista.takeIf { it in opciones } ?: opciones.firstOrNull().orEmpty()
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), lista, contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "sel") {
                Column(Modifier.padding(top = 8.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val nombre = s?.formato?.nombre ?: dato?.nombre ?: "Cargando…"
                    Selector(nombre, dato?.lugar, dato?.bandera, "$nombre. Cambiar de torneo") { vm.ir(Ruta.ElegirTorneo) }
                    if (dato?.let { it.hoy && it.cero } == true) Segmentos(listOf("Desde hoy", "Desde cero"), if (vm.simHoy) 0 else 1, Modifier.padding(horizontal = MARGEN)) { vm.abrirTorneo(cod, it == 0) }
                }
            }
            if (s == null) { item { Esqueleto(8, dice = "Armando el torneo") }; return@LazyColumn }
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
    // el único momento en que la app se viste entera del color de un equipo
    ConColores(g, g) {
        val f = C.local; val t = sobre(f)
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().background(f).padding(20.dp, 26.dp).semantics(true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(104.dp).background(Color.White, CircleShape), Alignment.Center) { Escudo(g, 72.dp) }; Spacer(Modifier.height(14.dp))
            Text("Campeón", style = T.fuerte, color = t.copy(alpha = .85f)); Text(e.nombre(g), style = T.cifra(44), color = t, textAlign = TextAlign.Center)
            val x = listOfNotNull(vm.previa[g]?.let { "Tenía ${pct(it)} de probabilidad al empezar." } ?: if (vm.previa.isNotEmpty()) "Tenía menos de 1% de probabilidad al empezar." else null, if (veces > 1) "Ya ganó $veces de tus simulaciones." else null)
            if (x.isNotEmpty()) Text(x.joinToString(" "), style = T.nota, color = t.copy(alpha = .9f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun Fechas(vm: Modelo, s: Simulacion, ps: List<Paso>) {
    // después de jugar se queda en lo que se acaba de jugar; con las flechas se llega a lo que sigue
    val turno = ps.indexOfFirst { it.turno }; val base = if (turno < 0) ps.lastIndex else if (turno > 0 && s.empezada && ps[turno - 1].let { p -> p.cotejos.any { it.origen != Origen.REAL } || p.ronda != null } && ps[turno].cotejos.none { it.origen == Origen.TUYO } && ps[turno].ronda?.llaves.orEmpty().none { l -> l.partidos.any { it.origen == Origen.TUYO } }) turno - 1 else turno
    var i by remember(base, ps.size) { mutableIntStateOf(base) }; val p = ps[i.coerceIn(ps.indices)]
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ i-- }, enabled = i > 0) { Icono(R.drawable.ic_izquierda, "Anterior", color = if (i > 0) C.tinta else C.suave.copy(alpha = .35f)) }
            Text(p.nombre, style = T.seccion, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).semantics { heading() })
            IconButton({ i++ }, enabled = i < ps.lastIndex) { Icono(R.drawable.ic_derecha, "Siguiente", color = if (i < ps.lastIndex) C.tinta else C.suave.copy(alpha = .35f)) }
        }
        if (p.turno) Text("Toca un partido para poner tu marcador. Los demás los juega el modelo.", style = T.nota, color = C.suave, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 10.dp))
        @Composable fun fila(c: Cotejo, nota: String? = null, abierto: Boolean = p.turno) = key(c.local, c.visita) { FilaCotejo(c.local, c.visita, c.gl, c.gv, if (c.jugado) null else remember(s.formato, c) { s.formato.predecir(c) }, nota, c.origen == Origen.TUYO, if (abierto && c.origen != Origen.REAL) { a, b -> vm.poner(s.fijar(c, a, b)) } else null) }
        Tarjeta {
            p.cotejos.forEachIndexed { n, c -> if (n > 0) Linea(); fila(c) }
            var n = 0
            for (l in p.ronda?.llaves.orEmpty()) for ((k, c) in l.partidos.withIndex()) { if (n++ > 0) Linea(); fila(c, if (k == l.partidos.lastIndex) pie(LocalEstado.current, l) else null, p.turno && l.pasa == null) }
        }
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
    val movio = remember(s, k) { s.movimientos(k) }; val e = LocalEstado.current
    val forma = remember(e, s, k) { val reales = if (k > 0) emptyList() else e.jugadosClubes.filter { it.comp == s.formato.codigo && it.local in t.base && it.visita in t.base }.sortedBy { it.dia }.takeLast(300).mapIndexed { i, j -> com.fuchibol.app.datos.Jugado("", i - 1000, j.local, j.visita, j.gl, j.gv, 0, 0) }; formas(reales + t.fechas.flatMapIndexed { i, f -> f.filter { it.jugado }.map { com.fuchibol.app.datos.Jugado("", i, it.local, it.visita, it.gl!!, it.gv!!, 0, 0) } }) }
    Column {
        if (s.tablas.size > 1) Segmentos(s.tablas.map { it.nombre }, k, Modifier.padding(MARGEN, 12.dp, MARGEN, 0.dp)) { k = it }
        for ((g, fs) in t.grupos.zip(filas)) {
            CabezaTabla(g.nombre.replace("Group", "Grupo"), vm)
            fs.forEachIndexed { i, f -> key(f.clave) { if (i > 0) Linea(Modifier.padding(start = 46.dp)); FilaPuesto(i + 1, f, vm.tablaCompleta, forma[f.clave].orEmpty(), f.clave in fav, z?.de(i + 1), movio[f.clave]) { vm.ir(Ruta.Equipo(f.clave)) } } }
        }
        if (movio.values.any { it != 0 }) Nota("Las flechas son los puestos que cada uno ganó o perdió con la última fecha.")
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
        if (previa) { Titulo(s.rondas[0].nombre); for (l in s.rondas[0].llaves) Box(Modifier.padding(MARGEN, 3.dp)) { Caja(e, l, Modifier.fillMaxWidth()) } }
        Row(Modifier.horizontalScroll(cor).padding(horizontal = 16.dp, vertical = 8.dp)) {
            columnas.forEachIndexed { c, m ->
                val r = arbol.getOrNull(c); val linea = C.suave.copy(alpha = .35f)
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
    Column(m.background(C.hueco).padding(horizontal = 8.dp, vertical = 5.dp)) {
        for (t in listOf(l?.a, l?.b)) Row(Modifier.fillMaxWidth().height(23.dp).semantics(true) { }, verticalAlignment = Alignment.CenterVertically) {
            if (t == null) { Text(if (l != null) "Pasa sin jugar" else "Por definir", style = T.chico, color = C.suave); return@Row }
            Escudo(t, 18.dp); Spacer(Modifier.width(6.dp)); val fuera = l!!.pasa != null && l.pasa != t
            Text(e.nombre(t), style = T.cifra(13, if (l.pasa == t) FontWeight.SemiBold else FontWeight.Normal), color = if (fuera) C.suave else C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (l.partidos.any { it.jugado }) Text("${l.goles(t)}" + if (l.penales && l.pasa == t) " (p)" else "", style = T.cifra(18), color = if (fuera) C.suave else C.tinta)
        }
    }
}

private fun LazyListScope.favoritos(vm: Modelo, s: Simulacion, l: List<Porvenir>?) {
    if (s.campeon == null) {
        if (l == null) item(key = "carga") { Esqueleto(8, dice = "Simulando lo que falta") }
        else {
            val meta = s.meta
            item(key = "fav") { TituloRepartido(l.map { it.clave to it.campeon }, "es campeón", "Se jugó 600 veces lo que falta. Cambia con cada fecha y con los marcadores que pones.") { vm.ir(Ruta.Equipo(it)) } }
            item(key = "cab") { Column(Modifier.padding(top = 26.dp)) { Filete(Modifier.padding(horizontal = MARGEN)); FilaTabla("", null, listOfNotNull("", "Campeón", meta), titulo = true, ancho = 66.dp); Linea() } }
            filas(l.take(24), { "f" + it.clave }) { i, x -> FilaTabla("${i + 1}", x.clave, listOfNotNull("", raya(x.campeon), x.avanza?.let(::raya)), ancho = 66.dp, partes = listOf(null, x.campeon, x.avanza)) { vm.ir(Ruta.Equipo(x.clave)) } }
        }
    }
    val g = vm.palmares[s.formato.codigo].orEmpty(); if (g.isEmpty()) return
    item(key = "pal") { Titulo("Tus campeones", if (g.size == 1) "En la simulación que llevas" else "En las ${g.size} simulaciones que llevas") }
    filas(g.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }, { "g" + it.first }) { _, (k, n) -> FilaChance(vm, k, n.toDouble() / g.size, "$n") }
}

@Composable
private fun FilaChance(vm: Modelo, k: String, p: Double, t: String) {
    val e = LocalEstado.current
    Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Equipo(k)) }.padding(MARGEN, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Escudo(k, 26.dp); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(e.nombre(k), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.height(5.dp)); ConColores(k, k) { Medidor(p, color = C.local) } }
        Text(t, style = T.cifra(22), textAlign = TextAlign.End, modifier = Modifier.width(58.dp))
    }
}

private fun LazyListScope.equipos(vm: Modelo) {
    item(key = "armar") {
        Column(Modifier.padding(MARGEN, 14.dp, MARGEN, 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val e = LocalEstado.current; val tam = listOf(4, 8, 16)
            Segmentos(listOf("Clubes", "Selecciones"), if (vm.propioSel) 1 else 0) { vm.propioSel = it == 1; vm.propios = sugeridos(e, it == 1, vm.propios.size.coerceAtLeast(4)); vm.sim = null }
            Segmentos(tam.map { "$it equipos" }, tam.indexOf(vm.propios.size)) { vm.propios = sugeridos(e, vm.propioSel, tam[it]); vm.sim = null }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Toca un equipo para cambiarlo.", style = T.nota, color = C.suave, modifier = Modifier.weight(1f)); TextButton({ vm.propios = vm.propios.shuffled(); vm.sim = null }) { Text("Sortear cruces", style = T.cifra(14)) } }
        }
    }
    filas(vm.propios.chunked(2).withIndex().toList(), { "x${it.index}" }, sangria = 0.dp) { _, (i, par) ->
        val e = LocalEstado.current
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            for ((j, k) in par.withIndex()) Row(Modifier.weight(1f).tocar { vm.ir(Ruta.Elegir(100 + 2 * i + j)) }.heightIn(min = 52.dp).padding(horizontal = 12.dp), if (j == 0) Arrangement.End else Arrangement.Start, Alignment.CenterVertically) {
                val n: @Composable RowScope.() -> Unit = { Text(e.nombre(k), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false)) }
                if (j == 0) { n(); Spacer(Modifier.width(8.dp)); Escudo(k, 26.dp) } else { Escudo(k, 26.dp); Spacer(Modifier.width(8.dp)); n() }
            }
        }
    }
}

@Composable
fun ElegirTorneo(vm: Modelo) {
    val e = LocalEstado.current; var q by remember { mutableStateOf("") }
    val l by produceState<List<Simulable>?>(null, e) { value = withContext(Dispatchers.Default) { vm.torneador(e).lista } }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) { BarraArriba("Elegir torneo", vm::volver); CampoBuscar(q, "Liga, copa o país") { q = it } }
        val x = l
        if (x == null) Esqueleto(10, dice = "Cargando los torneos")
        else LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            val n = normal(q.trim()); val f = x.filter { n.isEmpty() || n in normal(it.nombre + " " + it.lugar) }
            if (f.isEmpty()) item { Vacio("Sin resultados", "Prueba con otro nombre.") }
            filas(f, { it.codigo }, sangria = 56.dp) { _, t ->
                Row(Modifier.fillMaxWidth().tocar { vm.abrirTorneo(t.codigo, t.hoy); vm.volver() }.heightIn(min = 58.dp).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Emblema(t.bandera, 26.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text(t.nombre, style = if (t.codigo == vm.torneoSim) T.fuerte.copy(fontWeight = FontWeight.Bold) else T.medio); Text(t.lugar, style = T.chico, color = C.suave) }
                    if (t.hoy) Text("En curso", style = T.chico, color = C.suave)
                }
            }
        }
    }
}
