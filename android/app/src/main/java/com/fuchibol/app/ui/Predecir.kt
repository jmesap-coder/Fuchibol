package com.fuchibol.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.fuchibol.app.motor.Torneo

private const val COPAS = "COPAS"

/** Un partido entre los equipos que la persona quiera. El pronóstico aparece y cambia ahí mismo, sin botones de por medio. */
@Composable
fun Predecir(vm: Modelo) {
    val e = LocalEstado.current; val a = vm.local; val b = vm.visita
    val mismaLiga = a != null && b != null && !vm.modoSeleccion && e.ligaDe(a) != null && e.ligaDe(a) == e.ligaDe(b)
    val cruce = if (a == null || b == null) null else if (vm.modoSeleccion) Cruce(a, b, sede = vm.sede, torneo = vm.torneo) else if (mismaLiga) Cruce(a, b, e.ligaDe(a)!!.codigo) else Cruce(a, b, Torneo.AMISTOSO, sede = if (vm.sede == 0) 0 else 1)
    val r = remember(e, cruce) { cruce?.let { predecir(e, it) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().cancha(true).padding(8.dp, 14.dp, 8.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Puesto(a, "Local", Modifier.weight(1f)) { vm.ir(Ruta.Elegir(0)) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (r != null) { Tablero("${r.marcador.local}", "${r.marcador.visita}", 34, color = C.cal.copy(alpha = .85f)); Text("Más probable", style = T.chico, color = C.cal.copy(alpha = .75f)) }
                BotonIcono(R.drawable.ic_cambiar, "Intercambiar equipos", C.cal) { vm.local = b; vm.visita = a; vm.sede = -vm.sede }
            }
            Puesto(b, "Visitante", Modifier.weight(1f)) { vm.ir(Ruta.Elegir(1)) }
        }
        if (r != null && cruce != null) Hoja {
            val q = pct3(r.p); val p by animateFloatAsState(r.p[0].toFloat(), label = "local"); val v by animateFloatAsState(r.p[2].toFloat(), label = "visita")
            Row(Modifier.semantics(true) { contentDescription = describir(e, cruce.local, cruce.visita, r.p) }) {
                Gran(q[0], "Gana ${e.nombre(cruce.local)}", C.local, Alignment.Start, Modifier.weight(1f)); Gran(q[1], "Empate", C.suave, Alignment.CenterHorizontally, Modifier.weight(.7f)); Gran(q[2], "Gana ${e.nombre(cruce.visita)}", C.visita, Alignment.End, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp)); BarraTres(doubleArrayOf(p.toDouble(), (1.0 - p - v).coerceAtLeast(0.0), v.toDouble()), 6.dp)
            Spacer(Modifier.height(12.dp)); Text(titular(e, r), style = T.fuerte)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { BotonLinea("Ver análisis", Modifier.weight(1f)) { vm.ir(Ruta.Partido(cruce)) }; Boton("Simular", Modifier.weight(1f)) { vm.ir(Ruta.Jugar(cruce)) } }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Segmentos(listOf("Clubes", "Selecciones"), if (vm.modoSeleccion) 1 else 0) { if ((it == 1) != vm.modoSeleccion) { vm.modoSeleccion = it == 1; vm.local = null; vm.visita = null; vm.sede = 0 } }
            if (vm.modoSeleccion) {
                Text("Sede", style = T.fuerte)
                Segmentos(listOf(a?.let { e.nombre(it) } ?: "Local", "Neutral", b?.let { e.nombre(it) } ?: "Visitante"), 1 - vm.sede) { vm.sede = 1 - it }
                Text("Competencia", style = T.fuerte)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(e.selecciones.torneos.take(9)) { (k, n) -> Opcion(n, k == vm.torneo) { vm.torneo = k } } }
            } else if (a != null && b != null && !mismaLiga) {
                Text("Sede", style = T.fuerte)
                Segmentos(listOf("En casa de ${e.nombre(a)}", "Neutral"), if (vm.sede == 0) 1 else 0) { vm.sede = 1 - it }
                Text(if (e.copas.conf(a, b) in e.copas.nacional) "Son del mismo país pero de divisiones distintas. Se predice como un partido de copa." else "Son de ligas distintas. Se comparan por lo que han hecho los clubes de cada país en copas internacionales.", style = T.nota, color = C.suave)
            } else if (a == null || b == null) Text(if (a == null && b == null) "Elige dos clubes, de la misma liga o de ligas distintas." else "Falta elegir el otro equipo.", style = T.nota, color = C.suave)
        }
        if (r != null && cruce != null) key(cruce) { YSiTermina(e, r) }
        if (a == null && b == null) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Sugerencias", style = T.seccion); Spacer(Modifier.height(10.dp))
                val ideas = if (vm.modoSeleccion) listOf("Colombia" to "Argentina", "Brazil" to "France", "Spain" to "England", "Mexico" to "United States")
                else listOf("COL|Millonarios" to "COL|Atletico Nacional", "ESP|Real Madrid" to "ESP|Barcelona", "ENG|Arsenal" to "BRA|Flamengo RJ", "ARG|Boca Juniors" to "ARG|River Plate")
                Column(Modifier.background(C.hoja)) {
                    ideas.forEachIndexed { i, (x, y) ->
                        if (i > 0) Linea()
                        Row(Modifier.fillMaxWidth().tocar { vm.local = x; vm.visita = y; vm.sede = 0 }.padding(14.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(e.nombre(x), style = T.medio, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Escudo(x, 26.dp)
                            Spacer(Modifier.width(14.dp)); Escudo(y, 26.dp); Spacer(Modifier.width(8.dp)); Text(e.nombre(y), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

/** La persona mueve el marcador y ve qué tan probable es. */
@Composable
private fun YSiTermina(e: Estado, r: Prediccion) {
    var x by remember { mutableIntStateOf(r.marcador.local) }; var y by remember { mutableIntStateOf(r.marcador.visita) }
    Seccion("Prueba un marcador") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) { Pasos(e.nombre(r.local), x) { x = it }; Text("-", style = T.cifra(24, FontWeight.Normal), color = C.suave); Pasos(e.nombre(r.visita), y) { y = it } }
        Spacer(Modifier.height(12.dp)); val p = r.matriz[x][y]; val puesto = 1 + r.matriz.sumOf { f -> f.count { it > p } }
        Row(verticalAlignment = Alignment.CenterVertically) { Text(pct(p), style = T.cifra(24)); Spacer(Modifier.width(12.dp)); Text("de probabilidad de terminar $x-$y. Es el ${if (puesto == 1) "marcador más probable" else "$puesto.º marcador más probable"}.", style = T.nota, color = C.suave) }
    }
}

@Composable
fun Opcion(t: String, si: Boolean, bandera: String? = null, alTocar: () -> Unit) {
    val f = RoundedCornerShape(8.dp)
    Row(Modifier.heightIn(min = 40.dp).clip(f).background(if (si) C.tinta else C.hoja).border(1.dp, if (si) C.tinta else C.linea, f).tocar(Role.RadioButton, alTocar).semantics { selected = si }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (bandera != null) { Bandera(bandera, 20.dp); Spacer(Modifier.width(8.dp)) }
        Text(t, style = T.cifra(14, FontWeight.Medium), color = if (si) C.hoja else C.tinta, maxLines = 1)
    }
}

@Composable
private fun Puesto(clave: String?, vacio: String, m: Modifier, alTocar: () -> Unit) {
    val e = LocalEstado.current
    Column(m.tocar(alTocar = alTocar).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (clave != null) Escudo(clave, 76.dp) else Box(Modifier.size(76.dp), Alignment.Center) { Box(Modifier.size(60.dp).border(1.2.dp, C.cal.copy(alpha = .4f), androidx.compose.foundation.shape.CircleShape), Alignment.Center) { Text("+", style = T.cifra(26, FontWeight.Normal), color = C.cal.copy(alpha = .8f)) } }
        Spacer(Modifier.height(6.dp))
        Nombre(clave?.let { e.nombre(it) } ?: "Elegir ${vacio.lowercase()}", T.cifra(16), if (clave == null) C.cal.copy(alpha = .8f) else C.cal, Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 28.dp), minimo = 13)
    }
}

@Composable
fun Elegir(vm: Modelo, lado: Int) {
    val e = LocalEstado.current; val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    val sel = (lado >= 100 && vm.propioSel) || (lado < 2 && vm.modoSeleccion)
    // si el rival ya está puesto, se ofrece directamente su liga
    val otro = if (lado == 0) vm.visita else if (lado == 1) vm.local else null
    var liga by rememberSaveable { mutableStateOf(otro?.let { e.ligaDe(it)?.codigo } ?: if (lado < 2) vm.liga.takeIf { it in e.ligas } ?: "COL" else "COL") }
    val ligas = remember(e) { e.ligas.values.filter { it.ultima != null }.sortedWith(compareBy({ Estado.orden(it.codigo) }, { it.pais }, { it.nivel })) }
    val selecciones = remember(e) { e.selecciones.equipos.values.filter { e.selecciones.ultima - it.ultimo < 900 }.sortedBy { normal(it.nombre) }.map { it.clave } }
    val todos = remember(e) { ligas.flatMap { l -> e.plantel(l.codigo) } + e.soloCopas }
    val lista = remember(q, liga, e) {
        val n = normal(q.trim())
        when { sel && n.isEmpty() -> selecciones; sel -> selecciones.filter { n in normal(e.nombre(it)) || n in normal(it) }; n.isEmpty() -> if (liga == COPAS) e.soloCopas else e.plantel(liga); else -> todos.filter { n in normal(e.nombre(it)) || n in normal(it.substringAfter('|')) } }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().cancha().statusBarsPadding()) {
            BarraArriba(when { lado == 0 -> "Equipo local"; lado == 1 -> "Equipo visitante"; lado == 2 -> "Tus equipos"; else -> "Cambiar equipo" }, vm::volver) { if (lado == 2) TextButton(vm::volver) { Text("Listo", style = T.cifra(15), color = C.cal) } }
            CampoBuscar(q, if (sel) "Buscar selección" else "Buscar equipo") { q = it }
        }
        if (!sel && q.isBlank()) LazyRow(contentPadding = PaddingValues(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { item { Opcion("Otros de copas", liga == COPAS) { liga = COPAS } }; items(ligas, key = { it.codigo }) { l -> Opcion(l.nombre, l.codigo == liga, e.paisDe(l).first) { liga = l.codigo } } }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            if (lista.isEmpty()) item { Vacio("Sin resultados", "Prueba con otro nombre.") }
            items(lista, key = { it }) { k ->
                Row(Modifier.fillMaxWidth().background(C.hoja).tocar { vm.elegir(lado, k); if (lado != 2) vm.volver() }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Escudo(k, 34.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(e.nombre(k), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis); if (!sel && (q.isNotBlank() || liga == COPAS)) Text(e.lugar(k), style = T.chico, color = C.suave) }
                    if (lado == 2) Icono(if (k in fav) R.drawable.ic_estrella_llena else R.drawable.ic_estrella, if (k in fav) "Elegido" else "Sin elegir", color = if (k in fav) C.local else C.suave)
                }
                Linea()
            }
        }
    }
}
