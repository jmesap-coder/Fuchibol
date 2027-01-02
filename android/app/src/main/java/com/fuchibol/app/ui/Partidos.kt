package com.fuchibol.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.Sincro
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.motor.*
import com.fuchibol.app.vivo.Vivos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val ES = Locale("es", "CO")
private val TITULO = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES); private val TITULO_ANIO = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy", ES)
private val DIA = DateTimeFormatter.ofPattern("EEE", ES); private val MES = DateTimeFormatter.ofPattern("d MMM", ES)

/** Lo que la lista necesita de cada partido, ya calculado fuera del hilo de la pantalla. */
class Renglon(val p: Partido, val pred: DoubleArray?, val marcador: Marcador?)

fun renglones(e: Estado, ps: List<Partido>): List<Renglon> {
    val r = e.registros.associateBy { e.clave(it.partido) }
    return ps.map { p ->
        val q = r[e.clave(p)]
        when { q != null -> Renglon(p, q.p, q.marcador); p.jugado -> Renglon(p, null, null); else -> e.predecir(p).let { Renglon(p, it.p, it.marcador) } }
    }
}

/**
 * Filtro del día elegido. "Mis equipos" son los favoritos; "Con campana", solo los partidos
 * marcados con la campana de forma explícita (aunque no sean de un equipo favorito).
 */
fun coincideFiltro(p: Partido, filtro: FiltroPartidos, favoritos: Set<String>, campanas: Set<String>, enJuego: Boolean = false): Boolean = when (filtro) {
    FiltroPartidos.TODOS -> true
    FiltroPartidos.MIOS -> p.local in favoritos || p.visita in favoritos
    FiltroPartidos.VIVO -> enJuego
    FiltroPartidos.CAMPANA -> Vivos.campana(p.local, p.visita, p.dia) in campanas
}

fun filtrarPartidos(ps: List<Partido>, filtro: FiltroPartidos, favoritos: Set<String>, campanas: Set<String>): List<Partido> =
    if (filtro == FiltroPartidos.TODOS) ps else ps.filter { coincideFiltro(it, filtro, favoritos, campanas) }

/**
 * Qué día se muestra: la fecha guardada se respeta si está en el rango visible, aunque ese día
 * no tenga partidos (así se ve un vacío honesto y no un salto silencioso); si no hay fecha válida,
 * el primer día con jornada desde hoy o, si no queda ninguno, el último.
 */
fun diaElegido(guardado: LocalDate?, dias: List<LocalDate>, hoy: LocalDate): LocalDate? =
    guardado?.takeIf { enRangoCalendario(it, hoy) } ?: dias.firstOrNull { it >= hoy } ?: dias.lastOrNull()

/** Próximo partido por jugar de un equipo favorito dentro del rango visible de Inicio. */
fun proximoDeMisEquipos(partidos: List<Partido>, favoritos: Set<String>, hoy: LocalDate): LocalDate? {
    if (favoritos.isEmpty()) return null
    return partidos.asSequence()
        .filter { !it.jugado && (it.local in favoritos || it.visita in favoritos) }
        .map { it.fechaLocal(ZONA) }
        .filter { it >= hoy && enRangoCalendario(it, hoy) }
        .minOrNull()
}

/** Fecha de la cabecera: "Hoy · vie 31 dic", "Mañana · …", "Ayer · …" o "sáb 19 sep" (con año si cambia). */
fun fechaCabecera(hoy: LocalDate, d: LocalDate): String {
    val relativa = when (ChronoUnit.DAYS.between(hoy, d)) { 0L -> "Hoy"; 1L -> "Mañana"; -1L -> "Ayer"; else -> null }
    val corta = d.format(DIA).replace(".", "").replaceFirstChar { it.uppercase() } + " " + d.format(MES).replace(".", "")
    val conAnio = if (d.year != hoy.year) "$corta ${d.year}" else corta
    return if (relativa != null) "$relativa · $conAnio" else conAnio
}

/** "Viernes 1 de enero", con el año si no es el de hoy. */
private fun fechaTitulo(hoy: LocalDate, d: LocalDate) = d.format(if (d.year == hoy.year) TITULO else TITULO_ANIO).replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun Partidos(vm: Modelo) {
    val e = LocalEstado.current; val hoy = LocalDate.now()
    val sincro by vm.repo.sincro.collectAsStateWithLifecycle()
    val salud by vm.repo.salud.collectAsStateWithLifecycle()
    val fav by vm.repo.gustos.favoritos.collectAsStateWithLifecycle()
    val campanas by vm.repo.gustos.campanas.collectAsStateWithLifecycle()
    val desplazamiento = rememberLazyListState()
    val version by vm.versiones.nueva.collectAsStateWithLifecycle(); val pospuesta by vm.repo.gustos.versionPospuesta.collectAsStateWithLifecycle()
    val avisoVersion = version?.takeUnless { it.codigo == pospuesta.first && System.currentTimeMillis() - pospuesta.second in 0 until 3 * 86400_000L }
    // si llega con la lista ya a la vista, la tarjeta no puede quedar escondida encima
    LaunchedEffect(avisoVersion) { if (avisoVersion != null && desplazamiento.firstVisibleItemIndex <= 1) desplazamiento.scrollToItem(0) }
    LaunchedEffect(avisoVersion, vm.verVersion) { if (avisoVersion != null) { vm.repo.gustos.versionAvisada = avisoVersion.codigo; if (vm.verVersion > 0) { desplazamiento.scrollToItem(0); vm.verVersion = 0 } } }
    val filtro = vm.filtro
    // La tarjeta de activación vive arriba del todo: si se queda sin equipos (o se vuelve del onboarding)
    // con la lista desplazada, hay que subir para que esté a la vista, no solo en el árbol.
    LaunchedEffect(fav.isEmpty()) { if (fav.isEmpty()) desplazamiento.scrollToItem(0) }
    val porDia = remember(e, hoy) { e.partidos.groupBy { it.fechaLocal(ZONA) }.filterKeys { enRangoCalendario(it, hoy) }.toSortedMap() }
    val dias = remember(porDia) { porDia.keys.toList() }
    val elegido = diaElegido(vm.dia, dias, hoy)
    val lista by produceState<List<Renglon>?>(null, e, elegido) { value = withContext(Dispatchers.Default) { renglones(e, elegido?.let { porDia[it] }.orEmpty()) } }
    val delDia = lista
    val vivos by Vivos.ahora.collectAsStateWithLifecycle()
    fun jugandose(p: Partido) = !p.jugado && vivos["${p.local}>${p.visita}"]?.let { it.estado == "in" && kotlin.math.abs(it.inicio / 86400 - p.dia) <= 1 } == true
    val enJuego = remember(delDia, vivos) { delDia.orEmpty().count { jugandose(it.p) } }
    val visibles = remember(delDia, filtro, fav, campanas, vivos) { delDia.orEmpty().filter { coincideFiltro(it.p, filtro, fav, campanas, jugandose(it.p)) } }
    val proximo = remember(e, fav, hoy) { proximoDeMisEquipos(e.partidos, fav, hoy) }
    var calendario by remember { mutableStateOf(false) }
    val fechaMostrada = elegido ?: hoy
    fun irAlProximo() { vm.filtro = FiltroPartidos.MIOS; proximo?.let { vm.elegirDia(it) } }

    SeguirMarcadores(elegido == hoy && delDia.orEmpty().any { !it.p.jugado })
    if (calendario) DialogoCalendario(hoy, fechaMostrada, alElegir = { vm.elegirDia(it); calendario = false }, alCerrar = { calendario = false })

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().background(C.fondo).statusBarsPadding()) {
            Row(Modifier.padding(start = MARGEN, end = 4.dp).heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                Marca(22.dp); Spacer(Modifier.width(8.dp)); Text("Fuchibol", style = T.cifra(26), modifier = Modifier.weight(1f).semantics { heading() })
                BotonIcono(R.drawable.ic_buscar, "Buscar un equipo") { vm.ir(Ruta.Elegir(3)) }
                BotonIcono(R.drawable.ic_calendario, "Elegir fecha en el calendario") { calendario = true }
            }
            if (elegido != null && dias.isNotEmpty()) TiraDias(dias, elegido, hoy, { porDia[it]?.size ?: 0 }) { vm.elegirDia(it) }
            Linea()
        }
        PullToRefreshBox(vm.pedido, vm::actualizar, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), state = desplazamiento, contentPadding = PaddingValues(bottom = 20.dp)) {
                avisoVersion?.let { item(key = "version") { TarjetaVersion(vm, it) } }
                item(key = "fecha") { FilaFecha(hoy, fechaMostrada, delDia?.let { resumen(it, enJuego, hoy) }, alElegirHoy = { vm.elegirDia(hoy) }, alAbrirCalendario = { calendario = true }) }
                item(key = "filtros") { FilaFiltros(vm, filtro, enJuego, proximo?.let { { irAlProximo() } }) }
                if (sincro == Sincro.BAJANDO && !vm.pedido) item { Aviso("Buscando resultados nuevos…") }
                if (sincro == Sincro.SIN_RED) item { Aviso("Sin conexión. Estás viendo lo último que se guardó.") }
                if (sincro != Sincro.SIN_RED && sincro != Sincro.BAJANDO) frescura(vm.repo.gustos.revisado, salud)?.let { t ->
                    item(key = "frescura") { Row(Modifier.fillMaxWidth().tocar { vm.ir(Ruta.Ajustes) }.padding(MARGEN, 10.dp)) { Icono(R.drawable.ic_aviso, null, color = C.amarilla, tam = 18.dp); Spacer(Modifier.width(8.dp)); Text(t, style = T.nota, color = C.suave) } }
                }
                if (fav.isEmpty()) item(key = "activacion") { TarjetaActivacion(vm) }
                if (delDia == null) { item(key = "carga") { Esqueleto(7, dice = "Cargando los partidos") }; return@LazyColumn }
                if (elegido == null) {
                    item { Vacio("No hay partidos en el calendario", "Puedes armar cualquier partido en el Simulador.") }
                    return@LazyColumn
                }
                if (delDia.isEmpty()) {
                    item(key = "vacio-dia") {
                        Vacio("No hay partidos este día", "Prueba con otra fecha o vuelve a hoy.", accion = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BotonVacio("Ir a hoy") { vm.elegirDia(hoy) }
                                if (proximo != null) BotonVacio("Próximo de mis equipos") { irAlProximo() }
                            }
                        })
                    }
                    return@LazyColumn
                }
                if (visibles.isEmpty()) {
                    val titulo = when (filtro) { FiltroPartidos.MIOS -> "No hay partidos de tus equipos este día"; FiltroPartidos.VIVO -> "No se está jugando nada ahora"; else -> "No hay partidos con campana este día" }
                    val texto = if (filtro != FiltroPartidos.CAMPANA) "Puedes ver todos los partidos del día." else "Marca un partido con la campana o vuelve a ver todos."
                    item(key = "vacio-filtro") { Vacio(titulo, texto, accion = { BotonVacio("Ver todos") { vm.filtro = FiltroPartidos.TODOS } }) }
                    return@LazyColumn
                }
                val mios = visibles.filter { it.p.local in fav || it.p.visita in fav }
                val estelar = (mios.ifEmpty { visibles }).filter { !it.p.jugado && !it.p.aplazado }.minWithOrNull(compareBy({ Estado.orden(it.p.div) }, { -(e.copas.fuerza(it.p.local) + e.copas.fuerza(it.p.visita)) }))
                if (estelar != null) item(key = "estelar") { Estelar(estelar, mios.isNotEmpty()) { vm.ir(Ruta.Partido(estelar.p.cruce(e))) } }
                val resto = visibles.filter { it !== estelar }
                val m2 = resto.filter { it in mios }
                if (m2.isNotEmpty()) { stickyHeader(key = "tuyos") { CabezaLiga(null, "Tus equipos", "", m2) }; partidos(m2, vm, e) }
                for ((div, ps) in (resto - m2.toSet()).groupBy { it.p.div }.toSortedMap(compareBy({ Estado.orden(it) }, { it }))) {
                    val g = e.ligas[div]; val abrir = { if (vm.liga != div) { vm.liga = div; vm.vista = 0 }; vm.pestana = 2 }
                    stickyHeader(key = "liga$div") { if (g != null) CabezaLiga(e.paisDe(g).first, g.nombre, e.paisDe(g).second, ps, alTocar = abrir) else CabezaLiga(e.banderaDe(div), e.competencia(div), ps.map { nombreEtapa(it.p.copa!!.etapa) }.distinct().singleOrNull().orEmpty(), ps, true, abrir) }
                    partidos(ps, vm, e)
                }
                item { Procedencia(visibles, hoy) }
            }
        }
    }
}

private fun LazyListScope.partidos(ps: List<Renglon>, vm: Modelo, e: Estado) = filas(ps, { e.clave(it.p) }, sangria = HORA) { _, r -> FilaPartido(r) { vm.ir(Ruta.Partido(r.p.cruce(e))) } }

@Composable
private fun Aviso(t: String) = Text(t, style = T.nota, color = C.suave, modifier = Modifier.padding(MARGEN, 8.dp))

/** "31 partidos, 2 en juego". Lo que hay ese día, en una línea. */
private fun resumen(l: List<Renglon>, enJuego: Int, hoy: LocalDate): String {
    if (l.isEmpty()) return ""
    val fin = l.count { it.p.jugado }; val n = if (l.size == 1) "1 partido" else "${l.size} partidos"; val medidos = l.filter { it.p.jugado && it.pred != null }
    val bien = medidos.count { r -> r.pred!!.indices.maxBy { r.pred[it] } == signoDe(r.p.gl!!, r.p.gv!!) }
    return n + when { enJuego > 0 -> ", $enJuego en juego"; fin == l.size && medidos.isNotEmpty() -> ". El modelo acertó $bien de ${medidos.size}"; fin in 1 until l.size -> ", $fin ${if (fin == 1) "terminado" else "terminados"}"; else -> "" }
}

/** La fecha que se está viendo, como titular; al tocarla se abre el calendario. Si no es hoy, al lado está el regreso. */
@Composable
private fun FilaFecha(hoy: LocalDate, mostrada: LocalDate, resumen: String?, alElegirHoy: () -> Unit, alAbrirCalendario: () -> Unit) {
    val texto = fechaCabecera(hoy, mostrada)
    Row(Modifier.fillMaxWidth().padding(start = MARGEN - 4.dp, end = MARGEN, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clip(ESQUINA).tocar { alAbrirCalendario() }.semantics(true) { contentDescription = "Fecha seleccionada: $texto. Abrir calendario" }.padding(4.dp, 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Nombre(fechaTitulo(hoy, mostrada), T.pantalla, C.tinta, Modifier.weight(1f, false), lineas = 1, minimo = 18, centro = false); Icono(R.drawable.ic_abajo, null, color = C.suave, tam = 24.dp) }
            if (!resumen.isNullOrEmpty()) Text(resumen, style = T.nota, color = C.suave)
        }
        if (mostrada != hoy) { Spacer(Modifier.width(8.dp)); Opcion("Hoy", false, descripcion = "Ir a hoy", alTocar = alElegirHoy) }
    }
}

/** Filtros del día elegido y, fijo a la derecha para que se vea también en pantallas chicas, el salto al próximo partido de un equipo favorito. */
@Composable
private fun FilaFiltros(vm: Modelo, filtro: FiltroPartidos, enJuego: Int, alProximo: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = MARGEN), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Opcion("Todos", filtro == FiltroPartidos.TODOS) { vm.filtro = FiltroPartidos.TODOS }
            if (enJuego > 0 || filtro == FiltroPartidos.VIVO) Opcion("En vivo $enJuego", filtro == FiltroPartidos.VIVO, vivo = true) { vm.filtro = FiltroPartidos.VIVO }
            Opcion("Mis equipos", filtro == FiltroPartidos.MIOS) { vm.filtro = FiltroPartidos.MIOS }
            Opcion("Con campana", filtro == FiltroPartidos.CAMPANA) { vm.filtro = FiltroPartidos.CAMPANA }
        }
        if (alProximo != null) Row(Modifier.heightIn(min = 40.dp).clip(ESQUINA).tocar(Role.Button, alProximo).semantics(true) { contentDescription = "Ir al próximo partido de mis equipos" }.padding(start = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Próximo", style = T.cifra(14), maxLines = 1); Icono(R.drawable.ic_derecha, null, tam = 20.dp)
        }
    }
}

@Composable
private fun Procedencia(l: List<Renglon>, hoy: LocalDate) {
    val faltan = l.count { !it.p.jugado && !it.p.aplazado && it.p.fechaLocal(ZONA) < hoy }
    if (faltan > 0) Text("A ${if (faltan == 1) "un partido" else "$faltan partidos"} de este día todavía no le${if (faltan == 1) "" else "s"} llega el marcador. Desliza hacia abajo para buscarlo.", style = T.nota, color = C.suave, modifier = Modifier.padding(MARGEN, 16.dp))
}

@Composable
private fun BotonVacio(texto: String, alTocar: () -> Unit) = Opcion(texto, false, alTocar = alTocar)

@Composable
private fun TiraDias(dias: List<LocalDate>, elegido: LocalDate, hoy: LocalDate, cuantos: (LocalDate) -> Int, alElegir: (LocalDate) -> Unit) {
    val tope = remember(dias) { dias.maxOf(cuantos).coerceAtLeast(1) }
    val i = dias.indexOf(elegido)
    // Si el día elegido no está en la tira (un día sin partidos), se desplaza al más cercano y no se marca ninguno.
    val cerca = if (i >= 0) i else dias.indexOfFirst { it > elegido }.let { if (it >= 0) it else dias.lastIndex }.coerceAtLeast(0)
    val estado = rememberLazyListState((cerca - 2).coerceAtLeast(0))
    LaunchedEffect(i, dias.size) {
        if (i >= 0) { if (estado.layoutInfo.visibleItemsInfo.none { it.index == i }) estado.scrollToItem((i - 2).coerceAtLeast(0)) }
        else if (estado.layoutInfo.visibleItemsInfo.none { it.index == cerca }) estado.scrollToItem((cerca - 2).coerceAtLeast(0))
    }
    LazyRow(state = estado, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = MARGEN - 6.dp, end = MARGEN - 6.dp, bottom = 8.dp)) {
        items(dias, key = { it.toEpochDay() }) { d ->
            val si = d == elegido; val n = cuantos(d)
            Column(Modifier.width(52.dp).clip(ESQUINA).background(if (si) C.acento else Color.Transparent).tocar(Role.Tab) { alElegir(d) }.semantics(true) { selected = si; contentDescription = fechaCabecera(hoy, d); stateDescription = if (n == 1) "1 partido" else "$n partidos" }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val c = if (si) C.sobreAcento else C.tinta
                Text(if (d == hoy) "Hoy" else d.format(DIA).replace(".", "").replaceFirstChar { it.uppercase() }, style = T.cifra(12, if (d == hoy) FontWeight.Bold else FontWeight.Medium), color = if (d == hoy || si) c else C.suave, modifier = Modifier.clearAndSetSemantics { })
                Text("${d.dayOfMonth}", style = T.cifra(24), color = c, modifier = Modifier.clearAndSetSemantics { })
                // qué tan cargado está el día
                Box(Modifier.padding(top = 2.dp).size((4 + 28 * kotlin.math.sqrt(n / tope.toFloat())).dp, 2.dp).background(c.copy(alpha = if (si) .9f else .35f)))
            }
        }
    }
}

/** El partido del día, sobre la pizarra. */
@Composable
private fun Estelar(r: Renglon, mio: Boolean, alTocar: () -> Unit) = Pizarra(Modifier.padding(top = 14.dp)) { ConColores(r.p.local, r.p.visita) {
    val e = LocalEstado.current; val p = r.p; val vivo = enVivo(p)
    Column(Modifier.fillMaxWidth().tocar(alTocar = alTocar).padding(MARGEN, 14.dp, MARGEN, 18.dp)) {
        Row(Modifier.fillMaxWidth()) { Text(if (mio) "Tu equipo" else "Partido destacado", style = T.fuerte, modifier = Modifier.weight(1f)); Text(e.competencia(p.div), style = T.nota, color = C.suave) }
        Spacer(Modifier.height(18.dp))
        Row {
            Lado(p.local, Modifier.weight(1f), 72)
            Column(Modifier.widthIn(min = 104.dp).padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (vivo != null) { Tablero("${vivo.local.goles}", "${vivo.visita.goles}", 56); Spacer(Modifier.height(2.dp)); Ahora(vivo.minuto, vivo.terminado, 15) }
                else { val h = p.hora(ZONA); Text(h ?: "Hora por definir", style = T.cifra(if (h != null) 42 else 18), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 104.dp)); Text("Pronóstico ${r.marcador!!.local}-${r.marcador.visita}", style = T.chico, color = C.suave, modifier = Modifier.padding(top = 2.dp)) }
            }
            Lado(p.visita, Modifier.weight(1f), 72)
        }
        Spacer(Modifier.height(16.dp)); Bloques(p.local, p.visita, r.pred!!)
    }
} }

/** Ancho de la columna de la hora, y del bloque del pronóstico con sus tres cifras. */
private val HORA = 64.dp
private val TRES = 92.dp

@Composable
private fun CabezaLiga(bandera: String?, nombre: String, pais: String, ps: List<Renglon>, copa: Boolean = false, alTocar: (() -> Unit)? = null) {
    Column(Modifier.background(C.fondo).padding(top = 22.dp)) {
        Filete(Modifier.padding(horizontal = MARGEN))
        Row(Modifier.fillMaxWidth().then(if (alTocar != null) Modifier.clickable(onClickLabel = "Ver la competición", role = Role.Button, onClick = alTocar) else Modifier).padding(MARGEN, 8.dp, MARGEN, 7.dp).semantics(true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
            if (bandera != null) { Bandera(bandera, 18.dp); Spacer(Modifier.width(9.dp)) } else if (copa) { Icono(R.drawable.ic_copa, null, tam = 19.dp); Spacer(Modifier.width(9.dp)) }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { Text(nombre, style = T.seccion, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.width(8.dp)); Text(pais, style = T.chico, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false)) }
            if (ps.any { !it.p.jugado && it.pred != null }) Row(Modifier.width(TRES).clearAndSetSemantics { }) { for (t in listOf("1", "X", "2")) Text(t, style = T.chico, color = C.suave, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
            else if (ps.any { it.pred != null }) Text("Modelo", style = T.chico, color = C.suave, textAlign = TextAlign.End, modifier = Modifier.width(TRES))
        }
        Linea()
    }
}

@Composable
fun FilaPartido(r: Renglon, alTocar: () -> Unit) = ConColores(r.p.local, r.p.visita) {
    val vivo = enVivo(r.p); val rojo = C.vivo
    val e = LocalEstado.current; val p = r.p; val q = r.pred?.let(::pct3); val real = if (p.jugado) signoDe(p.gl!!, p.gv!!) else null
    val pasado = !p.jugado && (p.inicio ?: (p.dia * 86400L + 86400)) < System.currentTimeMillis() / 1000 - 7200
    Row(Modifier.fillMaxWidth().tocar(alTocar = alTocar).drawBehind { if (vivo?.terminado == false) drawRect(rojo, size = Size(4.dp.toPx(), size.height)) }.heightIn(min = 64.dp).padding(end = MARGEN, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(HORA).padding(start = MARGEN, end = 4.dp)) {
            if (p.jugado) { Text("Final", style = T.chico, color = C.suave); if (p.copa?.alargue != null) Text(p.copa.penales?.let { (a, b) -> "pen. $a-$b" } ?: "al. ${p.copa.alargue.first}-${p.copa.alargue.second}", style = T.chico.copy(fontSize = 11.sp), color = C.suave, maxLines = 1, softWrap = false) }
            else if (vivo != null) Ahora(vivo.minuto, vivo.terminado, if (vivo.minuto.length > 5) 11 else 13)
            else { p.hora(ZONA).let { h -> if (h != null) Text(h, style = T.cifra(14)) else if (!p.aplazado && !pasado) Text("Sin\nhora", style = T.chico, color = C.suave, modifier = Modifier.semantics { contentDescription = "Sin hora" }) }; if (p.aplazado) Text("Aplaz.", style = T.chico.copy(fontSize = 11.sp), color = C.suave, maxLines = 1, softWrap = false, modifier = Modifier.semantics { contentDescription = "Aplazado" }) else if (pasado) Text("sin dato", style = T.chico.copy(fontSize = 11.sp), color = C.suave, maxLines = 1, softWrap = false) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((t, k) in listOf(p.local to 0, p.visita to 2)) Row(verticalAlignment = Alignment.CenterVertically) {
                Escudo(t, 22.dp); Spacer(Modifier.width(9.dp))
                Text(e.nombre(t), style = if (real == k) T.fuerte else T.medio, color = if (real != null && real != k && real != 1) C.suave else C.tinta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (vivo != null) Text("${if (k == 0) vivo.local.goles else vivo.visita.goles}", style = T.cifra(21), color = if (vivo.terminado) C.tinta else C.vivo, modifier = Modifier.padding(horizontal = 8.dp))
                if (p.jugado) Text("${if (k == 0) p.gl else p.gv}", style = T.cifra(21), color = if (real != k && real != 1) C.suave else C.tinta, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
        if (q != null) {
            val mayor = r.pred.indices.maxBy { r.pred[it] }
            Column(Modifier.width(TRES).padding(start = 4.dp).semantics(true) { contentDescription = describir(e, p.local, p.visita, r.pred) + if (real == null) "" else if (mayor == real) ". El modelo acertó" else ". El modelo falló" }) {
                if (real == null) Row(Modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.Bottom) {
                    for (i in 0..2) Text("${q[i]}", style = T.cifra(if (i == mayor) 21 else 18, if (i == mayor) FontWeight.Bold else FontWeight.Medium), color = if (i == mayor) C.tinta else C.suave, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                } else Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, Arrangement.End, Alignment.CenterVertically) {
                    Text(if (mayor == real) "Acertó" else "Falló", style = T.cifra(13, FontWeight.Medium), color = if (mayor == real) C.tinta else C.suave); Spacer(Modifier.width(5.dp)); Acierto(mayor == real, 16.dp)
                }
                Spacer(Modifier.height(4.dp)); BarraTres(r.pred, 8.dp)
            }
        }
    }
}

/** Si el modelo acertó: un visto verde o una equis gris, con el texto para quien no ve la pantalla. */
@Composable
fun Acierto(ok: Boolean, tam: androidx.compose.ui.unit.Dp = 22.dp) = Box(Modifier.size(tam).background(if (ok) C.bien else C.hueco, CircleShape).semantics { contentDescription = if (ok) "El modelo acertó" else "El modelo falló" }, Alignment.Center) {
    Icono(if (ok) R.drawable.ic_visto else R.drawable.ic_equis, null, color = if (ok) sobre(C.bien) else C.suave, tam = tam * .72f)
}
