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
import androidx.compose.ui.draw.clip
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
private fun Emblema(bandera: String?, ancho: Dp) = Box(Modifier.width(ancho), Alignment.Center) { if (bandera != null) Bandera(bandera, ancho) else Icono(R.drawable.ic_copa, null, color = C.suave, tam = ancho) }

/** Lo que se está viendo en Tablas. Al tocarlo se abre el menú para buscar otra. */
@Composable
fun SelectorTabla(vm: Modelo, d: Destino) {
    val f = RoundedCornerShape(6.dp)
    Row(Modifier.padding(16.dp, 0.dp, 16.dp, 10.dp).fillMaxWidth().clip(f).background(C.hoja).tocar { vm.ir(Ruta.BuscarTabla) }.semantics(true) { contentDescription = "${d.nombre}, ${d.lugar}. Buscar otra tabla" }.heightIn(min = 54.dp).padding(12.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Emblema(d.bandera, 28.dp); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.nombre, style = T.dorsal(22, FontWeight.Bold), color = C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(d.lugar, style = T.chico, color = C.suave, maxLines = 1)
        }
        Icono(R.drawable.ic_buscar, null, color = C.local, tam = 22.dp); Spacer(Modifier.width(6.dp)); Text("Buscar", style = T.dorsal(18, FontWeight.Bold), color = C.local)
    }
}

@Composable
fun BuscarTabla(vm: Modelo) {
    val e = LocalEstado.current; val b = remember(e) { Buscador(e) }; val mias by vm.repo.gustos.tablas.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }; val abiertos = remember { mutableStateListOf<String>() }
    val hallado = remember(q, b) { b.buscar(q) }
    fun abrir(k: String) { if (vm.liga != k) { vm.liga = k; vm.vista = 0 }; vm.volver() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().cancha().statusBarsPadding()) {
            BarraArriba("Buscar tabla", vm::volver)
            CampoBuscar(q, "Liga, copa, país o equipo") { q = it }
        }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            if (q.isNotBlank()) {
                if (hallado.isEmpty()) item { Vacio("No encontré esa tabla", "Prueba con el país o con un equipo que la juegue.") }
                items(hallado, key = { it.codigo }) { FilaDestino(it, it.codigo in mias, it.codigo == vm.liga, vm) { abrir(it.codigo) } }
                return@LazyColumn
            }
            val m = b.todas.filter { it.codigo in mias }
            item { Titulo("Tus tablas") }
            if (m.isEmpty()) item { Text("Toca la estrella de una liga o copa y te queda a la mano aquí y arriba de Tablas.", style = T.nota, color = C.suave, modifier = Modifier.padding(16.dp, 0.dp, 16.dp, 8.dp)) }
            items(m, key = { "m" + it.codigo }) { FilaDestino(it, true, it.codigo == vm.liga, vm) { abrir(it.codigo) } }
            item { Titulo("Todas") }
            for (g in b.grupos) {
                val si = g.lugar in abiertos
                item(key = "g" + g.lugar) {
                    Row(Modifier.fillMaxWidth().background(C.hoja).tocar { if (si) abiertos -= g.lugar else abiertos += g.lugar }.semantics(true) { stateDescription = if (si) "Abierto" else "Cerrado" }.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Emblema(g.bandera, 28.dp); Spacer(Modifier.width(14.dp)); Text(g.lugar, style = T.fuerte, modifier = Modifier.weight(1f))
                        Text(if (g.tablas.size == 1) "1 tabla" else "${g.tablas.size} tablas", style = T.chico, color = C.suave); Spacer(Modifier.width(8.dp)); Icono(R.drawable.ic_abajo, null, Modifier.rotate(if (si) 180f else 0f), C.suave, 22.dp)
                    }
                    Linea()
                }
                if (si) items(g.tablas, key = { "t" + it.codigo }) { FilaDestino(it, it.codigo in mias, it.codigo == vm.liga, vm, dentro = true) { abrir(it.codigo) } }
            }
        }
    }
}

@Composable
private fun Titulo(t: String) = Text(t, style = T.seccion, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp).semantics { heading() })

@Composable
private fun FilaDestino(d: Destino, mia: Boolean, actual: Boolean, vm: Modelo, dentro: Boolean = false, alTocar: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(C.hoja).tocar(alTocar = alTocar).heightIn(min = 56.dp).padding(start = if (dentro) 58.dp else 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!dentro) { Emblema(d.bandera, 28.dp); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(d.nombre, style = if (actual) T.fuerte else T.medio, color = if (actual) C.local else C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!dentro) Text(d.lugar + (d.por?.let { " · juega $it" } ?: ""), style = T.chico, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BotonIcono(if (mia) R.drawable.ic_estrella_llena else R.drawable.ic_estrella, if (mia) "Quitar ${d.nombre} de tus tablas" else "Agregar ${d.nombre} a tus tablas", if (mia) C.local else C.suave) { vm.repo.gustos.alternarTabla(d.codigo) }
    }
    Linea()
}

/** Campo de búsqueda de las pantallas de elegir. */
@Composable
fun CampoBuscar(q: String, pista: String, cambiar: (String) -> Unit) {
    Row(Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp).fillMaxWidth().background(C.hoja, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Icono(R.drawable.ic_buscar, null, color = C.suave, tam = 20.dp); Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) Text(pista, color = C.suave)
            BasicTextField(q, cambiar, Modifier.fillMaxWidth().semantics { contentDescription = "Buscar" }, textStyle = T.normal.copy(color = C.tinta), singleLine = true, cursorBrush = SolidColor(C.local))
        }
    }
}
