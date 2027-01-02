package com.fuchibol.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
    var minuto by remember(cruce) { mutableIntStateOf(0) }; var ga by remember(cruce) { mutableIntStateOf(0) }; var gb by remember(cruce) { mutableIntStateOf(0) }; var fijo by remember(cruce) { mutableStateOf<Pair<Int, Int>?>(null) }
    val arranque = Arranque(minuto, if (minuto > 0) ga else 0, if (minuto > 0) gb else 0, fijo)
    Column(Modifier.fillMaxSize()) { Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Pizarra { ConColoresSi(a, b) { Column(Modifier.cuadricula().padding(MARGEN, 16.dp, MARGEN, 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Puesto(a, "Local", Modifier.weight(1f)) { vm.ir(Ruta.Elegir(0)) }
                Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (r != null) { Text("${r.marcador.local}-${r.marcador.visita}", style = T.cifra(44)); Text("Pronóstico", style = T.chico, color = C.suave, maxLines = 1, softWrap = false) }
                    BotonIcono(R.drawable.ic_cambiar, "Intercambiar equipos") { vm.local = b; vm.visita = a; vm.sede = -vm.sede }
                }
                Puesto(b, "Visitante", Modifier.weight(1f)) { vm.ir(Ruta.Elegir(1)) }
            }
            if (r != null && cruce != null) {
                Spacer(Modifier.height(14.dp)); Bloques(cruce.local, cruce.visita, if (minuto == 0) r.p else enMinuto(r, minuto, ga, gb))
                Spacer(Modifier.height(10.dp)); Text(if (minuto == 0) titular(e, r) else "Así queda si van $ga-$gb al minuto $minuto.", style = T.fuerte)
            }
        } } }
        Column(Modifier.padding(MARGEN, 18.dp, MARGEN, 2.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Segmentos(listOf("Clubes", "Selecciones"), if (vm.modoSeleccion) 1 else 0) { if ((it == 1) != vm.modoSeleccion) { vm.modoSeleccion = it == 1; vm.local = null; vm.visita = null; vm.sede = 0 } }
            if (vm.modoSeleccion) {
                Text("Sede", style = T.fuerte, modifier = Modifier.padding(top = 6.dp))
                Segmentos(listOf(a?.let { e.nombre(it) } ?: "Local", "Neutral", b?.let { e.nombre(it) } ?: "Visitante"), 1 - vm.sede) { vm.sede = 1 - it }
                Text("Competencia", style = T.fuerte, modifier = Modifier.padding(top = 6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(e.selecciones.torneos.take(9)) { (k, n) -> Opcion(n, k == vm.torneo) { vm.torneo = k } } }
            } else if (a != null && b != null && !mismaLiga) {
                Text("Sede", style = T.fuerte, modifier = Modifier.padding(top = 6.dp))
                Segmentos(listOf("En casa de ${e.nombre(a)}", "Neutral"), if (vm.sede == 0) 1 else 0) { vm.sede = 1 - it }
                Text(if (e.copas.conf(a, b) in e.copas.nacional) "Son del mismo país pero de divisiones distintas. Se predice como un partido de copa." else "Son de ligas distintas. Se comparan por lo que han hecho los clubes de cada país en copas internacionales.", style = T.nota, color = C.suave)
            } else if (a == null || b == null) Text(if (a == null && b == null) "Elige dos clubes, de la misma liga o de ligas distintas." else "Falta elegir el otro equipo.", style = T.nota, color = C.suave)
        }
        if (r != null && cruce != null) ConColores(cruce.local, cruce.visita) { key(cruce) {
            Seccion("Cómo empieza", if (minuto == 0) "Desde el minuto 0" else "Minuto $minuto") {
                Slider(minuto.toFloat(), { minuto = (it / 5).toInt() * 5; if (minuto == 0) { ga = 0; gb = 0 } }, Modifier.semantics { contentDescription = "Minuto de inicio" }, valueRange = 0f..85f, steps = 16, colors = SliderDefaults.colors(thumbColor = C.acento, activeTrackColor = C.acento, inactiveTrackColor = C.hueco, activeTickColor = C.sobreAcento.copy(alpha = .5f), inactiveTickColor = C.suave.copy(alpha = .5f)))
                if (minuto > 0) { Spacer(Modifier.height(8.dp)); Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) { Pasos(e.nombre(r.local), ga) { ga = it; fijo = null }; Pasos(e.nombre(r.visita), gb) { gb = it; fijo = null } } }
                else Text("Mueve la barra para empezar con el partido avanzado y un marcador puesto.", style = T.nota, color = C.suave)
            }
            Fijar(e, r, arranque, fijo) { fijo = it }
        } }
        if (a == null && b == null) {
            Titulo("Para empezar")
            val ideas = if (vm.modoSeleccion) listOf("Colombia" to "Argentina", "Brazil" to "France", "Spain" to "England", "Mexico" to "United States")
            else listOf("COL|Millonarios" to "COL|Atletico Nacional", "ESP|Real Madrid" to "ESP|Barcelona", "ENG|Arsenal" to "BRA|Flamengo RJ", "ARG|Boca Juniors" to "ARG|River Plate")
            ideas.forEachIndexed { i, (x, y) ->
                if (i > 0) Linea(Modifier.padding(horizontal = MARGEN))
                Row(Modifier.fillMaxWidth().tocar { vm.local = x; vm.visita = y; vm.sede = 0; vm.repo.gustos.registrarReciente(x); vm.repo.gustos.registrarReciente(y) }.padding(MARGEN, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(e.nombre(x), style = T.medio, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Escudo(x, 28.dp)
                    Spacer(Modifier.width(16.dp)); Escudo(y, 28.dp); Spacer(Modifier.width(8.dp)); Text(e.nombre(y), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
    if (r != null && cruce != null) { Linea(); Row(Modifier.padding(MARGEN, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { BotonLinea("Ver análisis", Modifier.weight(1f)) { vm.ir(Ruta.Partido(cruce)) }; Boton(fijo?.let { "Simular ${it.first}-${it.second}" } ?: "Simular", Modifier.weight(1.4f)) { vm.ir(Ruta.Jugar(cruce, arranque)) } } }
    }
}

/** La persona elige cómo termina: ve qué tan probable es y, si quiere, lo simula con ese final. */
@Composable
private fun Fijar(e: Estado, r: Prediccion, d: Arranque, fijo: Pair<Int, Int>?, fijar: (Pair<Int, Int>?) -> Unit) {
    var x by remember(d.a) { mutableIntStateOf(maxOf(d.a, r.marcador.local)) }; var y by remember(d.b) { mutableIntStateOf(maxOf(d.b, r.marcador.visita)) }
    Seccion("Fijar el marcador final") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) { Pasos(e.nombre(r.local), x) { x = maxOf(d.a, it); if (fijo != null) fijar(x to y) }; Pasos(e.nombre(r.visita), y) { y = maxOf(d.b, it); if (fijo != null) fijar(x to y) } }
        Spacer(Modifier.height(12.dp)); val p = if (d.minuto == 0) r.matriz[x][y] else loQueFalta(r, d.minuto, d.a, d.b)[x - d.a][y - d.b]
        Row(verticalAlignment = Alignment.CenterVertically) { Text(pct(p), style = T.cifra(34)); Spacer(Modifier.width(12.dp)); Text("de probabilidad de terminar $x-$y." + if (d.minuto == 0) { val n = 1 + r.matriz.sumOf { f -> f.count { it > p } }; " Es el ${if (n == 1) "marcador más probable" else "$n.º más probable"}." } else "", style = T.nota, color = C.suave) }
        Spacer(Modifier.height(12.dp)); BotonLinea(if (fijo != null) "Dejar que lo decida el modelo" else "Fijar el $x-$y", Modifier.fillMaxWidth()) { fijar(if (fijo != null) null else x to y) }
    }
}

/** Colores de los equipos solo cuando ya están los dos. */
@Composable
private fun ConColoresSi(a: String?, b: String?, contenido: @Composable () -> Unit) = if (a != null && b != null) ConColores(a, b, contenido) else contenido()

@Composable
private fun Puesto(clave: String?, vacio: String, m: Modifier, alTocar: () -> Unit) {
    val e = LocalEstado.current
    Column(m.clip(ESQUINA).tocar(alTocar = alTocar).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (clave != null) Escudo(clave, 76.dp) else Box(Modifier.size(76.dp).background(C.fondo, CircleShape).border(1.5.dp, C.suave, CircleShape), Alignment.Center) { Text("+", style = T.cifra(28, FontWeight.Normal), color = C.suave) }
        Spacer(Modifier.height(10.dp))
        Nombre(clave?.let { e.nombre(it) } ?: "Elegir ${vacio.lowercase()}", T.cifra(20), if (clave == null) C.suave else C.tinta, Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 26.dp), minimo = 14)
    }
}

@Composable
fun Elegir(vm: Modelo, lado: Int) {
    val e = LocalEstado.current
    val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    val recientes by vm.repo.gustos.recientes.collectAsStateWithLifecycle()
    // Sin rememberSaveable: al reabrir el selector se vuelve a las secciones (no a la búsqueda anterior).
    var q by remember { mutableStateOf("") }
    val sel = (lado >= 100 && vm.propioSel) || (lado < 2 && vm.modoSeleccion)
    val otro = if (lado == 0) vm.visita else if (lado == 1) vm.local else null
    // La liga es un acceso secundario: vacío = todas (secciones). No se preselecciona ninguna.
    var ligaFiltro by remember { mutableStateOf("") }
    val ligas = remember(e) { e.ligas.values.filter { it.ultima != null }.sortedWith(compareBy({ Estado.orden(it.codigo) }, { it.pais }, { it.nivel })) }
    val selecciones = remember(e) { e.selecciones.equipos.values.filter { e.selecciones.ultima - it.ultimo < 900 }.sortedBy { normal(it.nombre) }.map { it.clave } }
    val catalogo = remember(e, sel, lado) {
        (if (sel) selecciones else (if (lado == 2 || lado == 3) selecciones else emptyList()) + ligas.flatMap { l -> e.plantel(l.codigo) } + e.soloCopas)
            .distinct().sortedWith(compareBy({ normal(e.nombre(it)) }, { it }))
    }
    val enCatalogo = remember(catalogo) { catalogo.toSet() }
    val duplicados = remember(e, catalogo) { nombresDuplicados(e, catalogo) }
    val recientesValidos = remember(recientes, enCatalogo) { recientes.filter { it in enCatalogo }.take(10) }
    val favoritosValidos = remember(fav, enCatalogo, e) { fav.filter { it in enCatalogo }.sortedBy { normal(e.nombre(it)) } }
    // Si el rival ya está puesto y es un club, se ofrece su liga como sugerencia (local y visitante).
    val ligaRival = remember(e, otro, sel) { if (sel) null else otro?.let { e.ligaDe(it) } }
    // La sugerencia no ofrece al propio rival: elegirlo borraría el otro lado del cruce.
    val sugeridos = remember(e, ligaRival, otro) { ligaRival?.let { e.plantel(it.codigo) }.orEmpty().filter { it != otro } }
    val texto = normal(q.trim())
    val busqueda = remember(texto, catalogo) {
        if (texto.isEmpty()) emptyList()
        else catalogo.filter { texto in normal(e.nombre(it)) || texto in normal(it.substringAfter('|')) }
    }
    val liga = ligaFiltro.ifEmpty { null }
    val deLiga = remember(liga, e) {
        when {
            liga == null -> emptyList()
            liga == COPAS -> e.soloCopas
            else -> e.ligas[liga]?.let { e.plantel(it.codigo) }.orEmpty()
        }
    }
    fun elegir(k: String) { if (lado == 3) { vm.repo.gustos.registrarReciente(k); vm.ir(Ruta.Equipo(k)); return }; vm.elegir(lado, k); if (lado != 2) vm.volver() }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            BarraArriba(when { lado == 0 -> "Equipo local"; lado == 1 -> "Equipo visitante"; lado == 2 -> "Tus equipos"; lado == 3 -> "Buscar equipo"; else -> "Cambiar equipo" }, vm::volver) { if (lado == 2) TextButton(vm::volver) { Text("Listo", style = T.cifra(15)) } }
            CampoBuscar(q, if (lado == 2 || lado == 3) "Club o selección" else if (sel) "Buscar selección" else "Buscar en todas las ligas") { q = it }
        }
        if (!sel && q.isBlank()) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = MARGEN).padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Opcion("Todas las ligas", liga == null) { ligaFiltro = "" }
            Opcion("Otros de copas", liga == COPAS) { ligaFiltro = COPAS }
            for (l in ligas) Opcion(l.nombre, liga == l.codigo, e.paisDe(l).first) { ligaFiltro = l.codigo }
        }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            if (q.isNotBlank()) {
                if (busqueda.isEmpty()) item(key = "sin-resultados") { Vacio("Sin resultados", "Prueba con otro nombre.") }
                else seccionEquipos("Resultados", busqueda, null, e, lado, fav, duplicados) { elegir(it) }
                return@LazyColumn
            }
            if (!sel && liga != null) {
                val titulo = if (liga == COPAS) "Otros de copas" else e.ligas[liga]?.let { e.nombreLiga(it) } ?: ""
                seccionEquipos(titulo, deLiga, null, e, lado, fav, duplicados) { elegir(it) }
                return@LazyColumn
            }
            seccionEquipos("Recientes", recientesValidos, "Los equipos que elijas aparecerán aquí.", e, lado, fav, duplicados) { elegir(it) }
            seccionEquipos("Favoritos", favoritosValidos, "Marca equipos con la estrella para verlos primero.", e, lado, fav, duplicados) { elegir(it) }
            if (ligaRival != null && sugeridos.isNotEmpty()) seccionEquipos("Sugerencia: ${e.nombreLiga(ligaRival)}", sugeridos, null, e, lado, fav, duplicados) { elegir(it) }
            seccionEquipos("Todos", catalogo, null, e, lado, fav, duplicados) { elegir(it) }
        }
    }
}

/** Una sección del selector: cabecera, texto si está vacía y filas de equipos. */
private fun LazyListScope.seccionEquipos(
    titulo: String, claves: List<String>, vacio: String?, e: Estado, lado: Int, favoritos: Set<String>, duplicados: Set<String>, alElegir: (String) -> Unit,
) {
    item(key = "cab-$titulo") { TituloSeccion(titulo) }
    if (claves.isEmpty()) {
        if (vacio != null) item(key = "vacio-$titulo") { Text(vacio, style = T.nota, color = C.suave, modifier = Modifier.padding(horizontal = MARGEN).padding(bottom = 6.dp)) }
        return
    }
    filas(claves, { "$titulo|$it" }, sangria = 62.dp) { _, k -> FilaEquipo(e, k, lado, k in favoritos, duplicados) { alElegir(k) } }
}

@Composable
private fun TituloSeccion(texto: String) {
    Titulo(texto)
}

@Composable
private fun FilaEquipo(e: Estado, clave: String, lado: Int, favorito: Boolean, duplicados: Set<String>, alTocar: () -> Unit) {
    val accion = when {
        lado == 3 -> "Ver"
        lado != 2 -> "Elegir"
        favorito -> "Quitar de favoritos"
        else -> "Agregar a favoritos"
    }
    val desc = descripcionEquipo(e, clave, duplicados, accion)
    Row(
        Modifier.fillMaxWidth().tocar(Role.Button) { alTocar() }
            .semantics(true) { contentDescription = desc }.padding(16.dp, 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Escudo(clave, 34.dp); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.nombre(clave), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (e.esSeleccion(clave)) "Selección" else e.lugar(clave), style = T.chico, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (lado == 2) Icono(if (favorito) R.drawable.ic_estrella_llena else R.drawable.ic_estrella, if (favorito) "Elegido" else "Sin elegir", color = if (favorito) C.tinta else C.suave)
    }
}
