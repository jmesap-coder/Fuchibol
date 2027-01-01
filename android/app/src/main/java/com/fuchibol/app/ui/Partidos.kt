package com.fuchibol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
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
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val ES = Locale("es", "CO")
private val DIA = DateTimeFormatter.ofPattern("EEE", ES); private val MES = DateTimeFormatter.ofPattern("d MMM", ES)

/** Lo que la lista necesita de cada partido, ya calculado fuera del hilo de la pantalla. */
class Renglon(val p: Partido, val pred: DoubleArray?, val marcador: Marcador?)

fun renglones(e: Estado, ps: List<Partido>): List<Renglon> {
    val r = e.registros.associateBy { e.clave(it.partido) }
    return ps.map { p ->
        val q = r[e.clave(p)]
        when { q != null -> Renglon(p, q.p, q.marcador); p.jugado -> Renglon(p, null, null); else -> e.predecir(p).let { Renglon(p, it.p, it.marcador) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Partidos(vm: Modelo) {
    val e = LocalEstado.current; val hoy = LocalDate.now(); val sincro by vm.repo.sincro.collectAsStateWithLifecycle(); val salud by vm.repo.salud.collectAsStateWithLifecycle(); val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    val porDia = remember(e, hoy) { e.partidos.groupBy { it.fechaLocal(ZONA) }.filterKeys { ChronoUnit.DAYS.between(it, hoy) in -150..120 }.toSortedMap() }
    val dias = remember(porDia) { porDia.keys.toList() }
    val elegido = vm.dia?.takeIf { it in porDia } ?: dias.firstOrNull { it >= hoy } ?: dias.lastOrNull()
    val lista by produceState<List<Renglon>?>(null, e, elegido) { value = withContext(Dispatchers.Default) { renglones(e, porDia[elegido].orEmpty()) } }

    SeguirMarcadores(elegido == hoy && lista.orEmpty().any { !it.p.jugado })

    Column(Modifier.fillMaxSize()) {
        Cabecera("Fuchibol", vm) { if (elegido != null) TiraDias(dias, elegido, hoy) { vm.dia = it } }
        PullToRefreshBox(vm.pedido, vm::actualizar, Modifier.fillMaxSize()) {
            val l = lista
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (sincro == Sincro.BAJANDO && !vm.pedido) item { Text("Buscando resultados nuevos…", style = T.chico, color = C.suave, modifier = Modifier.padding(16.dp, 10.dp)) }
                if (sincro == Sincro.SIN_RED) item { Text("Sin conexión. Estás viendo lo último que se guardó.", style = T.chico, color = C.suave, modifier = Modifier.padding(16.dp, 10.dp)) }
                if (sincro != Sincro.SIN_RED && sincro != Sincro.BAJANDO) frescura(vm.repo.gustos.revisado, salud)?.let { t ->
                    item(key = "frescura") { Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Ajustes) }.padding(16.dp, 10.dp)) { Icono(R.drawable.ic_aviso, null, color = C.amarilla, tam = 18.dp); Spacer(Modifier.width(8.dp)); Text(t, style = T.nota, color = C.suave) } }
                }
                if (l == null) return@LazyColumn
                if (l.isEmpty()) item { Vacio("No hay partidos en el calendario", "Puedes predecir cualquier partido en Pronósticos.") }
                val mios = l.filter { it.p.local in fav || it.p.visita in fav }
                val estelar = (mios.ifEmpty { l }).filter { !it.p.jugado && !it.p.aplazado }.minWithOrNull(compareBy({ Estado.orden(it.p.div) }, { -(e.copas.fuerza(it.p.local) + e.copas.fuerza(it.p.visita)) }))
                if (estelar != null) item(key = "estelar") { Estelar(estelar, mios.isNotEmpty()) { vm.ir(Ruta.Partido(estelar.p.cruce(e))) } }
                val resto = l.filter { it !== estelar }
                val m2 = resto.filter { it in mios }
                if (m2.isNotEmpty()) { item { CabezaLiga(null, "Tus equipos", "") }; filas(m2, vm, e) }
                for ((div, ps) in (resto - m2.toSet()).groupBy { it.p.div }.toSortedMap(compareBy({ Estado.orden(it) }, { it }))) {
                    val g = e.ligas[div]
                    item(key = "liga$div") { if (g != null) CabezaLiga(e.paisDe(g).first, g.nombre, e.paisDe(g).second) else CabezaLiga(e.banderaDe(div), e.competencia(div), ps.map { nombreEtapa(it.p.copa!!.etapa) }.distinct().singleOrNull().orEmpty()) }
                    filas(ps, vm, e)
                }
                item { Procedencia(l, hoy) }
            }
        }
    }
}

private fun LazyListScope.filas(ps: List<Renglon>, vm: Modelo, e: Estado) = items(ps, key = { e.clave(it.p) }) { r -> FilaPartido(r) { vm.ir(Ruta.Partido(r.p.cruce(e))) }; Linea(Modifier.background(C.hoja).padding(start = 64.dp)) }

@Composable
private fun Procedencia(l: List<Renglon>, hoy: LocalDate) {
    val faltan = l.count { !it.p.jugado && !it.p.aplazado && it.p.fechaLocal(ZONA) < hoy }
    if (faltan > 0) Text("A ${if (faltan == 1) "un partido" else "$faltan partidos"} de este día todavía no le${if (faltan == 1) "" else "s"} llega el marcador. Desliza hacia abajo para buscarlo.", style = T.nota, color = C.suave, modifier = Modifier.padding(16.dp))
}

@Composable
fun Vacio(titulo: String, texto: String, accion: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(32.dp, 56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titulo, style = T.cifra(20), textAlign = TextAlign.Center); Text(texto, color = C.suave, textAlign = TextAlign.Center); Spacer(Modifier.height(8.dp)); accion()
    }
}

@Composable
private fun TiraDias(dias: List<LocalDate>, elegido: LocalDate, hoy: LocalDate, alElegir: (LocalDate) -> Unit) {
    val i = dias.indexOf(elegido); val ancho = 64.dp
    val estado = rememberLazyListState((i - 2).coerceAtLeast(0))
    LaunchedEffect(i) { if (estado.layoutInfo.visibleItemsInfo.none { it.index == i }) estado.scrollToItem((i - 2).coerceAtLeast(0)) }
    LazyRow(state = estado, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
        items(dias, key = { it.toEpochDay() }) { d ->
            val si = d == elegido
            Column(Modifier.width(ancho).tocar(Role.Tab) { alElegir(d) }.semantics { selected = si }.padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val nombre = when (ChronoUnit.DAYS.between(hoy, d)) { 0L -> "Hoy"; 1L -> "Mañana"; -1L -> "Ayer"; else -> d.format(DIA).replace(".", "").replaceFirstChar { it.uppercase() } }
                Text(nombre, style = T.cifra(13), color = if (si) C.cal else C.cal.copy(alpha = .65f))
                Text(d.format(MES).replace(".", ""), style = T.chico, color = C.cal.copy(alpha = if (si) .9f else .5f))
                Spacer(Modifier.height(6.dp)); Box(Modifier.fillMaxWidth().height(2.dp).background(if (si) C.cal else androidx.compose.ui.graphics.Color.Transparent))
            }
        }
    }
}

@Composable
private fun Estelar(r: Renglon, mio: Boolean, alTocar: () -> Unit) {
    val e = LocalEstado.current; val p = r.p; val q = pct3(r.pred!!); val vivo = enVivo(p)
    Column(Modifier.fillMaxWidth().background(C.hoja).tocar(alTocar = alTocar).padding(bottom = 14.dp)) {
        Column(Modifier.fillMaxWidth().cancha(true).padding(16.dp, 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${if (mio) "Tu equipo" else "Partido destacado"} · ${e.competencia(p.div)}", style = T.chico, color = C.cal)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lado(p.local, Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (vivo != null) Tablero("${vivo.local.goles}", "${vivo.visita.goles}", 34) else Tablero("${r.marcador!!.local}", "${r.marcador.visita}", 34, color = C.cal.copy(alpha = .82f))
                    Spacer(Modifier.height(6.dp)); Text(vivo?.minuto ?: p.hora(ZONA) ?: "Hora por definir", style = T.cifra(14), color = C.cal); if (vivo == null) Text("Pronóstico", style = T.chico, color = C.cal.copy(alpha = .75f))
                }
                Lado(p.visita, Modifier.weight(1f))
            }
        }
        BarraTres(r.pred, 4.dp)
        Row(Modifier.padding(16.dp, 10.dp, 16.dp, 0.dp).semantics(true) { contentDescription = describir(e, p.local, p.visita, r.pred) }) {
            Porcentaje(q[0], "Gana ${e.nombre(p.local)}", C.local, Alignment.Start, Modifier.weight(1f)); Porcentaje(q[1], "Empate", C.suave, Alignment.CenterHorizontally, Modifier.weight(1f)); Porcentaje(q[2], "Gana ${e.nombre(p.visita)}", C.visita, Alignment.End, Modifier.weight(1f))
        }
    }
}

@Composable
fun Porcentaje(n: Int, texto: String, color: androidx.compose.ui.graphics.Color, lado: Alignment.Horizontal, modifier: Modifier) =
    Column(modifier, horizontalAlignment = lado) { Text("$n%", style = T.cifra(22), color = color); Text(texto, style = T.chico, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis) }

@Composable
fun Lado(clave: String, modifier: Modifier, tam: Int = 60) {
    val e = LocalEstado.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Escudo(clave, tam.dp); Spacer(Modifier.height(4.dp))
        Nombre(e.nombre(clave), T.cifra(15), C.cal, Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 26.dp), minimo = 12)
    }
}

@Composable
private fun CabezaLiga(bandera: String?, nombre: String, pais: String) {
    Row(Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 8.dp).semantics(true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        if (bandera != null) { Bandera(bandera, 24.dp); Spacer(Modifier.width(10.dp)) }
        Text(nombre, style = T.seccion); Spacer(Modifier.width(8.dp)); Text(pais, style = T.chico, color = C.suave)
    }
}

@Composable
fun FilaPartido(r: Renglon, alTocar: () -> Unit) {
    val vivo = enVivo(r.p)
    val e = LocalEstado.current; val p = r.p; val q = r.pred?.let(::pct3); val real = if (p.jugado) signoDe(p.gl!!, p.gv!!) else null
    val pasado = !p.jugado && (p.inicio ?: (p.dia * 86400L + 86400)) < System.currentTimeMillis() / 1000 - 7200
    Row(Modifier.fillMaxWidth().background(C.hoja).tocar(alTocar = alTocar).padding(start = 0.dp, end = 14.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(60.dp), Alignment.Center) {
            if (p.jugado) Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("Final", style = T.chico, color = C.suave); if (p.copa?.alargue != null) Text(p.copa.penales?.let { (a, b) -> "pen. $a-$b" } ?: "alarg. ${p.copa.alargue.first}-${p.copa.alargue.second}", style = T.chico, color = C.suave) }
            else if (vivo != null) Minuto(vivo, if (vivo.terminado) C.suave else C.local, if (vivo.minuto.length > 6) 15 else 18)
            else Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(p.hora(ZONA) ?: "–", style = T.cifra(14)); if (p.aplazado) Text("Aplazado", style = T.chico, color = C.suave) else if (pasado) Text("sin dato", style = T.chico, color = C.suave) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((t, k) in listOf(p.local to 0, p.visita to 2)) Row(verticalAlignment = Alignment.CenterVertically) {
                Escudo(t, 24.dp); Spacer(Modifier.width(9.dp))
                Text(e.nombre(t), style = if (real == k || (real == null && r.pred != null && r.pred.indices.maxBy { r.pred[it] } == k)) T.fuerte else T.normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (vivo != null) Text("${if (k == 0) vivo.local.goles else vivo.visita.goles}", style = T.cifra(16), color = if (vivo.terminado) C.tinta else C.local, modifier = Modifier.padding(horizontal = 10.dp))
                if (p.jugado) Text("${if (k == 0) p.gl else p.gv}", style = T.cifra(16), modifier = Modifier.padding(horizontal = 10.dp))
            }
        }
        if (q != null) Column(Modifier.width(if (p.jugado) 74.dp else 84.dp).semantics(true) { contentDescription = describir(e, p.local, p.visita, r.pred) }, horizontalAlignment = Alignment.End) {
            if (!p.jugado) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (n in q) Text("$n", style = T.cifra(13, if (n == q.max()) FontWeight.SemiBold else FontWeight.Normal), color = if (n == q.max()) C.tinta else C.suave) }
                Spacer(Modifier.height(4.dp))
            } else {
                val ok = r.pred.indices.maxBy { r.pred[it] } == real
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ok) Icono(R.drawable.ic_visto, null, color = C.bien, tam = 16.dp)
                    Text(if (ok) " Acertó" else "Falló", style = T.chico, color = if (ok) C.bien else C.suave)
                }
                Spacer(Modifier.height(6.dp))
            }
            if (!p.jugado) BarraTres(r.pred, 3.dp)
        }
    }
}
