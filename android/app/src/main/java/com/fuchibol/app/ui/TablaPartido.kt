package com.fuchibol.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Lo que se muestra de la competición de un partido: las tablas donde están sus equipos o, si no hay, la ronda que se juega. */
private class Vista(val tablas: List<Pair<String, List<Fila>>>, val viva: Movida, val puestos: Puestos?, val formas: Map<String, List<Char>>, val ronda: Ronda?, val nota: String?)

private fun vista(e: Estado, c: Cruce, p: Partido?, van: List<Parcial>): Vista {
    val div = c.div!!; val suyos = setOf(c.local, c.visita); val k = p?.copa
    if (k != null) {
        val deEdicion = van.filter { it.partido.copa?.edicion == k.edicion && deTabla(it.partido) }; val base = campana(e, div, k.edicion); val x = if (deEdicion.isEmpty()) base else campana(e, div, k.edicion, deEdicion)
        val js = e.partidos.filter { it.div == div && it.copa!!.edicion == k.edicion && it.jugado }.map { Jugado(div, it.dia, it.local, it.visita, it.gl!!, it.gv!!, 0, 0) }
        if (!deTabla(p)) return Vista(emptyList(), Movida(), null, emptyMap(), base.rondas.firstOrNull { it.etapa == k.etapa }, null)
        return Vista(x.grupos.filter { g -> g.filas.any { it.clave in suyos } }.ifEmpty { x.grupos }.map { it.nombre to it.filas }, movida(base.grupos.map { it.filas }, x.grupos.map { it.filas }, deEdicion), x.puestos, formas(js), null, null)
    }
    val base = tabla(e, div); val x = if (van.isEmpty()) base else tabla(e, div, van); val todas = zonas(div, x.filas); val l = e.ligas.getValue(div)
    val nota = when {
        p != null && !p.jugado && x.hasta != null && !l.torneosCortos && l.temporada(p.dia) != l.temporada(x.hasta) -> "Así quedó la temporada anterior. La tabla nueva empieza con el primer partido."
        x.soloRegular -> "Así terminó la fase regular. La fase final no suma en esta tabla."
        x.hasta != null && LocalDate.now().toEpochDay() - x.hasta > 14 -> "Resultados hasta el ${fechaLarga(x.hasta)}."
        p?.jugado == true -> "Posiciones de hoy, no las del día del partido."
        else -> null
    }
    return Vista(todas.filter { (_, fs) -> fs.any { it.clave in suyos } }.ifEmpty { todas }.map { it.key to it.value }, movida(zonas(div, base.filas).values.toList(), todas.values.toList(), if (x.soloRegular) emptyList() else van), Puestos.liga(div, x.hasta), formas(base.jugados), null, nota)
}

/** La pestaña de posiciones de un partido, con sus dos equipos resaltados y los parciales de los demás. */
@Composable
internal fun TablaDelPartido(vm: Modelo, e: Estado, c: Cruce, p: Partido?) {
    val div = c.div!!; val van = parcialesDe(e, div); val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    val v by produceState<Vista?>(null, e, c, van) { value = withContext(Dispatchers.Default) { vista(e, c, p, van) } }
    val x = v ?: run { Esqueleto(8, dice = "Cargando la tabla"); return }
    if (x.viva.parciales.isNotEmpty()) NotaViva(x.viva) else if (x.nota != null) Nota(x.nota)
    for ((nombre, filas) in x.tablas) {
        CabezaTabla(nombre, vm)
        filas.forEachIndexed { i, f ->
            FilaPuesto(i + 1, f, vm.tablaCompleta, x.formas[f.clave].orEmpty(), f.clave == c.local || f.clave == c.visita, x.puestos?.de(i + 1), x.viva.movio[f.clave], x.viva.parciales[f.clave]) { vm.ir(Ruta.Equipo(f.clave)) }
            if (i < filas.lastIndex) Linea(Modifier.padding(start = 46.dp))
        }
    }
    x.ronda?.let { r -> Titulo(r.nombre); r.llaves.sortedByDescending { l -> l.partidos.any { it == p } }.forEachIndexed { i, l -> if (i > 0) Linea(Modifier.padding(start = MARGEN)); FilaLlave(l, fav) { q -> if (q != p) vm.ir(Ruta.Partido(q.cruce(e))) } } }
    if (x.tablas.isNotEmpty()) x.puestos?.let { Leyenda(it) }
    Hoja { BotonLinea("Ver toda la competición", Modifier.fillMaxWidth()) { vm.abrirTabla(div, p?.copa?.edicion) } }
}
