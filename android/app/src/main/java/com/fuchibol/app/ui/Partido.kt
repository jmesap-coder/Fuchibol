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
    val p = remember(e, c) { c.partido?.let { e.buscar(it) ?: c.dia?.let { d -> e.pasado(c.local, c.visita, d) } } }; val jugado = p?.jugado == true
    // Saltar a la lista de partidos de la fecha del detalle: solo si esa fecha existe en el calendario de Inicio.
    val fechaPartido = p?.fechaLocal(ZONA)?.takeIf { enRangoCalendario(it, LocalDate.now()) }
    val registro = remember(e, c) { p?.takeIf { it.jugado }?.let(e::registroDe) }
    // lo que diría hoy solo importa si falta por jugarse
    val r = remember(e, c) { if (jugado) null else predecir(e, c) }
    // relato y estadísticas, de partidos que ya empezaron; alineaciones y cuotas, desde una semana antes. Solo en ligas que la fuente cubre
    val ahora = System.currentTimeMillis() / 1000; val empezo = p != null && !p.aplazado && (jugado || (p.inicio?.let { it < ahora } ?: (p.dia < ahora / 86400)))
    val cubierto = remember(p) { p != null && Vivos.hayFicha(ctx, p) }; var intento by remember { mutableIntStateOf(0) }; var pestana by rememberSaveable(c.partido) { mutableStateOf("") }
    val cerca = p != null && !p.aplazado && !empezo && p.dia - ahora / 86400 <= 7
    val (carga, ficha) = cargarFicha(p, (empezo || cerca) && cubierto, intento)
    val vivo = enVivo(p); SeguirMarcadores(p != null && !jugado && p.inicio != null && kotlin.math.abs(p.inicio - System.currentTimeMillis() / 1000) < 4 * 3600)
    // De un partido ya jugado se muestra lo que el modelo decía antes de empezar, no lo que diría hoy.
    val pred = if (jugado) registro?.p else r?.p
    val titulo = if (c.deCopa(e)) e.torneos[c.div]?.let { t -> t.nombre + (p?.copa?.let { " · " + nombreEtapa(it.etapa) } ?: "") } ?: "Partido amistoso" else if (c.div != null) e.nombreLiga(e.ligas.getValue(c.div)) else e.selecciones.torneos.firstOrNull { it.first == c.torneo }?.second ?: c.torneo
    // la tabla del torneo en que se juega. En las eliminatorias de una copa, la ronda
    val conTabla = remember(e, p, c) { if (p != null) c.div != null && enTabla(e, p) else c.div in e.ligas }; val llaves = conTabla && p?.copa != null && !deTabla(p); val posiciones = (if (llaves) "Llaves" else "Tabla").takeIf { conTabla }
    val conFicha = p != null && cubierto && (empezo || vivo != null)
    val hayCuotas = ficha?.cuotas != null && pred != null
    val pestanas = if (conFicha) listOfNotNull("Resumen", posiciones, "Estadísticas", "Alineaciones", "Pronóstico", "Equipos", "Cuotas".takeIf { hayCuotas }) else listOfNotNull("Pronóstico", posiciones, "Equipos", "Alineaciones".takeIf { cerca && cubierto }, "Cuotas".takeIf { hayCuotas })
    val ver = pestana.takeIf { it in pestanas } ?: pestanas.firstOrNull() ?: "Pronóstico"
    ConColores(c.local, c.visita) { Column(Modifier.fillMaxSize()) {
        Pizarra(arriba = true) { ConColores(c.local, c.visita) { Column(Modifier.statusBarsPadding()) {
            BarraArriba(titulo, vm::volver) {
                if (fechaPartido != null) BotonIcono(R.drawable.ic_calendario, "Ver los partidos de esa fecha") { vm.abrirDia(fechaPartido) }
                if (p != null && !jugado) Campana(vm, p)
                if (r != null) BotonIcono(R.drawable.ic_compartir, "Compartir") {
                    val q = pct3(r.p); val m = r.marcador
                    val t = "${e.nombre(c.local)} vs. ${e.nombre(c.visita)}\n\nGana ${e.nombre(c.local)}: ${q[0]}%\nEmpate: ${q[1]}%\nGana ${e.nombre(c.visita)}: ${q[2]}%\n\nMarcador más probable según Fuchibol: ${m.local}-${m.visita}"
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null))
                }
            }
            Row(Modifier.padding(8.dp, 6.dp, 8.dp, 12.dp)) {
                Lado(c.local, Modifier.weight(1f).clip(ESQUINA).tocar { vm.ir(Ruta.Equipo(c.local)) }.padding(vertical = 6.dp), 76)
                Column(Modifier.widthIn(min = 112.dp, max = 140.dp).padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val f = p?.let { fechaCorta(it.fechaLocal(ZONA).toEpochDay().toInt()) }; val hora = p?.hora(ZONA); val m = r?.marcador
                    when {
                        vivo != null -> { Tablero("${vivo.local.goles}", "${vivo.visita.goles}", 62); Spacer(Modifier.height(4.dp)); Ahora(vivo.minuto, vivo.terminado, 15); if (m != null) Text("Pronóstico ${m.local}-${m.visita}", style = T.chico, color = C.suave) }
                        jugado -> { Tablero("${p.gl}", "${p.gv}", 62); Spacer(Modifier.height(4.dp)); Text("Final", style = T.cifra(14)); Text(f!!, style = T.chico, color = C.suave) }
                        // lo que aún no se juega nunca se ve como un marcador: arriba la hora y, aparte, el pronóstico
                        p != null -> { Text(hora ?: f!!, style = T.cifra(if (hora != null) 46 else 26)); if (hora != null) Text(f!!, style = T.chico, color = C.suave) else Text("Hora por definir", style = T.chico, color = C.suave); Spacer(Modifier.height(8.dp)); Previsto(m!!) }
                        else -> { Previsto(m!!, 46); Spacer(Modifier.height(4.dp)); Text(if ((c.div == null || c.deCopa(e)) && c.sede == 0) "Cancha neutral" else "En casa de ${if (c.div == null && c.sede == -1) e.nombre(c.visita) else e.nombre(c.local)}", style = T.chico, color = C.suave, textAlign = TextAlign.Center) }
                    }
                }
                Lado(c.visita, Modifier.weight(1f).clip(ESQUINA).tocar { vm.ir(Ruta.Equipo(c.visita)) }.padding(vertical = 6.dp), 76)
            }
            Pestanas(pestanas, pestanas.indexOf(ver)) { pestana = pestanas[it] }
        } } }
        Column(Modifier.fillMaxSize().verticalScroll(remember(ver) { ScrollState(0) }).navigationBarsPadding()) {
            when {
                ver == "Pronóstico" -> if (jugado) ComoLeFue(vm, e, p!!, registro) { pestana = it } else Pronosticado(vm, e, c, p, r!!, ficha) { pestana = it }
                ver == "Equipos" -> FrenteAFrente(vm, e, c, p?.takeIf { jugado }?.dia)
                ver == posiciones -> TablaDelPartido(vm, e, c, p)
                p == null -> {}
                // lo primero que se ve de un partido pasado: qué decía el modelo y, debajo, qué pasó. No espera a la red
                ver == "Resumen" && jugado -> { ComoLeFue(vm, e, p, registro); if (ficha == null) SinFicha(carga) { intento++ } else LoImportante(e, p, ficha) }
                ficha == null -> SinFicha(carga) { intento++ }
                ver == "Resumen" -> LoImportante(e, p, ficha)
                ver == "Estadísticas" -> Estadisticas(e, p, ficha)
                ver == "Cuotas" -> ModeloYCuotas(e, p, ficha, pred!!) { pestana = "Alineaciones" }
                else -> Alineaciones(vm, e, p, ficha)
            }
            Spacer(Modifier.height(32.dp))
        }
    } }
}

/**
 * De un partido ya jugado: lo que decía el modelo antes de empezar, si acertó y lo que puso la persona.
 * Con [ver] es la pestaña Pronóstico, que además trae a los grupos; sin él, abre el resumen.
 */
@Composable
private fun ComoLeFue(vm: Modelo, e: Estado, p: Partido, g: Registro?, ver: ((String) -> Unit)? = null) {
    val guardados by vm.repo.gustos.pronosticos.collectAsStateWithLifecycle(); val mio = guardados[e.clave(p)]
    p.copa?.takeIf { it.alargue != null }?.let { k ->
        val (x, y) = k.alargue!!; Hoja { Text(k.penales?.let { (a, b) -> "Terminó $x-$y y ganó ${e.nombre(if (a > b) p.local else p.visita)} en los penales, ${maxOf(a, b)}-${minOf(a, b)}." } ?: "Terminó $x-$y en el alargue.", style = T.fuerte); Text("El marcador de arriba es el de los 90 minutos, que es lo que se pronostica.", style = T.nota, color = C.suave) }
    }
    Seccion("Cómo le fue al pronóstico") {
        if (g == null) Text("La app no tiene un pronóstico de antes de este partido.", color = C.suave)
        else {
            val signo = signoDe(p.gl!!, p.gv!!); val dio = pct3(g.p)[signo]; val m = "${g.marcador.local}-${g.marcador.visita}"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Acierto(g.acierto, 26.dp); Spacer(Modifier.width(10.dp))
                Text(if (g.exacto) "El modelo acertó el marcador exacto." else if (g.acierto) "El modelo acertó el resultado. Decía $m." else "El modelo falló. Decía $m.", style = T.fuerte)
            }
            Spacer(Modifier.height(14.dp)); Bloques(p.local, p.visita, g.p, alto = 40.dp); Spacer(Modifier.height(12.dp))
            Text("Le daba $dio% " + when (signo) { 0 -> "al triunfo de ${e.nombre(p.local)}"; 1 -> "al empate"; else -> "al triunfo de ${e.nombre(p.visita)}" } + ", que fue lo que pasó.")
            Spacer(Modifier.height(4.dp))
            Text(if (g.despues) "Este pronóstico se calculó después, solo con partidos anteriores a este. No es uno que la app haya mostrado ese día." else "Calculado solo con los resultados anteriores al partido.", style = T.nota, color = C.suave)
        }
        if (mio != null) { Spacer(Modifier.height(12.dp)); Linea(); Spacer(Modifier.height(12.dp)); val n = puntos(mio.gl, mio.gv, p); Text("Tú pusiste ${mio.gl}-${mio.gv}: " + when (n) { 3 -> "marcador exacto, 3 puntos."; 1 -> "acertaste el resultado, 1 punto."; else -> "0 puntos." }, style = T.fuerte) }
    }
    if (ver != null) EnTusGrupos(vm, e, p)
}

/** Lo que calcula el modelo, de lo más gordo a lo más fino. */
@Composable
private fun Pronosticado(vm: Modelo, e: Estado, c: Cruce, p: Partido?, r: Prediccion, ficha: com.fuchibol.app.vivo.Ficha?, ver: (String) -> Unit) {
    Hoja(Modifier.padding(top = 4.dp)) {
        Bloques(c.local, c.visita, r.p, alto = 40.dp); Spacer(Modifier.height(16.dp))
        Text(titular(e, r), style = T.cifra(22))
        aviso(e, c, r)?.let { Spacer(Modifier.height(8.dp)); Row { Icono(R.drawable.ic_aviso, null, color = C.amarilla, tam = 18.dp); Spacer(Modifier.width(8.dp)); Text(it, style = T.nota, color = C.suave) } }
        Spacer(Modifier.height(4.dp)); Text("Es una estimación, no una garantía." + (alcance(e, c)?.takeIf { aviso(e, c, r) == null }?.let { " $it" } ?: ""), style = T.nota, color = C.suave)
    }
    if (ficha?.hayOnces == true) Hoja { BotonLinea("Ver quién falta en cada once", Modifier.fillMaxWidth()) { ver("Alineaciones") } }
    if (p != null) EnTusGrupos(vm, e, p)
    Seccion("Marcador pronosticado") { Marcadores(e, r) }
    if (p != null) TuMarcador(vm, e, p, r)
    Seccion("Goles") {
        Row { Dato(dec(r.golesLocal), "goles esperados de ${e.nombre(c.local)}", Modifier.weight(1f)); Spacer(Modifier.width(16.dp)); Dato(dec(r.golesVisita), "goles esperados de ${e.nombre(c.visita)}", Modifier.weight(1f)) }
        Spacer(Modifier.height(10.dp))
        Medida("Tres goles o más", r.suma { i, j -> i + j >= 3 }); Medida("Marcan los dos", r.suma { i, j -> i > 0 && j > 0 })
        Medida("${e.nombre(c.local)} no recibe gol", r.suma { _, j -> j == 0 }); Medida("${e.nombre(c.visita)} no recibe gol", r.suma { i, _ -> i == 0 })
        Medida("Se define por dos goles o más", r.suma { i, j -> kotlin.math.abs(i - j) >= 2 })
    }
    Seccion("Por qué") {
        Bandos(c.local, c.visita); Spacer(Modifier.height(4.dp))
        for (f in factores(e, c, r)) Inclina(f)
    }
    Hoja { Boton("Simular este partido", Modifier.fillMaxWidth()) { vm.ir(Ruta.Jugar(c)) } }
}

/** Cómo vienen los dos: promedios de sus últimos partidos, resultados y cruces entre ellos. Con [antes], solo lo jugado hasta ese día. */
@Composable
private fun FrenteAFrente(vm: Modelo, e: Estado, c: Cruce, antes: Int? = null) {
    // de un partido pasado se muestra cómo llegaban ese día, no cómo están hoy
    fun jugados(k: String) = e.jugados(k).filter { antes == null || it.dia < antes }
    val n = 20; val u = remember(e, c) { listOf(c.local, c.visita).map { k -> jugados(k).sortedBy { it.dia }.takeLast(n) } }; val (a, b) = u
    if (a.size >= 5 && b.size >= 5) Seccion("Promedios", if (a.size == n && b.size == n) "Últimos $n partidos" else "Últimos ${a.size} y ${b.size} partidos") {
        Bandos(c.local, c.visita); Spacer(Modifier.height(6.dp))
        fun de(k: String, l: List<Jugado>, f: (Int, Int) -> Double) = l.sumOf { if (it.local == k) f(it.gl, it.gv) else f(it.gv, it.gl) } / l.size
        @Composable fun fila(t: String, menos: Boolean = false, parte: Boolean = false, f: (Int, Int) -> Double) {
            val x = de(c.local, a, f); val y = de(c.visita, b, f); fun s(v: Double) = if (parte) pct(v) else dec(v)
            Enfrentado(t, x, y, s(x), s(y), menos, "$t: ${e.nombre(c.local)} ${s(x)}, ${e.nombre(c.visita)} ${s(y)}")
        }
        fila("Puntos por partido") { g, r -> if (g > r) 3.0 else if (g == r) 1.0 else 0.0 }
        fila("Goles a favor") { g, _ -> g.toDouble() }; fila("Goles en contra", true) { _, r -> r.toDouble() }
        fila("Partidos ganados", parte = true) { g, r -> if (g > r) 1.0 else 0.0 }
        fila("Sin recibir gol", parte = true) { _, r -> if (r == 0) 1.0 else 0.0 }; fila("Sin marcar", true, true) { g, _ -> if (g == 0) 1.0 else 0.0 }
    }
    Seccion("Últimos partidos", if (antes != null) "Antes de este partido" else null) { for ((i, k) in listOf(c.local, c.visita).withIndex()) { if (i > 0) Spacer(Modifier.height(18.dp)); Forma(vm, e, k, antes) } }
    val h = remember(e, c) { jugados(c.local).filter { it.local == c.visita || it.visita == c.visita }.sortedByDescending { it.dia } }
    Seccion("Entre ellos", if (h.size > 6) "Los 6 más recientes de ${h.size}" else null) {
        if (h.isEmpty()) { Text("No hay partidos entre ellos en los datos de la app.", color = C.suave); return@Seccion }
        val g = h.count { letra(it, c.local) == 'G' }; val x = h.count { letra(it, c.local) == 'E' }; val q = h.size - g - x
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            for ((i, y) in listOf(Triple(g, "Ganó ${e.nombre(c.local)}", Alignment.Start), Triple(x, if (x == 1) "Empate" else "Empates", Alignment.CenterHorizontally), Triple(q, "Ganó ${e.nombre(c.visita)}", Alignment.End)).withIndex())
                Column(Modifier.weight(if (i == 1) .7f else 1f).semantics(true) { }, horizontalAlignment = y.third) { Text("${y.first}", style = T.cifra(30)); Nombre(y.second, T.chico, C.suave, lineas = 1, minimo = 10, centro = false) }
        }
        h.take(6).forEach { j -> Linea(); Resultado(e, j) { vm.ir(Ruta.Partido(e.partidoDe(j).cruce(e))) } }
    }
}

/** El marcador que el modelo ve más probable, siempre con su etiqueta. */
@Composable
private fun Previsto(m: Marcador, tam: Int = 15) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    if (tam > 20) { Text("${m.local}-${m.visita}", style = T.cifra(tam)); Text("Pronóstico", style = T.chico, color = C.suave) }
    else Nombre("Pronóstico ${m.local}-${m.visita}", T.cifra(13), C.tinta, lineas = 1, minimo = 9)
}

@Composable
private fun Dato(n: String, t: String, m: Modifier) = Column(m.semantics(true) { }) { Text(n, style = T.cifra(40)); Text(t, style = T.nota, color = C.suave) }

@Composable
private fun Medida(t: String, p: Double) {
    Column(Modifier.padding(vertical = 6.dp).semantics(true) { }) {
        Row { Text(t, modifier = Modifier.weight(1f)); Text(pct(p), style = T.cifra(18)) }
        Spacer(Modifier.height(5.dp))
        Medidor(p, color = C.acento)
    }
}

@Composable
private fun Marcadores(e: Estado, r: Prediccion) {
    val top = r.marcadores.first(); val max = top.p; val mejor = r.marcador
    val si = when (r.signo) { 0 -> "Si gana ${e.nombre(r.local)}"; 1 -> "Si empatan"; else -> "Si gana ${e.nombre(r.visita)}" }
    var todo by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.Bottom) {
        Text("${mejor.local}-${mejor.visita}", style = T.cifra(72)); Spacer(Modifier.width(14.dp))
        Column(Modifier.padding(bottom = 10.dp)) { Text(pct(mejor.p), style = T.cifra(26)); Text("$si." + if (top == mejor) " También es el que más se repite." else " En total se repite más el ${top.local}-${top.visita}, con ${pct(top.p)}.", style = T.nota, color = C.suave) }
    }
    Spacer(Modifier.height(12.dp)); Text("Los que siguen", style = T.chico, color = C.suave); Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth()) { for (m in r.marcadores.filter { it != mejor }.take(5)) Column(Modifier.weight(1f).semantics(true) { }) { Text("${m.local}-${m.visita}", style = T.cifra(22)); Text(pct(m.p), style = T.chico, color = C.suave) } }
    Spacer(Modifier.height(14.dp)); BotonLinea(if (todo) "Ocultar la tabla de marcadores" else "Ver todos los marcadores", Modifier.fillMaxWidth()) { todo = !todo }
    if (!todo) return
    Spacer(Modifier.height(14.dp))
    Text("Goles de ${e.nombre(r.visita)}", style = T.chico, color = C.suave, modifier = Modifier.padding(start = 30.dp, bottom = 4.dp))
    Row(Modifier.fillMaxWidth()) { Spacer(Modifier.width(28.dp)); for (j in 0..5) Text("$j", style = T.cifra(13), textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
    for (i in 0..5) Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$i", style = T.cifra(13), textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
        for (j in 0..5) {
            val x = r.matriz[i][j]; val f = (x / max).toFloat(); val fondo = lerp(C.hueco, when (signoDe(i, j)) { 0 -> C.local; 1 -> C.empate; else -> C.visita }, .04f + .96f * f)
            Box(Modifier.weight(1f).padding(horizontal = 1.5.dp).height(38.dp).background(fondo).then(if (i == mejor.local && j == mejor.visita) Modifier.border(2.dp, C.tinta) else Modifier)
                .semantics { contentDescription = "$i a $j: ${pct(x)}" }, Alignment.Center) {
                Text(if (x >= .005) "${(x * 100).toInt().let { n -> if (x * 100 - n >= .5) n + 1 else n }}" else "·", style = T.chico, color = sobre(fondo), modifier = Modifier.clearAndSetSemantics { })
            }
        }
    }
    Spacer(Modifier.height(8.dp)); Text("Goles de ${e.nombre(r.local)} de arriba abajo. Cada casilla es el porcentaje de ese marcador.", style = T.nota, color = C.suave)
}

@Composable
private fun Inclina(f: Factor) {
    val cl = C.local; val cv = C.visita; val eje = C.hoja; val base = C.hueco
    Column(Modifier.padding(vertical = 9.dp).semantics(true) { }) {
        Text(f.titulo, style = T.fuerte); Spacer(Modifier.height(5.dp))
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRect(base); val m = size.width / 2; val w = m * kotlin.math.abs(f.peso).toFloat()
            if (f.peso > 0) drawRect(cl, Offset(m - w, 0f), Size(w, size.height)) else drawRect(cv, Offset(m, 0f), Size(w, size.height))
            drawRect(eje, Offset(m - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), size.height))
        }
        Spacer(Modifier.height(5.dp)); Text(f.texto, style = T.nota, color = C.suave)
    }
}

fun letra(j: Jugado, clave: String): Char { val s = signoDe(j.gl, j.gv); return if (s == 1) 'E' else if ((s == 0) == (j.local == clave)) 'G' else 'P' }

@Composable
private fun Forma(vm: Modelo, e: Estado, clave: String, antes: Int?) {
    val u = remember(e, clave, antes) { e.jugados(clave).filter { antes == null || it.dia < antes }.sortedBy { it.dia }.takeLast(10) }
    Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Equipo(clave)) }.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Escudo(clave, 28.dp); Spacer(Modifier.width(10.dp)); Text(e.nombre(clave), style = T.cifra(19), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Pulso(u.map { letra(it, clave) }, cuantos = 10)
    }
    if (u.isEmpty()) Text("Sin partidos recientes.", style = T.nota, color = C.suave)
    for (j in u.takeLast(5).reversed()) { Linea(); ContraQuien(e, j, clave) { vm.ir(Ruta.Partido(e.partidoDe(j).cruce(e))) } }
}

/** Un resultado contado desde un equipo: contra quién, dónde y cómo le fue. Al tocarlo se abre el partido. */
@Composable
fun ContraQuien(e: Estado, j: Jugado, clave: String, abrir: () -> Unit) {
    val casa = j.local == clave; val rival = if (casa) j.visita else j.local; val x = letra(j, clave)
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir el partido", role = Role.Button, onClick = abrir).heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(fechaCorta(j.dia).substringBeforeLast(' '), style = T.chico, color = C.suave, modifier = Modifier.width(54.dp)); Escudo(rival, 20.dp); Spacer(Modifier.width(9.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { Text(e.nombre(rival), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false)); Spacer(Modifier.width(7.dp)); Text(if (casa) "en casa" else "fuera", style = T.chico, color = C.suave, maxLines = 1) }
        Spacer(Modifier.weight(.01f)); Text(if (casa) "${j.gl}-${j.gv}" else "${j.gv}-${j.gl}", style = T.cifra(20), modifier = Modifier.padding(horizontal = 10.dp)); Ficha(x, 20.dp)
    }
}

@Composable
fun Resultado(e: Estado, j: Jugado, foco: String? = null, abrir: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir el partido", role = Role.Button, onClick = abrir).heightIn(min = 48.dp).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(fechaCorta(j.dia), style = T.chico, color = C.suave, modifier = Modifier.width(66.dp))
        Text(e.nombre(j.local), style = if (foco == j.local || (foco == null && j.gl > j.gv)) T.fuerte else T.normal, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text("${j.gl}-${j.gv}", style = T.cifra(20), modifier = Modifier.padding(horizontal = 10.dp))
        Text(e.nombre(j.visita), style = if (foco == j.visita || (foco == null && j.gv > j.gl)) T.fuerte else T.normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (foco != null) { Spacer(Modifier.width(8.dp)); Ficha(letra(j, foco), 22.dp) }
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
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) { Pasos(e.nombre(p.local), a) { a = it }; Pasos(e.nombre(p.visita), b) { b = it } }
        Spacer(Modifier.height(12.dp)); val igual = g != null && g.gl == a && g.gv == b
        Boton(if (igual) "Guardado" else if (g != null) "Cambiar a $a-$b" else "Guardar $a-$b", Modifier.fillMaxWidth(), !igual) {
            vm.repo.gustos.guardar(Pronostico(k, p.div, p.local, p.visita, p.dia, a, b, r.marcador.local, r.marcador.visita))
        }
        Spacer(Modifier.height(8.dp)); Text("3 puntos por el marcador exacto y 1 por acertar el resultado. El modelo pronostica ${r.marcador.local}-${r.marcador.visita}.", style = T.nota, color = C.suave)
        CuentaEn(vm, e, p, g)
    }
}

@Composable
internal fun Pasos(nombre: String, n: Int, cambiar: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(nombre, style = T.chico, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp).padding(bottom = 8.dp).clearAndSetSemantics { })
    Row(Modifier.semantics(true) { contentDescription = "Goles de $nombre: $n" }, verticalAlignment = Alignment.CenterVertically) {
        Paso("−", "Un gol menos para $nombre", n > 0) { cambiar(n - 1) }; Text("$n", style = T.cifra(44), textAlign = TextAlign.Center, modifier = Modifier.width(46.dp)); Paso("+", "Un gol más para $nombre", n < 10) { cambiar(n + 1) }
    } }
}

@Composable
private fun Paso(t: String, d: String, activo: Boolean, alTocar: () -> Unit) =
    Box(Modifier.size(44.dp).clip(ESQUINA).border(1.dp, C.linea, ESQUINA).clickable(activo, onClickLabel = d, role = Role.Button, onClick = alTocar).semantics { contentDescription = d }, Alignment.Center) { Text(t, style = T.cifra(20), color = if (activo) C.tinta else C.suave.copy(alpha = .4f)) }
