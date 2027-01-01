package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.juego.*

/** Bandera del país, o una copa cuando el torneo es de varios. */
@Composable
internal fun Emblema(bandera: String?, ancho: Dp) = Box(Modifier.width(ancho), Alignment.Center) { if (bandera != null) Bandera(bandera, ancho) else Icono(R.drawable.ic_copa, null, tam = ancho) }

/** Lo que se está viendo en Tablas. Al tocarlo se abre el menú para buscar otra. */
@Composable
fun SelectorTabla(vm: Modelo, d: Destino) = Selector(d.nombre, d.lugar, d.bandera, "${d.nombre}, ${d.lugar}. Buscar otra competición") { vm.ir(Ruta.BuscarTabla) }

/** Lo elegido, grande y con una flecha: al tocarlo se cambia. */
@Composable
fun Selector(nombre: String, lugar: String?, bandera: String?, descripcion: String, alTocar: () -> Unit) {
    Row(Modifier.fillMaxWidth().tocar(alTocar = alTocar).semantics(true) { contentDescription = descripcion }.heightIn(min = 64.dp).padding(MARGEN, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Emblema(bandera, 38.dp); Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f, false)) { Nombre(nombre, T.pantalla, C.tinta, lineas = 1, minimo = 20, centro = false); if (lugar != null) Text(lugar, style = T.nota, color = C.suave, maxLines = 1) }
        Spacer(Modifier.width(4.dp)); Icono(R.drawable.ic_abajo, null, color = C.suave)
    }
}

@Composable
fun BuscarTabla(vm: Modelo) {
    val e = LocalEstado.current; val b = remember(e) { Buscador(e) }; val mias by vm.repo.gustos.tablas.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }; val abiertos = remember { mutableStateListOf<String>() }
    val hallado = remember(q, b) { b.buscar(q) }
    fun abrir(k: String) { if (vm.liga != k) { vm.liga = k; vm.vista = 0 }; vm.volver() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            BarraArriba("Buscar competición", vm::volver)
            CampoBuscar(q, "Liga, copa, país o equipo") { q = it }
        }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            if (q.isNotBlank()) {
                if (hallado.isEmpty()) item { Vacio("Sin resultados", "Busca por país o por un equipo que la juegue.") }
                filas(hallado, { it.codigo }, sangria = 58.dp) { _, it -> FilaDestino(it, it.codigo in mias, it.codigo == vm.liga, vm) { abrir(it.codigo) } }
                return@LazyColumn
            }
            val m = b.todas.filter { it.codigo in mias }
            item(key = "fav") { Titulo("Favoritas") }
            if (m.isEmpty()) item { Text("Marca con la estrella las ligas y copas que quieras tener aquí.", style = T.nota, color = C.suave, modifier = Modifier.padding(MARGEN, 0.dp, MARGEN, 8.dp)) }
            filas(m, { "m" + it.codigo }, sangria = 58.dp) { _, it -> FilaDestino(it, true, it.codigo == vm.liga, vm) { abrir(it.codigo) } }
            item { Titulo("Todas") }
            for ((n, g) in b.grupos.withIndex()) {
                val si = g.lugar in abiertos; val fin = n == b.grupos.lastIndex
                item(key = "g" + g.lugar) { Tarjeta {
                    Row(Modifier.fillMaxWidth().tocar { if (si) abiertos -= g.lugar else abiertos += g.lugar }.semantics(true) { stateDescription = if (si) "Abierto" else "Cerrado" }.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Emblema(g.bandera, 26.dp); Spacer(Modifier.width(16.dp)); Text(g.lugar, style = T.fuerte, modifier = Modifier.weight(1f))
                        Text(if (g.tablas.size == 1) "1 competición" else "${g.tablas.size} competiciones", style = T.chico, color = C.suave); Spacer(Modifier.width(8.dp)); Icono(R.drawable.ic_abajo, null, Modifier.rotate(if (si) 180f else 0f), C.suave, 22.dp)
                    }
                    if (!fin || si) Linea(Modifier.padding(start = 58.dp))
                } }
                if (si) filas(g.tablas, { "t" + it.codigo }, queda = !fin, sangria = 58.dp) { _, it -> FilaDestino(it, it.codigo in mias, it.codigo == vm.liga, vm, dentro = true) { abrir(it.codigo) } }
            }
        }
    }
}

@Composable
private fun FilaDestino(d: Destino, mia: Boolean, actual: Boolean, vm: Modelo, dentro: Boolean = false, alTocar: () -> Unit) {
    Row(Modifier.fillMaxWidth().tocar(alTocar = alTocar).heightIn(min = 56.dp).padding(start = if (dentro) 58.dp else 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!dentro) { Emblema(d.bandera, 26.dp); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            Text(d.nombre, style = if (actual) T.fuerte.copy(fontWeight = FontWeight.Bold) else T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!dentro) Text(d.lugar + (d.por?.let { " · juega $it" } ?: ""), style = T.chico, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BotonIcono(if (mia) R.drawable.ic_estrella_llena else R.drawable.ic_estrella, if (mia) "Quitar ${d.nombre} de tus favoritas" else "Agregar ${d.nombre} a tus favoritas", if (mia) C.tinta else C.suave) { vm.repo.gustos.alternarTabla(d.codigo) }
    }
}

/** Campo de búsqueda de las pantallas de elegir. */
@Composable
fun CampoBuscar(q: String, pista: String, margen: Dp = MARGEN, cambiar: (String) -> Unit) {
    Row(Modifier.padding(margen, 0.dp, margen, 12.dp).fillMaxWidth().background(C.hueco, ESQUINA).padding(horizontal = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Icono(R.drawable.ic_buscar, null, color = C.suave, tam = 20.dp); Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) Text(pista, color = C.suave)
            BasicTextField(q, cambiar, Modifier.fillMaxWidth().semantics { contentDescription = "Buscar" }, textStyle = T.normal.copy(color = C.tinta), singleLine = true, cursorBrush = SolidColor(C.tinta))
        }
    }
}
