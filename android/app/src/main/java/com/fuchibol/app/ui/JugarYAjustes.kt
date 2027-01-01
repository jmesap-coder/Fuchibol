package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.Sincro
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.motor.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** La cuadrícula de papel milimetrado que distingue al simulador. */
@Composable
internal fun Modifier.cuadricula(): Modifier { val c = C.linea.copy(alpha = .55f); return drawBehind { val p = 16.dp.toPx(); val g = .5.dp.toPx(); var x = p; while (x < size.width) { drawLine(c, Offset(x, 0f), Offset(x, size.height), g); x += p }; var y = p; while (y < size.height) { drawLine(c, Offset(0f, y), Offset(size.width, y), g); y += p } } }

/** Una versión posible del partido, sacada de las probabilidades del modelo y contada minuto a minuto. */
@Composable
fun Jugar(vm: Modelo, c: Cruce, d: Arranque = Arranque()) = Pizarra(Modifier.fillMaxSize(), arriba = true) { ConColores(c.local, c.visita) { Column(Modifier.fillMaxSize()) {
    val e = LocalEstado.current; val p = remember(c) { predecir(e, c) }
    var vez by remember { mutableIntStateOf(0) }; val g = remember(vez) { guion(p, d, Random.Default) }
    var minuto by remember(vez) { mutableIntStateOf(d.minuto) }; var corre by remember(vez) { mutableStateOf(true) }; var rapido by remember { mutableStateOf(false) }
    LaunchedEffect(vez, corre) { while (corre && minuto < 90) { delay(if (rapido) 70 else 210); if (minuto >= 90) break; minuto++; if (g.sucesos.any { it.hecho == Hecho.GOL && it.minuto == minuto }) delay(if (rapido) 350 else 1000) } }
    val (a, b) = g.goles(minuto); val fin = minuto >= 90
    val curva = remember(vez) { (d.minuto..90).map { m -> val (x, y) = g.goles(m); enMinuto(p, m, x, y) } }; val ahora = curva[minuto - d.minuto]
    Column(Modifier.statusBarsPadding().cuadricula()) {
        BarraArriba(if (!fin) "Simulación" else "Simulación terminada", vm::volver) { if (d.fin != null) Text("Final fijado en ${d.fin.first}-${d.fin.second}", style = T.chico, color = C.suave, modifier = Modifier.padding(end = 12.dp)) }
        Row(Modifier.padding(8.dp, 6.dp, 8.dp, 10.dp)) {
            Lado(c.local, Modifier.weight(1f), 72)
            Column(Modifier.widthIn(min = 120.dp).padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) { Tablero("$a", "$b", 64); Text(if (!fin) "$minuto'" else "Final", style = T.cifra(24), color = if (fin) C.suave else C.tinta) }
            Lado(c.visita, Modifier.weight(1f), 72)
        }
    }
    Linea()
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Seccion("Probabilidad en cada minuto") {
            Bloques(c.local, c.visita, ahora, alto = 24.dp); Spacer(Modifier.height(18.dp))
            val cl = C.local; val ce = C.empate.copy(alpha = .35f).compositeOver(C.fondo); val cv = C.visita; val base = C.hueco; val marca = C.tinta; val eje = C.linea; val fondo = C.fondo
            Row(Modifier.fillMaxWidth()) {
                Canvas(Modifier.weight(1f).height(150.dp).semantics { contentDescription = "Cómo ha cambiado la probabilidad hasta el minuto $minuto" }) {
                    val w = size.width / 90; drawRect(base.copy(alpha = .5f))
                    for (m in d.minuto until minuto) {
                        val q = curva[m + 1 - d.minuto]; val y1 = size.height * q[0].toFloat(); val y2 = size.height * (q[0] + q[1]).toFloat(); val x = m * w
                        drawRect(cl, Offset(x, 0f), Size(w + .6f, y1)); drawRect(cv, Offset(x, y2), Size(w + .6f, size.height - y2)); drawRect(ce, Offset(x, y1), Size(w + .6f, y2 - y1))
                    }
                    for (i in 0..4) drawLine(if (i % 4 == 0) eje else fondo.copy(alpha = .45f), Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 1.dp.toPx())
                    for (i in listOf(15, 30, 45, 60, 75)) drawLine(fondo.copy(alpha = .45f), Offset(i * w, 0f), Offset(i * w, size.height), 1.dp.toPx())
                    for (q in g.sucesos) if (q.hecho == Hecho.GOL && q.minuto <= minuto) { val x = (q.minuto - .5f) * w; drawLine(marca, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx()); drawCircle(marca, 4.dp.toPx(), Offset(x, if (q.local) 5.dp.toPx() else size.height - 5.dp.toPx())) }
                    if (!fin) drawLine(marca, Offset(minuto * w, 0f), Offset(minuto * w, size.height), 1.dp.toPx())
                }
                Column(Modifier.height(150.dp).padding(start = 6.dp).clearAndSetSemantics { }, Arrangement.SpaceBetween) { for (t in listOf("0", "50", "100")) Text(t, style = T.chico.copy(fontSize = 11.sp), color = C.suave) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, end = 24.dp).clearAndSetSemantics { }, Arrangement.SpaceBetween) { for (t in listOf("0'", "15'", "30'", "45'", "60'", "75'", "90'")) Text(t, style = T.chico.copy(fontSize = 11.sp), color = C.suave) }
        }
        val cuentan = g.sucesos.filter { it.hecho.seCuenta && it.minuto <= minuto }
        Seccion("Minuto a minuto") {
            if (cuentan.isEmpty()) Text("Nada que contar todavía.", color = C.suave)
            var i = d.a; var j = d.b; val van = cuentan.map { if (it.hecho == Hecho.GOL) { if (it.local) i++ else j++ }; Triple(it, i, j) }
            for ((n, t) in van.reversed().withIndex()) { if (n > 0) Linea(); FilaSuceso(e, c, t.first, t.second, t.third) }
        }
        Seccion("Estadísticas") {
            Bandos(c.local, c.visita); Spacer(Modifier.height(6.dp)); fun n(h: Hecho, l: Boolean) = g.cuenta(h, l, minuto)
            val arco = listOf(true, false).map { n(Hecho.AL_ARCO, it) + n(Hecho.GOL, it) }; val tiros = listOf(true, false).mapIndexed { k, l -> arco[k] + n(Hecho.FUERA, l) }
            for ((t, v) in listOf("Tiros" to tiros, "Tiros al arco" to arco, "Tiros de esquina" to listOf(n(Hecho.CORNER, true), n(Hecho.CORNER, false)), "Faltas" to listOf(n(Hecho.FALTA, true), n(Hecho.FALTA, false)), "Amarillas" to listOf(n(Hecho.AMARILLA, true), n(Hecho.AMARILLA, false)), "Rojas" to listOf(n(Hecho.ROJA, true), n(Hecho.ROJA, false))))
                Enfrentado(t, v[0].toDouble(), v[1].toDouble(), "${v[0]}", "${v[1]}", dice = "$t: ${e.nombre(c.local)} ${v[0]}, ${e.nombre(c.visita)} ${v[1]}")
            if (d.minuto > 0) Text("Desde el minuto ${d.minuto}.", style = T.nota, color = C.suave)
        }
        if (fin && d == Arranque()) Nota("Es una simulación entre muchas posibles. Este marcador tiene una probabilidad de ${pct(p.matriz[a.coerceAtMost(10)][b.coerceAtMost(10)])}.")
        Nota((if (d.fin != null) "El marcador final lo fijaste tú; el modelo solo reparte los minutos. " else "Los goles salen del modelo. ") + "Tiros, faltas, esquinas y tarjetas se sortean con los promedios de 65.829 partidos de liga, y los cambios, con lo habitual. No influyen en el resultado.")
        Spacer(Modifier.height(16.dp))
    }
    Linea()
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(MARGEN, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (fin) { BotonLinea("Cambiar", Modifier.weight(1f)) { vm.volver() }; Boton("Simular de nuevo", Modifier.weight(1.6f)) { vez++ } }
        else { BotonLinea(if (corre) "Pausar" else "Seguir", Modifier.weight(1f)) { corre = !corre }; BotonLinea(if (rapido) "Normal" else "Rápido", Modifier.weight(1f)) { rapido = !rapido }; Boton("Ir al final", Modifier.weight(1.2f)) { minuto = 90 } }
    }
} } }

@Composable
private fun FilaSuceso(e: Estado, c: Cruce, s: Suceso, a: Int, b: Int) {
    val k = if (s.local) c.local else c.visita; val gol = s.hecho == Hecho.GOL
    Row(Modifier.fillMaxWidth().semantics(true) { }.heightIn(min = if (gol) 54.dp else 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${s.minuto}'", style = T.cifra(18, FontWeight.Medium), color = C.suave, modifier = Modifier.width(38.dp))
        Box(Modifier.width(26.dp), Alignment.Center) { when (s.hecho) { Hecho.GOL -> Icono(R.drawable.ic_balon, null, tam = 20.dp); Hecho.AMARILLA -> Box(Modifier.size(11.dp, 16.dp).background(C.amarilla)); Hecho.ROJA -> Box(Modifier.size(11.dp, 16.dp).background(C.mal)); else -> Icono(R.drawable.ic_cambiar, null, color = C.suave, tam = 18.dp) } }
        Spacer(Modifier.width(8.dp)); Text(when (s.hecho) { Hecho.GOL -> "Gol de ${e.nombre(k)}"; Hecho.AMARILLA -> "Amarilla para ${e.nombre(k)}"; Hecho.ROJA -> "Roja para ${e.nombre(k)}"; else -> "Cambio en ${e.nombre(k)}" }, style = if (gol) T.cifra(21) else T.normal, color = if (gol) C.tinta else C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (gol) { Text("$a-$b", style = T.cifra(26)); Spacer(Modifier.width(10.dp)) }; Escudo(k, if (gol) 28.dp else 20.dp)
    }
}

@Composable
fun Ajustes(vm: Modelo) {
    val e = LocalEstado.current; val gu = vm.repo.gustos; val tema by gu.tema.collectAsStateWithLifecycle(); val fav by gu.favoritos.collectAsStateWithLifecycle(); val s by vm.repo.sincro.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) { BarraArriba("Ajustes", vm::volver) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Seccion("Tus equipos") {
                for (k in fav.sortedBy { e.nombre(it) }) Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Equipo(k)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Escudo(k, 28.dp); Spacer(Modifier.width(10.dp)); Text(e.nombre(k), style = T.medio) }
                if (fav.isEmpty()) Text("Elige los tuyos para verlos primero en Partidos.", color = C.suave)
                Spacer(Modifier.height(10.dp)); BotonLinea(if (fav.isEmpty()) "Elegir equipos" else "Agregar o quitar", Modifier.fillMaxWidth(), R.drawable.ic_estrella) { vm.ir(Ruta.Elegir(2)) }
            }
            SeccionAvisos(vm)
            Seccion("Apariencia") { Segmentos(listOf("Automática", "Claro", "Oscuro"), tema) { gu.ponerTema(it) } }
            Seccion("Resultados") {
                val u = gu.revisado; val salud by vm.repo.salud.collectAsStateWithLifecycle()
                Text(when (s) { Sincro.BAJANDO -> "Buscando resultados nuevos…"; Sincro.SIN_RED -> "No hubo conexión. Se intentará de nuevo más tarde."
                    else -> if (u == 0L) "Todavía no se ha actualizado." else "Última revisión: ${cuando(u)}." }, style = T.medio)
                Text("Se actualiza solo varias veces al día cuando hay internet. Los pronósticos se calculan en tu teléfono, también sin conexión.", style = T.nota, color = C.suave)
                if (salud.isNotEmpty()) for (o in Sitio.entries) {
                    val q = parte(o, salud[o])
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp).semantics(mergeDescendants = true) {}) {
                        Box(Modifier.padding(top = 6.dp).size(8.dp).background(if (q.bien) C.bien else C.amarilla, androidx.compose.foundation.shape.CircleShape)); Spacer(Modifier.width(10.dp))
                        Column { Text(o.nombre, style = T.medio); Text(o.aporta, style = T.nota, color = C.suave); Text(q.texto, style = T.nota, color = if (q.bien) C.suave else C.tinta) }
                    }
                }
                Spacer(Modifier.height(14.dp)); BotonLinea("Actualizar ahora", Modifier.fillMaxWidth(), R.drawable.ic_refrescar) { if (s != Sincro.BAJANDO) vm.actualizar() }
            }
            val paquete by vm.repo.paquete.collectAsStateWithLifecycle()
            Seccion("Modelo") {
                Text("Versión del ${fechaLarga(paquete.fecha)}.", style = T.medio)
                Text(if (paquete.bajado) "La app la descargó sola y comprobó que fuera auténtica." else "Es la que trae la app.", style = T.nota, color = C.suave)
                Text("Cuando sale un modelo mejor, se descarga sin instalar la app otra vez. Tus equipos y pronósticos no cambian.", style = T.nota, color = C.suave)
            }
            Seccion("Cómo funciona") {
                Text("Cada equipo tiene un nivel de fuerza, ataque y defensa que cambia después de cada partido. Con eso, su forma reciente y la localía, el modelo calcula la probabilidad de cada resultado y de cada marcador.")
                Spacer(Modifier.height(10.dp)); Text("En pruebas con partidos que no conocía acertó el resultado en 61% de los partidos de selecciones y en 49% de los de clubes. Cuando dice 70%, pasa cerca de 7 de cada 10 veces.")
                Spacer(Modifier.height(10.dp)); Text("No sabe de lesiones, alineaciones ni fichajes recientes. Son estimaciones, no consejos para apostar.")
                Spacer(Modifier.height(14.dp)); Text("Datos: football-data.co.uk, ESPN (marcadores en vivo y Liga BetPlay), datahub.io, openfootball, martj42/international_results y Transfermarkt. Banderas: flag-icons. Escudos: ESPN; son marcas de cada club. Letra: Archivo. Íconos: Material Symbols. Fuchibol no tiene relación con ningún club ni liga.", style = T.nota, color = C.suave)
                Spacer(Modifier.height(8.dp)); Text("Fuchibol ${androidx.compose.ui.platform.LocalContext.current.let { it.packageManager.getPackageInfo(it.packageName, 0).versionName }}", style = T.nota, color = C.suave)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
