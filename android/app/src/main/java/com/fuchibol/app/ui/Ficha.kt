package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.*
import com.fuchibol.app.vivo.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class Carga { TRAYENDO, SIN_RED, NO_ESTA, LISTA }

/** Trae la ficha mientras la pantalla está a la vista: cada 15 segundos en juego, cada minuto cuando pueden salir las alineaciones y una sola vez si ya terminó o falta mucho. */
@Composable
fun cargarFicha(p: Partido?, activo: Boolean, intento: Int): Pair<Carga, Ficha?> {
    val ctx = LocalContext.current; val dueno = LocalLifecycleOwner.current; val todas by Vivos.fichas.collectAsStateWithLifecycle()
    var fallo by remember(p?.local, p?.visita, p?.dia) { mutableStateOf(Carga.TRAYENDO) }
    LaunchedEffect(p?.local, p?.visita, p?.dia, activo, intento) {
        if (p == null || !activo) return@LaunchedEffect
        fallo = Carga.TRAYENDO
        dueno.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val f = try { Vivos.ficha(ctx, p).also { if (it == null) fallo = Carga.NO_ESTA } } catch (e: CancellationException) { throw e } catch (e: Exception) { fallo = Carga.SIN_RED; null }
                if (f != null && !p.jugado) Vivos.anotar(ctx, listOf(f.vivo))
                if (f?.vivo?.terminado == true || (p.jugado && f != null) || fallo == Carga.NO_ESTA) break
                if (f?.vivo?.estado == "pre" && f.vivo.inicio - System.currentTimeMillis() / 1000 > 2 * 3600) break
                delay(if (f?.vivo?.estado == "in") 15_000L else 60_000L)
            }
        }
    }
    val f = if (p == null || !activo) null else todas[Vivos.campana(p.local, p.visita, p.dia)]
    return (if (f != null) Carga.LISTA else fallo) to f
}

/** Lo que se ve mientras no hay ficha. */
@Composable
fun SinFicha(c: Carga, reintentar: () -> Unit) = Hoja {
    when (c) {
        Carga.TRAYENDO -> Esqueleto(5, dice = "Cargando el partido")
        Carga.SIN_RED -> { Text("No se pudo cargar el partido", style = T.cifra(24)); Text("Revisa tu conexión. Lo demás de esta pantalla no la necesita.", color = C.suave); Spacer(Modifier.height(12.dp)); BotonLinea("Intentar de nuevo", Modifier.fillMaxWidth(), R.drawable.ic_refrescar, alTocar = reintentar) }
        else -> { Text("Sin datos de este partido", style = T.cifra(24)); Text("La fuente no publicó jugadas ni estadísticas.", color = C.suave) }
    }
}

@Composable
fun LoImportante(e: Estado, p: Partido, f: Ficha) {
    val enJuego = !f.vivo.terminado; val l = if (enJuego) f.jugadas.asReversed() else f.jugadas
    if (enJuego) f.tanda?.let { Tanda(e, p, it) }
    Relato(e, p, l, enJuego)
    if (!enJuego) f.tanda?.let { Tanda(e, p, it) }
}

@Composable
private fun Relato(e: Estado, p: Partido, l: List<Jugada>, enJuego: Boolean) {
    Seccion("Lo más importante", if (enJuego && l.isNotEmpty()) "Más reciente primero" else null) {
        Bandos(p.local, p.visita)
        Spacer(Modifier.height(6.dp))
        if (l.none { it.clave != Clave.CORTE }) { Text(if (enJuego) "Sin jugadas destacadas por ahora." else "La fuente no publicó las jugadas de este partido.", color = C.suave, modifier = Modifier.padding(vertical = 8.dp)); return@Seccion }
        for (j in l) if (j.clave == Clave.CORTE) Corte(j) else Renglon(e, p, j)
    }
}

@Composable
private fun Corte(j: Jugada) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(true) { }, verticalAlignment = Alignment.CenterVertically) {
    Linea(Modifier.weight(1f)); Text(j.jugador + (j.van?.let { (a, b) -> "  $a-$b" } ?: ""), style = T.cifra(14), color = C.suave, modifier = Modifier.padding(horizontal = 12.dp)); Linea(Modifier.weight(1f))
}

/** El minuto va en el centro y cada equipo cuenta lo suyo de su lado, como en la planilla del árbitro. */
@Composable
private fun Renglon(e: Estado, p: Partido, j: Jugada) {
    val club = when (j.lado) { 0 -> e.nombre(p.local); 1 -> e.nombre(p.visita); else -> "" }
    val (titulo, nota) = contar(j); val gol = j.clave == Clave.GOL || j.clave == Clave.GOL_PENAL || j.clave == Clave.AUTOGOL
    val dicho = listOf(j.minuto, club, when (j.clave) { Clave.AMARILLA -> "tarjeta amarilla"; Clave.ROJA -> "tarjeta roja"; Clave.GOL -> "gol"; else -> "" }, titulo, nota, if (gol) j.van?.let { "van ${it.first} a ${it.second}" }.orEmpty() else "").filter { it.isNotBlank() }.joinToString(", ")
    val fondo = if (gol) C.hueco else Color.Transparent
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp).background(fondo, RoundedCornerShape(0.dp)).padding(vertical = if (gol) 9.dp else 6.dp).clearAndSetSemantics { contentDescription = dicho }, verticalAlignment = Alignment.CenterVertically) {
        @Composable fun lado(i: Int) = Row(Modifier.weight(1f).padding(horizontal = 6.dp), if (i == 0) Arrangement.End else Arrangement.Start, Alignment.CenterVertically) {
            if (j.lado != i && !(j.lado < 0 && i == 1)) return@Row
            val texto: @Composable RowScope.() -> Unit = {
                Column(Modifier.weight(1f, false), horizontalAlignment = if (i == 0) Alignment.End else Alignment.Start) {
                    val al = if (i == 0) TextAlign.End else TextAlign.Start
                    Text(titulo, style = if (gol) T.fuerte else T.medio, textAlign = al); if (nota.isNotEmpty()) Text(nota, style = T.chico, color = C.suave, textAlign = al)
                }
            }
            if (i == 0) { texto(); Spacer(Modifier.width(8.dp)); Marca(j) } else { Marca(j); Spacer(Modifier.width(8.dp)); texto() }
        }
        lado(0); Column(Modifier.width(50.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(j.minuto, style = T.cifra(if (j.minuto.length > 5) 12 else 14), color = C.suave, maxLines = 1, softWrap = false); if (gol) Van(j) }; lado(1)
    }
}

@Composable
private fun Van(j: Jugada) = Text(j.van?.let { "${it.first}-${it.second}" }.orEmpty(), style = T.cifra(22), maxLines = 1, softWrap = false)

/** Título y nota de una jugada, tal como se leen. */
fun contar(j: Jugada): Pair<String, String> {
    fun con(t: String) = if (j.jugador.isEmpty()) t to "" else j.jugador to t
    return when (j.clave) {
        Clave.GOL -> if (j.jugador.isEmpty()) "Gol" to "" else j.jugador to if (j.otro.isEmpty()) "" else "Asistencia de ${j.otro}"
        Clave.GOL_PENAL -> con("De penalti"); Clave.AUTOGOL -> con("Gol en contra"); Clave.GOL_ANULADO -> con("Gol anulado por el VAR" + if (j.nota.isEmpty()) "" else ". ${j.nota}"); Clave.FALLADO -> con("Falló el penalti")
        Clave.PENAL -> "Penalti a favor" to ""; Clave.SIN_PENAL -> "No es penalti" to "Lo revisó el VAR"
        Clave.AMARILLA -> con("").let { if (it.first.isEmpty()) "Amarilla" to "" else it }; Clave.ROJA -> con("").let { if (it.first.isEmpty()) "Roja" to "" else it }
        Clave.SEGUNDA -> con("Doble amarilla"); Clave.CAMBIO -> (if (j.jugador.isEmpty()) "Cambio" else "Entra ${j.jugador}") to if (j.otro.isEmpty()) "" else "Sale ${j.otro}" + if (j.nota.isEmpty()) "" else ", lesionado"
        Clave.CORTE -> j.jugador to ""
    }
}

@Composable
private fun Marca(j: Jugada) = Box(Modifier.width(22.dp), Alignment.Center) {
    @Composable fun tarjeta(c: Color, m: Modifier = Modifier) = Box(m.size(12.dp, 17.dp).background(c, RoundedCornerShape(2.dp)))
    when (j.clave) {
        Clave.GOL, Clave.GOL_PENAL -> Icono(R.drawable.ic_balon, null, color = C.tinta, tam = 21.dp)
        Clave.AUTOGOL, Clave.GOL_ANULADO, Clave.FALLADO -> Icono(R.drawable.ic_balon, null, color = C.mal, tam = 21.dp)
        Clave.PENAL, Clave.SIN_PENAL -> Icono(R.drawable.ic_balon, null, color = C.suave, tam = 21.dp)
        Clave.AMARILLA -> tarjeta(C.amarilla); Clave.ROJA -> tarjeta(C.mal)
        Clave.SEGUNDA -> Box(Modifier.size(18.dp, 20.dp)) { tarjeta(C.amarilla); tarjeta(C.mal, Modifier.align(Alignment.BottomEnd)) }
        Clave.CAMBIO -> Icono(R.drawable.ic_cambiar, null, color = C.suave, tam = 20.dp)
        Clave.CORTE -> {}
    }
}

@Composable
private fun Tanda(e: Estado, p: Partido, t: Pair<List<Cobro>, List<Cobro>>) = Seccion("Penales", "${t.first.count { it.entro }}-${t.second.count { it.entro }}") {
    for ((n, l) in listOf(e.nombre(p.local) to t.first, e.nombre(p.visita) to t.second)) {
        Text(n, style = T.fuerte); Spacer(Modifier.height(4.dp))
        for ((i, x) in l.withIndex()) Row(Modifier.padding(vertical = 2.dp).semantics(true) { }) { Text("${i + 1}", style = T.cifra(13), color = C.suave, modifier = Modifier.width(24.dp)); Text(x.jugador, modifier = Modifier.weight(1f)); Text(if (x.entro) "Gol" else "Falló", style = T.fuerte, color = if (x.entro) C.bien else C.mal) }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun Estadisticas(e: Estado, p: Partido, f: Ficha) {
    if (f.datos.isEmpty()) { Hoja { Text(if (f.vivo.terminado) "La fuente no publicó estadísticas de este partido." else "Las estadísticas aparecen unos minutos después de empezar.", color = C.suave) }; return }
    f.datos.groupBy { it.grupo }.entries.forEachIndexed { i, (g, l) ->
        Seccion(g) {
            if (i == 0) { Bandos(p.local, p.visita); Spacer(Modifier.height(6.dp)) }
            for (d in l) Comparado(e, p, d)
        }
    }
}

@Composable
private fun Comparado(e: Estado, p: Partido, d: Dato) {
    fun t(x: Double) = "${x.roundToInt()}" + if (d.porcentaje) "%" else ""
    Enfrentado(d.nombre, d.local, d.visita, t(d.local), t(d.visita), dice = "${d.nombre}: ${e.nombre(p.local)} ${t(d.local)}, ${e.nombre(p.visita)} ${t(d.visita)}")
}
