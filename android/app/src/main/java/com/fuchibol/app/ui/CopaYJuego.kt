package com.fuchibol.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.random.Random

@Composable
fun PantallaCopa(vm: Modelo) {
    val e = LocalEstado.current; val m = e.selecciones
    LaunchedEffect(e) { if (vm.copa == null) vm.copa = Copa.nueva(Copa.mejores(m).let { l -> listOf(0, 15, 7, 8, 4, 11, 3, 12, 2, 13, 5, 10, 6, 9, 1, 14).map { l[it] } }) }
    val c = vm.copa
    val chances by produceState<Map<String, Double>?>(null, c?.equipos) { value = null; if (c != null) value = withContext(Dispatchers.Default) { c.chances(m) } }
    Column(Modifier.fillMaxSize()) {
        Cabecera("Arma tu copa", vm)
        if (c == null) return@Column
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            val inicio = c.rondas.size == 1 && c.porJugar
            c.campeon?.let { g -> item { Column(Modifier.fillMaxWidth().background(C.tablero).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icono(R.drawable.ic_copa, null, color = C.amarilla, tam = 52.dp); Spacer(Modifier.height(8.dp)); Escudo(g, 72.dp); Spacer(Modifier.height(8.dp)); Text("${e.nombre(g)} campeón", style = T.dorsal(34), color = C.cal, textAlign = TextAlign.Center)
                chances?.get(g)?.let { Text("Antes de empezar tenía ${pct(it)} de lograrlo.", color = C.cal.copy(alpha = .85f)) } } } }
            for (i in c.rondas.indices.reversed()) {
                item { Text(Copa.NOMBRES[i], style = T.seccion, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp).semantics { heading() }) }
                if (i == 0 && inicio) item { Text("Toca una selección para cambiarla.", style = T.nota, color = C.suave, modifier = Modifier.padding(16.dp, 0.dp, 16.dp, 8.dp)) }
                items(c.rondas[i].size) { k ->
                    val l = c.rondas[i][k]
                    Column(Modifier.fillMaxWidth().background(C.hoja)) {
                        for ((j, t) in listOf(l.a, l.b).withIndex()) Row(Modifier.fillMaxWidth().tocar { if (inicio) vm.ir(Ruta.Elegir(100 + 2 * k + j)) else vm.ir(Ruta.Partido(Cruce(l.a, l.b, sede = 0))) }.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val fuera = l.pasa != null && l.pasa != t; Escudo(t, 28.dp); Spacer(Modifier.width(10.dp))
                            Text(e.nombre(t), style = if (l.pasa == t) T.fuerte else T.medio, color = if (fuera) C.suave else C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (l.penales && l.pasa == t) Text("pasa por penales", style = T.chico, color = C.suave, modifier = Modifier.padding(end = 10.dp))
                            val g = if (j == 0) l.ga else l.gb
                            if (g != null) Text("$g", style = T.dorsal(24), color = if (fuera) C.suave else C.tinta) else if (inicio) chances?.get(t)?.let { Text(pct(it), style = T.dorsal(19, FontWeight.SemiBold), color = C.suave) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            if (inicio) item { Text("El porcentaje es la chance de levantar la copa. Todo en cancha neutral; el empate se va a penales, a cara o cruz.", style = T.nota, color = C.suave, modifier = Modifier.padding(16.dp, 8.dp)) }
        }
        Row(Modifier.fillMaxWidth().background(C.hoja).padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (c.porJugar) { if (c.rondas.size == 1) BotonLinea("Sortear", Modifier.weight(1f).height(52.dp)) { vm.copa = Copa.nueva(c.equipos.shuffled()) }; Boton("Jugar ${Copa.NOMBRES[c.rondas.size - 1].lowercase()}", Modifier.weight(1.4f)) { vm.copa = c.jugarRonda(m) } }
            else Boton("Otra copa", Modifier.fillMaxWidth()) { vm.copa = Copa.nueva(c.equipos) }
        }
    }
}

@Composable
fun Juego(vm: Modelo) {
    val e = LocalEstado.current; val g by vm.repo.gustos.pronosticos.collectAsStateWithLifecycle()
    val l = remember(g, e) { g.values.map { it to e.buscar(it.clave) }.sortedByDescending { it.first.dia } }
    val listos = l.filter { it.second?.jugado == true }; val abiertos = l.filter { it.second?.jugado != true }.reversed()
    val yo = listos.sumOf { (p, r) -> puntos(p.gl, p.gv, r!!) }; val el = listos.sumOf { (p, r) -> puntos(p.ml, p.mv, r!!) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Cabecera("Tú contra el modelo", vm) {
                Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 18.dp), Arrangement.Center, Alignment.CenterVertically) {
                    Text("Tú", style = T.dorsal(26, FontWeight.Bold), color = C.cal, textAlign = TextAlign.End, modifier = Modifier.weight(1f)); Spacer(Modifier.width(14.dp)); Tablero("$yo", "$el", 58); Spacer(Modifier.width(14.dp)); Text("Modelo", style = T.dorsal(26, FontWeight.Bold), color = C.cal, modifier = Modifier.weight(1f))
                }
            }
        }
        if (l.isEmpty()) item { Vacio("Todavía no has jugado", "Entra a un partido que no haya empezado, pon tu marcador y compite contra el modelo.") { Boton("Ver partidos") { vm.pestana = 0 } } }
        if (abiertos.isNotEmpty()) { item { Text("Por definirse", style = T.seccion, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp)) }; items(abiertos, key = { it.first.clave }) { (p, r) -> FilaJuego(p, r) { r?.let { vm.ir(Ruta.Partido(it.cruce(e))) } } } }
        if (listos.isNotEmpty()) { item { Text("Cerrados", style = T.seccion, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp)) }; items(listos, key = { it.first.clave }) { (p, r) -> FilaJuego(p, r) { r?.let { vm.ir(Ruta.Partido(it.cruce(e))) } } } }
        item { Examen(e) }
    }
}

@Composable
private fun FilaJuego(p: Pronostico, r: Partido?, alTocar: () -> Unit) {
    val e = LocalEstado.current; val fin = r?.jugado == true
    Row(Modifier.fillMaxWidth().background(C.hoja).tocar(alTocar = alTocar).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Escudo(p.local, 26.dp); Spacer(Modifier.width(4.dp)); Escudo(p.visita, 26.dp); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("${e.nombre(p.local)} - ${e.nombre(p.visita)}", style = T.fuerte, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (fin) "Final ${r.gl}-${r.gv}" else fechaCorta(p.dia)) + ". Tú ${p.gl}-${p.gv}, modelo ${p.ml}-${p.mv}", style = T.nota, color = C.suave)
        }
        if (fin) { val n = puntos(p.gl, p.gv, r); Text(if (n > 0) "+$n" else "0", style = T.dorsal(26), color = if (n > 0) C.bien else C.suave) }
    }
    Linea()
}

/** Cómo le ha ido al modelo con partidos que se jugaron después de entrenarlo. */
@Composable
private fun Examen(e: Estado) {
    val r = e.registros; if (r.isEmpty()) return
    Seccion("Cómo le va al modelo") {
        Text("Partidos jugados después de entrenarlo, así que no los conocía.", style = T.nota, color = C.suave); Spacer(Modifier.height(10.dp))
        Row { Cifra(pct(r.count { it.acierto }.toDouble() / r.size), "acierta quién gana o el empate", Modifier.weight(1f)); Cifra(pct(r.count { it.exacto }.toDouble() / r.size), "acierta el marcador exacto", Modifier.weight(1f)); Cifra("${r.size}", "partidos", Modifier.weight(.7f)) }
        Spacer(Modifier.height(8.dp)); val vivas = r.groupBy { it.partido.div }.filter { it.value.size >= 30 }.toSortedMap(compareBy({ Estado.orden(it) }, { it }))
        for ((d, x) in vivas) { Linea(); Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { val g = e.ligas.getValue(d); Bandera(e.paisDe(g).first, 22.dp); Spacer(Modifier.width(10.dp)); Text(g.nombre, modifier = Modifier.weight(1f)); Text("${x.size} partidos", style = T.chico, color = C.suave); Text(pct(x.count { it.acierto }.toDouble() / x.size), style = T.dorsal(21), textAlign = TextAlign.End, modifier = Modifier.width(56.dp)) } }
    }
}

@Composable
private fun Cifra(n: String, t: String, m: Modifier) = Column(m.padding(end = 10.dp)) { Text(n, style = T.dorsal(38)); Text(t, style = T.nota, color = C.suave) }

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
            BarraArriba(if (minuto < 90) "En juego" else "Final", vm::volver)
            Row(Modifier.padding(8.dp, 0.dp, 8.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Lado(c.local, Modifier.weight(1f)); Column(horizontalAlignment = Alignment.CenterHorizontally) { Tablero("$a", "$b", 64); Text("$minuto'", style = T.dorsal(28, FontWeight.Bold), color = C.cal) }; Lado(c.visita, Modifier.weight(1f))
            }
        }
        val cal = C.cal; val bola = C.amarilla
        Canvas(Modifier.fillMaxWidth().padding(16.dp).aspectRatio(1.5f).cancha()) {
            val s = Stroke(2.dp.toPx()); val w = size.width; val h = size.height; val m = 8.dp.toPx(); val cc = cal.copy(alpha = .75f)
            drawRect(cc, Offset(m, m), Size(w - 2 * m, h - 2 * m), style = s); drawLine(cc, Offset(w / 2, m), Offset(w / 2, h - m), s.width); drawCircle(cc, h * .14f, Offset(w / 2, h / 2), style = s)
            for (i in 0..1) { val ax = w * .15f; val ch = w * .055f; drawRect(cc, Offset(if (i == 0) m else w - m - ax, h * .22f), Size(ax, h * .56f), style = s); drawRect(cc, Offset(if (i == 0) m else w - m - ch, h * .37f), Size(ch, h * .26f), style = s) }
            drawCircle(androidx.compose.ui.graphics.Color.Black.copy(alpha = .3f), 7.dp.toPx(), Offset(x.x * w + 2.dp.toPx(), x.y * h + 3.dp.toPx())); drawCircle(bola, 7.dp.toPx(), Offset(x.x * w, x.y * h))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var i = 0; var j = 0
            val lineas = van.map { if (it.local) i++ else j++; Triple(it, i, j) }
            for ((q, n, k) in lineas.reversed()) Row(verticalAlignment = Alignment.CenterVertically) { Text("${q.minuto}'", style = T.dorsal(21, FontWeight.Bold), modifier = Modifier.width(44.dp)); Escudo(if (q.local) c.local else c.visita, 26.dp); Spacer(Modifier.width(10.dp)); Text("Gol de ${e.nombre(if (q.local) c.local else c.visita)}", style = T.fuerte, modifier = Modifier.weight(1f)); Text("$n-$k", style = T.dorsal(21)) }
            if (minuto >= 90) Text("Es solo una de las formas en que puede salir. Este marcador se da ${pct(p.matriz[a][b])} de las veces.", style = T.nota, color = C.suave)
        }
        Boton(if (minuto < 90) "Ir al final" else "Jugarlo otra vez", Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) { if (minuto < 90) minuto = 90 else vez++ }
    }
}

@Composable
fun Ajustes(vm: Modelo) {
    val e = LocalEstado.current; val gu = vm.repo.gustos; val tema by gu.tema.collectAsStateWithLifecycle(); val avisos by gu.avisos.collectAsStateWithLifecycle(); val fav by gu.favoritos.collectAsStateWithLifecycle(); val s by vm.repo.sincro.collectAsStateWithLifecycle()
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { gu.ponerAvisos(it) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().cancha().statusBarsPadding()) { BarraArriba("Ajustes", vm::volver) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Seccion("Tus equipos") {
                for (k in fav.sortedBy { e.nombre(it) }) Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Equipo(k)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Escudo(k, 28.dp); Spacer(Modifier.width(10.dp)); Text(e.nombre(k), style = T.medio) }
                if (fav.isEmpty()) Text("Elige los tuyos para verlos primero en Partidos.", color = C.suave)
                Spacer(Modifier.height(10.dp)); BotonLinea(if (fav.isEmpty()) "Elegir equipos" else "Agregar o quitar", Modifier.fillMaxWidth(), R.drawable.ic_estrella) { vm.ir(Ruta.Elegir(2)) }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).tocar(Role.Switch) { cambiarAvisos(avisos, gu, pedir::launch) }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Avisarme cuando jueguen", style = T.medio); Text("Un aviso el día del partido, con el pronóstico.", style = T.nota, color = C.suave) }
                    Switch(avisos, { cambiarAvisos(avisos, gu, pedir::launch) }, colors = SwitchDefaults.colors(checkedTrackColor = C.local, checkedThumbColor = C.hoja))
                }
            }
            Seccion("Apariencia") { Pestanas(listOf("Automática", "Día", "Noche"), tema) { gu.ponerTema(it) } }
            Seccion("Resultados") {
                val u = gu.revisado
                Text(when (s) { Sincro.BAJANDO -> "Buscando resultados nuevos…"; Sincro.SIN_RED -> "No hubo conexión. Se intentará de nuevo más tarde."
                    else -> if (u == 0L) "Todavía no se ha actualizado." else "Última revisión: " + Instant.ofEpochMilli(u).atZone(ZONA).format(DateTimeFormatter.ofPattern("d/MM, HH:mm")) + "." }, style = T.medio)
                Text("Se actualiza solo varias veces al día cuando hay internet. Los pronósticos se calculan en tu teléfono, también sin conexión.", style = T.nota, color = C.suave)
                Spacer(Modifier.height(10.dp)); BotonLinea("Actualizar ahora", Modifier.fillMaxWidth(), R.drawable.ic_refrescar) { if (s != Sincro.BAJANDO) vm.actualizar() }
            }
            Seccion("Cómo funciona") {
                Text("Cada equipo tiene un nivel de fuerza, ataque y defensa que cambia después de cada partido. Con eso, su forma reciente y la localía, el modelo calcula la probabilidad de cada resultado y de cada marcador.")
                Spacer(Modifier.height(10.dp)); Text("En pruebas con partidos que no conocía acertó el resultado en 61% de los partidos de selecciones y en 50% de los de clubes. Cuando dice 70%, pasa cerca de 7 de cada 10 veces.")
                Spacer(Modifier.height(10.dp)); Text("No sabe de lesiones, alineaciones ni fichajes recientes. Son estimaciones, no consejos para apostar.")
                Spacer(Modifier.height(14.dp)); Text("Datos: football-data.co.uk, datahub.io, openfootball, martj42/international_results y Transfermarkt. Banderas: flag-icons. Letra: Saira, de Omnibus-Type. Fuchibol no tiene relación con ningún club ni liga.", style = T.nota, color = C.suave)
                Spacer(Modifier.height(8.dp)); Text("Fuchibol 1.0", style = T.nota, color = C.suave)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun cambiarAvisos(hay: Boolean, g: com.fuchibol.app.Gustos, pedir: (String) -> Unit) { if (!hay && Build.VERSION.SDK_INT >= 33) pedir(Manifest.permission.POST_NOTIFICATIONS) else g.ponerAvisos(!hay) }
