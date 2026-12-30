package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.normal
import com.fuchibol.app.juego.Cruce
import com.fuchibol.app.motor.Torneo

private const val COPAS = "COPAS"

@Composable
fun Predecir(vm: Modelo) {
    val e = LocalEstado.current
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().cancha(true)) {
            Row(Modifier.statusBarsPadding().padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Arma el partido", style = T.dorsal(32), color = C.cal, modifier = Modifier.weight(1f)); BotonIcono(R.drawable.ic_ajustes, "Ajustes", C.cal) { vm.ir(Ruta.Ajustes) }
            }
            Row(Modifier.padding(8.dp, 12.dp, 8.dp, 26.dp), verticalAlignment = Alignment.CenterVertically) {
                Puesto(vm.local, "Local", Modifier.weight(1f)) { vm.ir(Ruta.Elegir(0)) }
                BotonIcono(R.drawable.ic_cambiar, "Intercambiar equipos", C.cal) { val a = vm.local; vm.local = vm.visita; vm.visita = a; vm.sede = -vm.sede }
                Puesto(vm.visita, "Visitante", Modifier.weight(1f)) { vm.ir(Ruta.Elegir(1)) }
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Pestanas(listOf("Clubes", "Selecciones"), if (vm.modoSeleccion) 1 else 0) { if ((it == 1) != vm.modoSeleccion) { vm.modoSeleccion = it == 1; vm.local = null; vm.visita = null; vm.sede = 0 } }
            val a = vm.local; val b = vm.visita; val mismaLiga = a != null && b != null && !vm.modoSeleccion && e.ligaDe(a) != null && e.ligaDe(a) == e.ligaDe(b)
            if (vm.modoSeleccion) {
                Text("¿Dónde se juega?", style = T.fuerte)
                Pestanas(listOf(a?.let { e.nombre(it) } ?: "Local", "Neutral", b?.let { e.nombre(it) } ?: "Visitante"), 1 - vm.sede) { vm.sede = 1 - it }
                Text("¿Qué se juega?", style = T.fuerte)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(e.selecciones.torneos.take(9)) { (k, n) -> Opcion(n, k == vm.torneo) { vm.torneo = k } } }
            } else if (a != null && b != null && !mismaLiga) {
                Text("¿Dónde se juega?", style = T.fuerte)
                Pestanas(listOf("En casa de ${e.nombre(a)}", "Neutral"), if (vm.sede == 0) 1 else 0) { vm.sede = 1 - it }
                Text(if (e.copas.conf(a, b) in e.copas.nacional) "Son del mismo país pero de divisiones distintas. Se predice como un partido de copa." else "Son de ligas distintas. Se comparan por lo que han hecho los clubes de cada país en copas internacionales.", style = T.nota, color = C.suave)
            } else Text("Elige dos clubes cualesquiera: de la misma liga, de países distintos o de los que juegan copas.", style = T.nota, color = C.suave)
            Boton("Predecir", Modifier.fillMaxWidth(), a != null && b != null) {
                if (vm.modoSeleccion) vm.ir(Ruta.Partido(Cruce(a!!, b!!, sede = vm.sede, torneo = vm.torneo))) else vm.ir(Ruta.Partido(if (mismaLiga) Cruce(a!!, b!!, e.ligaDe(a)!!.codigo) else Cruce(a!!, b!!, Torneo.AMISTOSO, sede = if (vm.sede == 0) 0 else 1)))
            }
            if (a == null && b == null) {
                Text("Para empezar", style = T.seccion)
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
    }
}

@Composable
fun Opcion(t: String, si: Boolean, bandera: String? = null, alTocar: () -> Unit) {
    val f = RoundedCornerShape(6.dp)
    Row(Modifier.heightIn(min = 44.dp).clip(f).background(if (si) C.tinta else C.hoja).border(1.5.dp, if (si) C.tinta else C.linea, f).tocar(Role.RadioButton, alTocar).semantics { selected = si }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (bandera != null) { Bandera(bandera, 20.dp); Spacer(Modifier.width(8.dp)) }
        Text(t, style = T.dorsal(18, FontWeight.Bold), color = if (si) C.hoja else C.tinta, maxLines = 1)
    }
}

@Composable
private fun Puesto(clave: String?, vacio: String, m: Modifier, alTocar: () -> Unit) {
    val e = LocalEstado.current
    Column(m.tocar(alTocar = alTocar).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (clave != null) Escudo(clave, 96.dp) else Box(Modifier.size(96.dp), Alignment.Center) { Icono(R.drawable.ic_juego, null, color = C.cal.copy(alpha = .75f), tam = 92.dp) }
        Spacer(Modifier.height(6.dp))
        Nombre(clave?.let { e.nombre(it) } ?: "Elegir ${vacio.lowercase()}", T.dorsal(24, FontWeight.Bold), if (clave == null) C.amarilla else C.cal, Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 28.dp), minimo = 16)
    }
}

@Composable
fun Elegir(vm: Modelo, lado: Int) {
    val e = LocalEstado.current; val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    val sel = lado >= 100 || (lado < 2 && vm.modoSeleccion)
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
            BarraArriba(when { lado == 0 -> "Equipo local"; lado == 1 -> "Equipo visitante"; lado == 2 -> "Tus equipos"; else -> "Cambiar selección" }, vm::volver) { if (lado == 2) TextButton(vm::volver) { Text("Listo", style = T.dorsal(20, FontWeight.Bold), color = C.amarilla) } }
            Row(Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp).fillMaxWidth().background(C.hoja, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Icono(R.drawable.ic_buscar, null, color = C.suave, tam = 20.dp); Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text(if (sel) "Buscar selección" else "Buscar equipo", color = C.suave)
                    BasicTextField(q, { q = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Buscar" }, textStyle = T.normal.copy(color = C.tinta), singleLine = true, cursorBrush = SolidColor(C.local))
                }
            }
        }
        if (!sel && q.isBlank()) LazyRow(contentPadding = PaddingValues(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { item { Opcion("Otros de copas", liga == COPAS) { liga = COPAS } }; items(ligas, key = { it.codigo }) { l -> Opcion(l.nombre, l.codigo == liga, e.paisDe(l).first) { liga = l.codigo } } }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            if (lista.isEmpty()) item { Vacio("Nadie con ese nombre", "Prueba con menos letras.") }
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
