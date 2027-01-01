package com.fuchibol.app.ui

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.motor.*
import com.fuchibol.app.vivo.Vivos
import java.time.LocalDate

@Composable
fun PantallaPartido(vm: Modelo, c: Cruce) {
    val e = LocalEstado.current; val ctx = LocalContext.current
    val p = c.partido?.let { e.buscar(it) }; val jugado = p?.jugado == true
    // Saltar a la lista de partidos de la fecha del detalle: solo si esa fecha existe en el calendario de Inicio.
    val fechaPartido = p?.fechaLocal(ZONA)?.takeIf { enRangoCalendario(it, LocalDate.now()) }
    val registro = remember(e, c) { p?.let { x -> e.registros.firstOrNull { it.partido == x } } }
    val r = remember(e, c) { predecir(e, c) }
    // relato y estadísticas, de partidos que ya empezaron; alineaciones y cuotas, desde una semana antes. Solo en ligas que la fuente cubre
    val ahora = System.currentTimeMillis() / 1000; val empezo = p != null && !p.aplazado && (jugado || (p.inicio?.let { it < ahora } ?: (p.dia < ahora / 86400)))
    val cubierto = remember(p) { p != null && Vivos.hayFicha(ctx, p) }; var intento by remember { mutableIntStateOf(0) }; var pestana by rememberSaveable(c.partido) { mutableStateOf("") }
    val cerca = p != null && !p.aplazado && !empezo && p.dia - ahora / 86400 <= 7
    val (carga, ficha) = cargarFicha(p, (empezo || cerca) && cubierto, intento)
    val vivo = enVivo(p); SeguirMarcadores(p != null && !jugado && p.inicio != null && kotlin.math.abs(p.inicio - System.currentTimeMillis() / 1000) < 4 * 3600)
    // De un partido ya jugado se muestra lo que el modelo decía antes de empezar, no lo que diría hoy.
    val pred = if (jugado) registro?.p else r.p
    val titulo = if (c.deCopa(e)) e.torneos[c.div]?.let { t -> t.nombre + (p?.copa?.let { " · " + nombreEtapa(it.etapa) } ?: "") } ?: "Partido amistoso" else if (c.div != null) e.nombreLiga(e.ligas.getValue(c.div)) else e.selecciones.torneos.firstOrNull { it.first == c.torneo }?.second ?: c.torneo
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().cancha(true).statusBarsPadding()) {
            BarraArriba(titulo, vm::volver) {
                if (fechaPartido != null) BotonIcono(R.drawable.ic_partidos, "Ver los partidos de esa fecha", C.cal) { vm.abrirDia(fechaPartido) }
                if (p != null && !jugado) Campana(vm, p)
                if (!jugado) BotonIcono(R.drawable.ic_compartir, "Compartir", C.cal) {
                    val q = pct3(r.p); val m = r.marcador
                    val t = "${e.nombre(c.local)} vs. ${e.nombre(c.visita)}\n\nGana ${e.nombre(c.local)}: ${q[0]}%\nEmpate: ${q[1]}%\nGana ${e.nombre(c.visita)}: ${q[2]}%\n\nMarcador más probable según Fuchibol: ${m.local}-${m.visita}"
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null))
                }
            }
            Row(Modifier.padding(8.dp, 0.dp, 8.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Lado(c.local, Modifier.weight(1f).tocar { vm.ir(Ruta.Equipo(c.local)) }, 72)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val m = if (jugado) Marcador(p.gl!!, p.gv!!, 0.0) else r.marcador
                    if (vivo != null) Tablero("${vivo.local.goles}", "${vivo.visita.goles}", 40) else Tablero("${m.local}", "${m.visita}", 40, color = if (jugado) C.cal else C.cal.copy(alpha = .82f))
                    Spacer(Modifier.height(4.dp))
                    Text(if (vivo != null) vivo.minuto else if (jugado) "Final" else "Pronóstico", style = T.cifra(14), color = C.cal)
                    val f = p?.let { fechaCorta(it.fechaLocal(ZONA).toEpochDay().toInt()) + (it.hora(ZONA)?.takeIf { !jugado }?.let { h -> ", $h" } ?: "") }
                    if (vivo != null) Text("Pronóstico ${m.local}-${m.visita}", style = T.chico, color = C.cal)
                    else Text(f ?: if ((c.div == null || c.deCopa(e)) && c.sede == 0) "Cancha neutral" else "En casa de ${if (c.div == null && c.sede == -1) e.nombre(c.visita) else e.nombre(c.local)}", style = T.chico, color = C.cal, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 124.dp))
                }
                Lado(c.visita, Modifier.weight(1f).tocar { vm.ir(Ruta.Equipo(c.visita)) }, 72)
            }
        }
        val conFicha = p != null && cubierto && (empezo || vivo != null)
        val pestanas = if (conFicha) listOf("Resumen", "Estadísticas", "Alineaciones", "Pronóstico") else if (cerca && cubierto) listOf("Pronóstico", "Alineaciones") else emptyList()
        val ver = pestana.takeIf { it in pestanas } ?: pestanas.firstOrNull() ?: "Pronóstico"
        if (pestanas.isNotEmpty()) Pestanas(pestanas, pestanas.indexOf(ver)) { pestana = pestanas[it] }
        Column(Modifier.fillMaxSize().verticalScroll(remember(ver) { ScrollState(0) }).navigationBarsPadding()) {
            if (p != null && ver != "Pronóstico") {
                if (ficha == null) SinFicha(carga) { intento++ } else when (ver) { "Resumen" -> LoImportante(e, p, ficha); "Estadísticas" -> Estadisticas(e, p, ficha); else -> Alineaciones(vm, e, p, ficha) }
                Spacer(Modifier.height(24.dp)); return@Column
            }
            p?.copa?.takeIf { jugado && it.alargue != null }?.let { k ->
                val (x, y) = k.alargue!!; Hoja { Text(k.penales?.let { (a, b) -> "Terminó $x-$y y ganó ${e.nombre(if (a > b) c.local else c.visita)} en los penales, ${maxOf(a, b)}-${minOf(a, b)}." } ?: "Terminó $x-$y en el alargue.", style = T.fuerte); Text("El marcador de arriba es el de los 90 minutos, que es lo que se pronostica.", style = T.nota, color = C.suave) }
            }
            if (pred != null) {
                Hoja {
                    val q = pct3(pred)
                    Row(Modifier.semantics(true) { contentDescription = describir(e, c.local, c.visita, pred) }) {
                        Gran(q[0], "Gana ${e.nombre(c.local)}", C.local, Alignment.Start, Modifier.weight(1f)); Gran(q[1], "Empate", C.suave, Alignment.CenterHorizontally, Modifier.weight(.7f)); Gran(q[2], "Gana ${e.nombre(c.visita)}", C.visita, Alignment.End, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp)); BarraTres(pred, 6.dp); Spacer(Modifier.height(14.dp))
                    if (jugado) Text(if (registro!!.exacto) "El modelo acertó el marcador exacto." else if (registro.acierto) "El modelo acertó el resultado. Decía ${registro.marcador.local}-${registro.marcador.visita}." else "El modelo falló. Decía ${registro.marcador.local}-${registro.marcador.visita}.", style = T.fuerte)
                    if (!jugado) {
                        Text(titular(e, r), style = T.fuerte)
                        aviso(e, c, r)?.let { Spacer(Modifier.height(8.dp)); Row { Icono(R.drawable.ic_aviso, null, color = C.amarilla, tam = 18.dp); Spacer(Modifier.width(8.dp)); Text(it, style = T.nota, color = C.suave) } } ?: alcance(e, c)?.let { Spacer(Modifier.height(4.dp)); Text(it, style = T.nota, color = C.suave) }
                        Spacer(Modifier.height(14.dp))
                        BotonLinea("Simular partido", Modifier.fillMaxWidth(), R.drawable.ic_simular) { vm.ir(Ruta.Jugar(c)) }
                    }
                }
            }
            if (p != null && ficha != null) SegunCuotas(e, p, ficha) { pestana = "Alineaciones" }
            if (p != null && !jugado) TuMarcador(vm, e, p, r)
            if (!jugado) {
                Seccion("Goles") {
                    Row { Dato(dec(r.golesLocal), "goles esperados de ${e.nombre(c.local)}", Modifier.weight(1f)); Spacer(Modifier.width(16.dp)); Dato(dec(r.golesVisita), "goles esperados de ${e.nombre(c.visita)}", Modifier.weight(1f)) }
                    Spacer(Modifier.height(12.dp))
                    Medida("Tres goles o más", r.suma { i, j -> i + j >= 3 }); Medida("Marcan los dos", r.suma { i, j -> i > 0 && j > 0 })
                    Medida("${e.nombre(c.local)} no recibe gol", r.suma { _, j -> j == 0 }); Medida("${e.nombre(c.visita)} no recibe gol", r.suma { i, _ -> i == 0 })
                    Medida("Se define por dos goles o más", r.suma { i, j -> kotlin.math.abs(i - j) >= 2 })
                }
                Seccion("Marcador exacto") { Marcadores(e, r) }
                Seccion("Factores del pronóstico") {
                    Row(Modifier.fillMaxWidth()) { Text(e.nombre(c.local), style = T.chico, color = C.local, modifier = Modifier.weight(1f)); Text(e.nombre(c.visita), style = T.chico, color = C.visita, textAlign = TextAlign.End, modifier = Modifier.weight(1f)) }
                    for (f in factores(e, c, r)) Inclina(f)
                }
            }
            Seccion("Últimos partidos") { Forma(vm, e, c.local); Spacer(Modifier.height(14.dp)); Forma(vm, e, c.visita) }
            val h = remember(e, c) { e.jugados(c.local).filter { it.local == c.visita || it.visita == c.visita }.sortedByDescending { it.dia }.take(6) }
            if (h.isNotEmpty()) Seccion("Cara a cara") { h.forEachIndexed { i, j -> if (i > 0) Linea(); Resultado(e, j) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun Gran(n: Int, t: String, c: Color, lado: Alignment.Horizontal, m: Modifier) = Column(m, horizontalAlignment = lado) {
    Text("$n%", style = T.cifra(28), color = c)
    Text(t, style = T.chico, color = C.suave, textAlign = when (lado) { Alignment.Start -> TextAlign.Start; Alignment.End -> TextAlign.End; else -> TextAlign.Center })
}

@Composable
private fun Dato(n: String, t: String, m: Modifier) = Row(m, verticalAlignment = Alignment.CenterVertically) { Text(n, style = T.cifra(26)); Spacer(Modifier.width(10.dp)); Text(t, style = T.nota, color = C.suave) }

@Composable
private fun Medida(t: String, p: Double) {
    Column(Modifier.padding(vertical = 6.dp).semantics(true) { }) {
        Row { Text(t, modifier = Modifier.weight(1f)); Text(pct(p), style = T.cifra(15)) }
        Spacer(Modifier.height(5.dp))
        Medidor(p)
    }
}

@Composable
private fun Marcadores(e: Estado, r: Prediccion) {
    val top = r.marcadores.first(); val max = top.p; val mejor = r.marcador
    val si = when (r.signo) { 0 -> "Si gana ${e.nombre(r.local)}"; 1 -> "Si empatan"; else -> "Si gana ${e.nombre(r.visita)}" }
    Text("$si, lo más probable es ${mejor.local}-${mejor.visita} (${pct(mejor.p)})." + if (top == mejor) " Es también el marcador que más se repite." else " El que más se repite en total es ${top.local}-${top.visita} (${pct(top.p)}).", style = T.normal)
    Spacer(Modifier.height(12.dp))
    Text("Goles de ${e.nombre(r.visita)}", style = T.chico, color = C.visita, modifier = Modifier.padding(start = 30.dp))
    Row(Modifier.fillMaxWidth()) { Spacer(Modifier.width(28.dp)); for (j in 0..5) Text("$j", style = T.cifra(13), textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
    for (i in 0..5) Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$i", style = T.cifra(13), textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
        for (j in 0..5) {
            val x = r.matriz[i][j]; val f = (x / max).toFloat(); val fondo = lerp(C.fondo, when (signoDe(i, j)) { 0 -> C.local; 1 -> C.empate; else -> C.visita }, .08f + .92f * f)
            val clara = fondo.luminancia() > .38f
            Box(Modifier.weight(1f).padding(horizontal = 1.dp).height(36.dp).background(fondo).then(if (i == mejor.local && j == mejor.visita) Modifier.border(2.dp, C.tinta) else Modifier)
                .semantics { contentDescription = "$i a $j: ${pct(x)}" }, Alignment.Center) {
                Text(if (x >= .005) "${(x * 100).toInt().let { n -> if (x * 100 - n >= .5) n + 1 else n }}" else "·", style = T.chico, color = if (clara) Color(0xFF0B1F16) else Color.White, modifier = Modifier.clearAndSetSemantics { })
            }
        }
    }
    Spacer(Modifier.height(4.dp)); Text("Goles de ${e.nombre(r.local)} de arriba abajo. Cada casilla es el porcentaje de ese marcador.", style = T.nota, color = C.suave)
}

private fun Color.luminancia() = .2126f * red + .7152f * green + .0722f * blue

@Composable
private fun Inclina(f: Factor) {
    val cl = C.local; val cv = C.visita; val eje = C.suave; val base = C.linea
    Column(Modifier.padding(vertical = 9.dp).semantics(true) { }) {
        Text(f.titulo, style = T.fuerte); Spacer(Modifier.height(5.dp))
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRect(base, Offset(0f, size.height * .33f), Size(size.width, size.height * .34f)); val m = size.width / 2; val w = m * kotlin.math.abs(f.peso).toFloat()
            if (f.peso > 0) drawRect(cl, Offset(m - w, 0f), Size(w, size.height)) else drawRect(cv, Offset(m, 0f), Size(w, size.height))
            drawRect(eje, Offset(m - 1.dp.toPx(), -3.dp.toPx()), Size(2.dp.toPx(), size.height + 6.dp.toPx()))
        }
        Spacer(Modifier.height(5.dp)); Text(f.texto, style = T.nota, color = C.suave)
    }
}

fun letra(j: Jugado, clave: String): Char { val s = signoDe(j.gl, j.gv); return if (s == 1) 'E' else if ((s == 0) == (j.local == clave)) 'G' else 'P' }

@Composable
private fun Forma(vm: Modelo, e: Estado, clave: String) {
    val u = remember(e, clave) { e.jugados(clave).sortedBy { it.dia }.takeLast(5) }
    Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Equipo(clave)) }, verticalAlignment = Alignment.CenterVertically) {
        Escudo(clave, 28.dp); Spacer(Modifier.width(10.dp)); Text(e.nombre(clave), style = T.fuerte, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (j in u) Ficha(letra(j, clave)) }
    }
    if (u.isEmpty()) Text("Sin partidos recientes.", style = T.nota, color = C.suave)
}

@Composable
fun Resultado(e: Estado, j: Jugado, foco: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(fechaCorta(j.dia), style = T.chico, color = C.suave, modifier = Modifier.width(66.dp))
        Text(e.nombre(j.local), style = if (foco == j.local || (foco == null && j.gl > j.gv)) T.fuerte else T.normal, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text("${j.gl}-${j.gv}", style = T.cifra(16), modifier = Modifier.padding(horizontal = 10.dp))
        Text(e.nombre(j.visita), style = if (foco == j.visita || (foco == null && j.gv > j.gl)) T.fuerte else T.normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (foco != null) Ficha(letra(j, foco), 20.dp)
    }
}

@Composable
private fun TuMarcador(vm: Modelo, e: Estado, p: Partido, r: Prediccion) {
    val guardados by vm.repo.gustos.pronosticos.collectAsStateWithLifecycle(); val k = e.clave(p); val g = guardados[k]
    val cerrado = p.inicio?.let { it * 1000 <= System.currentTimeMillis() } ?: (p.dia < java.time.LocalDate.now().toEpochDay())
    if (cerrado && g == null) return
    var a by rememberSaveable(k) { mutableIntStateOf(g?.gl ?: 1) }; var b by rememberSaveable(k) { mutableIntStateOf(g?.gv ?: 1) }
    Seccion("Tu pronóstico") {
        if (cerrado) { Text("Tu pronóstico: ${g!!.gl}-${g.gv}. Modelo: ${g.ml}-${g.mv}. Pendiente del resultado final."); return@Seccion }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) { Pasos(e.nombre(p.local), a) { a = it }; Text("-", style = T.cifra(24, FontWeight.Normal), color = C.suave); Pasos(e.nombre(p.visita), b) { b = it } }
        Spacer(Modifier.height(12.dp)); val igual = g != null && g.gl == a && g.gv == b
        Boton(if (igual) "Guardado" else if (g != null) "Cambiar a $a-$b" else "Guardar $a-$b", Modifier.fillMaxWidth(), !igual) {
            vm.repo.gustos.guardar(Pronostico(k, p.div, p.local, p.visita, p.dia, a, b, r.marcador.local, r.marcador.visita))
        }
        Spacer(Modifier.height(8.dp)); Text("3 puntos por el marcador exacto y 1 por acertar el resultado. El modelo pronostica ${r.marcador.local}-${r.marcador.visita}.", style = T.nota, color = C.suave)
    }
}

@Composable
internal fun Pasos(nombre: String, n: Int, cambiar: (Int) -> Unit) {
    Row(Modifier.semantics(true) { contentDescription = "Goles de $nombre: $n" }, verticalAlignment = Alignment.CenterVertically) {
        Paso("−", "Un gol menos para $nombre", n > 0) { cambiar(n - 1) }; Text("$n", style = T.cifra(32), textAlign = TextAlign.Center, modifier = Modifier.width(46.dp)); Paso("+", "Un gol más para $nombre", n < 10) { cambiar(n + 1) }
    }
}

@Composable
private fun Paso(t: String, d: String, activo: Boolean, alTocar: () -> Unit) =
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, C.linea, RoundedCornerShape(8.dp)).clickable(activo, onClickLabel = d, role = Role.Button, onClick = alTocar).semantics { contentDescription = d }, Alignment.Center) { Text(t, style = T.cifra(20), color = if (activo) C.tinta else C.linea) }
