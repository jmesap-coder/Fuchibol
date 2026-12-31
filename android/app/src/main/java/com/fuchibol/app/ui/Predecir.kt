package com.fuchibol.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
                        Row(Modifier.fillMaxWidth().tocar { vm.local = x; vm.visita = y; vm.sede = 0; vm.repo.gustos.registrarReciente(x); vm.repo.gustos.registrarReciente(y) }.padding(14.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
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
    val catalogo = remember(e, sel) {
        (if (sel) selecciones else ligas.flatMap { l -> e.plantel(l.codigo) } + e.soloCopas)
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
    fun elegir(k: String) { vm.elegir(lado, k); if (lado != 2) vm.volver() }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().cancha().statusBarsPadding()) {
            BarraArriba(when { lado == 0 -> "Equipo local"; lado == 1 -> "Equipo visitante"; lado == 2 -> "Tus equipos"; else -> "Cambiar equipo" }, vm::volver) { if (lado == 2) TextButton(vm::volver) { Text("Listo", style = T.cifra(15), color = C.cal) } }
            CampoBuscar(q, if (sel) "Buscar selección" else "Buscar en todas las ligas") { q = it }
        }
        if (!sel && q.isBlank()) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(vertical = 10.dp),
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
        if (vacio != null) item(key = "vacio-$titulo") { Text(vacio, style = T.nota, color = C.suave, modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp)) }
        return
    }
    items(claves, key = { "$titulo|$it" }) { k ->
        FilaEquipo(e, k, lado, k in favoritos, duplicados) { alElegir(k) }
        Linea()
    }
}

@Composable
private fun TituloSeccion(texto: String) {
    Text(texto, style = T.seccion, modifier = Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 8.dp).semantics { heading() })
}

@Composable
private fun FilaEquipo(e: Estado, clave: String, lado: Int, favorito: Boolean, duplicados: Set<String>, alTocar: () -> Unit) {
    val accion = when {
        lado != 2 -> "Elegir"
        favorito -> "Quitar de favoritos"
        else -> "Agregar a favoritos"
    }
    val desc = descripcionEquipo(e, clave, duplicados, accion)
    Row(
        Modifier.fillMaxWidth().background(C.hoja).tocar(Role.Button) { alTocar() }
            .semantics(true) { contentDescription = desc }.padding(16.dp, 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Escudo(clave, 34.dp); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.nombre(clave), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (e.esSeleccion(clave)) "Selección" else e.lugar(clave), style = T.chico, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (lado == 2) Icono(if (favorito) R.drawable.ic_estrella_llena else R.drawable.ic_estrella, if (favorito) "Elegido" else "Sin elegir", color = if (favorito) C.local else C.suave)
    }
}
