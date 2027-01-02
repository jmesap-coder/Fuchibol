package com.fuchibol.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fuchibol.app.App
import com.fuchibol.app.R
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.polla.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun cuantos(n: Int, uno: String, varios: String) = if (n == 1) "1 $uno" else "$n $varios"
private fun fechaYHora(p: Partido) = fechaCorta(p.fechaLocal(ZONA).toEpochDay().toInt()).substringBeforeLast(' ') + (p.hora(ZONA)?.let { ", $it" } ?: "")

private fun invitar(c: Context, p: Polla) = c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
    "Te invito a «${p.nombre}», mi polla de fútbol en Fuchibol.\n\nCódigo: ${p.codigo}\n\nEn la app abre Tú, luego Amigos, toca Entrar con código y pega este mensaje."), null))

/** Mientras está a la vista, sube lo propio y trae lo nuevo de los grupos. */
@Composable
private fun AlDia(vm: Modelo) {
    val app = LocalContext.current.applicationContext as App; val dueno = LocalLifecycleOwner.current; val e = LocalEstado.current; val c by vm.circulo.collectAsStateWithLifecycle()
    LaunchedEffect(e, c.uid, c.apodo, c.pollas.size) { dueno.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { app.sincronizarAmigos(); delay(60_000) } } }
}

/** El último fallo de una acción, en palabras. */
@Composable
private fun Falla(vm: Modelo) { vm.fallaPolla?.let { Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) { Icono(R.drawable.ic_aviso, null, color = C.amarilla, tam = 20.dp); Spacer(Modifier.width(8.dp)); Text(it, style = T.nota) } } }

@Composable
private fun Campo(etiqueta: String, v: String, pista: String, mayusculas: KeyboardCapitalization = KeyboardCapitalization.Sentences, listo: () -> Unit = {}, cambiar: (String) -> Unit) = Column {
    Text(etiqueta, style = T.fuerte, modifier = Modifier.clearAndSetSemantics { }); Spacer(Modifier.height(6.dp))
    Box(Modifier.fillMaxWidth().background(C.hueco, ESQUINA).padding(horizontal = 14.dp).heightIn(min = 50.dp), Alignment.CenterStart) {
        if (v.isEmpty()) Text(pista, color = C.suave, modifier = Modifier.clearAndSetSemantics { })
        BasicTextField(v, cambiar, Modifier.fillMaxWidth().semantics { contentDescription = etiqueta }, textStyle = T.medio.copy(color = C.tinta), singleLine = true, cursorBrush = SolidColor(C.tinta),
            keyboardOptions = KeyboardOptions(mayusculas, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { listo() })
    }
}

@Composable
private fun Confirmar(titulo: String, texto: String, si: String, cerrar: () -> Unit, hacer: () -> Unit) = AlertDialog(cerrar, { TextButton({ cerrar(); hacer() }) { Text(si, style = T.fuerte, color = C.mal) } },
    dismissButton = { TextButton(cerrar) { Text("Cancelar", style = T.fuerte, color = C.tinta) } }, title = { Text(titulo, style = T.titulo) }, text = { Text(texto, color = C.suave) }, shape = ESQUINA, containerColor = if (C.noche) C.hueco else C.hoja)

// ---- Tú > Amigos ----

@Composable
fun PestanaAmigos(vm: Modelo) {
    val c by vm.circulo.collectAsStateWithLifecycle(); AlDia(vm)
    when { c.uid == null -> Entrada(vm, c.ocupado); c.apodo.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) { ElegirApodo(vm, c) }; else -> MisGrupos(vm, c) }
}

@Composable
private fun Entrada(vm: Modelo, ocupado: Boolean) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Pizarra { Column(Modifier.padding(MARGEN, 26.dp, MARGEN, 24.dp)) {
            Text("Arma la polla con tus amigos", style = T.pantalla); Spacer(Modifier.height(8.dp))
            Text("Cada uno pone sus marcadores. Gana quien sume más puntos, y el modelo juega como uno más.", color = C.suave)
        } }
        Column(Modifier.padding(MARGEN, 8.dp, MARGEN, 24.dp)) {
            for ((n, t) in listOf("Crea un grupo" to "Elige las ligas y copas que cuentan y comparte el código.", "Pon tus marcadores" to "Se cierran cuando empieza cada partido. Hasta ese momento nadie ve los de los demás.", "Suma puntos" to "3 por el marcador exacto y 1 por acertar quién gana o el empate.").withIndex().map { (i, x) -> i + 1 to x }) {
                Row(Modifier.padding(vertical = 14.dp).semantics(true) { }) { Text("$n", style = T.cifra(34), modifier = Modifier.width(34.dp)); Column { Text(t.first, style = T.seccion); Text(t.second, style = T.nota, color = C.suave) } }; Linea()
            }
            Spacer(Modifier.height(20.dp)); Boton(if (ocupado) "Entrando…" else "Entrar con Google", Modifier.fillMaxWidth(), !ocupado) { vm.entrarConGoogle(ctx) }; Falla(vm)
            Spacer(Modifier.height(10.dp)); Text("La cuenta es opcional y solo sirve para jugar con amigos. Todo lo demás funciona igual sin entrar.", style = T.fuerte); Spacer(Modifier.height(8.dp)); Text("Tus amigos solo ven el apodo que elijas. Tu correo queda guardado en la cuenta, pero no se le muestra a nadie. Puedes borrar todo cuando quieras.", style = T.nota, color = C.suave)
        }
    }
}

@Composable
private fun ElegirApodo(vm: Modelo, c: Circulo, alListo: () -> Unit = {}) = Column(Modifier.padding(MARGEN, 24.dp)) {
    var a by rememberSaveable { mutableStateOf(c.apodo.ifEmpty { vm.nombreGoogle.take(20) }) }; fun guardar() { if (a.isNotBlank() && !c.ocupado) vm.conAmigos({ alListo() }) { it.llamarse(a) } }
    Text("¿Cómo te van a ver?", style = T.titulo); Text("Es el nombre que sale en la tabla de tus grupos.", color = C.suave); Spacer(Modifier.height(18.dp))
    Campo("Tu apodo", a, "Por ejemplo, Juancho", KeyboardCapitalization.Words, ::guardar) { a = it.take(20) }; Falla(vm)
    Spacer(Modifier.height(16.dp)); Boton(if (c.ocupado) "Guardando…" else "Guardar apodo", Modifier.fillMaxWidth(), a.isNotBlank() && !c.ocupado, ::guardar)
}

@Composable
private fun MisGrupos(vm: Modelo, c: Circulo) {
    val e = LocalEstado.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (c.sinRed) item { SinRed() }
        if (c.pollas.isEmpty()) item { Vacio("Todavía no tienes grupos", "Crea uno y comparte el código, o entra con el que te enviaron.") } else {
            item { Titulo("Tus grupos") }
            filas(c.pollas, { it.id }) { _, p -> FilaGrupo(vm, e, p, c.uid!!) { vm.fallaPolla = null; vm.ir(Ruta.Polla(p.id)) } }
        }
        item { Column(Modifier.padding(MARGEN, 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Boton("Crear un grupo", Modifier.fillMaxWidth()) { vm.fallaPolla = null; vm.ir(Ruta.ArmarPolla(null)) }; BotonLinea("Entrar con código", Modifier.fillMaxWidth()) { vm.fallaPolla = null; vm.ir(Ruta.EntrarPolla) }
            Spacer(Modifier.height(10.dp)); Filete()
            Row(Modifier.fillMaxWidth().tocar { vm.fallaPolla = null; vm.ir(Ruta.Cuenta) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icono(R.drawable.ic_persona, null); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text("Juegas como ${c.apodo}", style = T.seccion, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("Apodo, sesión y datos", style = T.nota, color = C.suave) }; Icono(R.drawable.ic_derecha, null, color = C.suave)
            }
        } }
    }
}

@Composable
private fun SinRed() = Row(Modifier.fillMaxWidth().background(C.hueco).padding(MARGEN, 10.dp), verticalAlignment = Alignment.CenterVertically) { Icono(R.drawable.ic_aviso, null, color = C.amarilla, tam = 20.dp); Spacer(Modifier.width(10.dp)); Text("Los grupos no se pudieron actualizar. Ves lo último que se guardó; tus marcadores suben cuando vuelva la conexión.", style = T.nota) }

@Composable
private fun FilaGrupo(vm: Modelo, e: Estado, p: Polla, yo: String, alTocar: () -> Unit) {
    val t = remember(e, p) { p.tabla(e) }; val mio = t.firstOrNull { it.uid == yo }; val lider = t.first(); val jugados = t.maxOf { it.jugados }
    Row(Modifier.fillMaxWidth().tocar(alTocar = alTocar).heightIn(min = 76.dp).padding(MARGEN, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        FotoGrupo(vm, p, 48.dp); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.nombre, style = T.seccion, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(cuantos(p.miembros.size, "persona", "personas") + " y el modelo. " + (if (jugados == 0) "Aún sin partidos jugados." else if (lider.uid == yo) "Vas adelante." else "Adelante va ${lider.apodo}, con ${lider.puntos}."), style = T.nota, color = C.suave, maxLines = 2)
        }
        if (mio != null && jugados > 0) { Spacer(Modifier.width(12.dp)); Column(Modifier.semantics(true) { contentDescription = "Vas de número ${mio.puesto}, con ${cuantos(mio.puntos, "punto", "puntos")}" }, horizontalAlignment = Alignment.End) { Text("${mio.puesto}.º", style = T.cifra(30)); Text(cuantos(mio.puntos, "punto", "puntos"), style = T.chico, color = C.suave) } }
        Spacer(Modifier.width(6.dp)); Icono(R.drawable.ic_derecha, null, color = C.suave)
    }
}

// ---- un grupo ----

@Composable
fun PantallaPolla(vm: Modelo, id: String) {
    val c by vm.circulo.collectAsStateWithLifecycle(); val p = c.pollas.firstOrNull { it.id == id }; val e = LocalEstado.current; val ctx = LocalContext.current; AlDia(vm)
    if (p == null || c.uid == null) { Column(Modifier.fillMaxSize().statusBarsPadding()) { BarraArriba("Grupo", vm::volver); Vacio("Ya no estás en este grupo", "Salió de tu lista o lo borraron.") }; return }
    val yo = c.uid!!; var ver by rememberSaveable { mutableIntStateOf(0) }; val t = remember(e, p) { p.tabla(e) }; val cotejos = remember(e, p) { p.cotejos(e) }
    val ahora = System.currentTimeMillis() / 1000; SeguirMarcadores(cotejos.any { !it.partido.jugado && it.partido.inicio != null && ahora - it.partido.inicio in -600..4 * 3600 })
    Column(Modifier.fillMaxSize()) {
        Pizarra(arriba = true) { Column(Modifier.statusBarsPadding()) {
            BarraArriba(cuantos(p.miembros.size, "persona", "personas") + " y el modelo", vm::volver) {
                if (yo == p.dueno) BotonIcono(R.drawable.ic_foto, "Cambiar foto, nombre o competiciones") { vm.fallaPolla = null; vm.ir(Ruta.ArmarPolla(p.id)) }
                BotonIcono(R.drawable.ic_compartir, "Compartir invitación") { invitar(ctx, p) }
            }
            Row(Modifier.padding(MARGEN, 4.dp, MARGEN, 14.dp), verticalAlignment = Alignment.CenterVertically) { if (p.foto.isNotEmpty()) { FotoGrupo(vm, p, 64.dp); Spacer(Modifier.width(14.dp)) }; Column { Nombre(p.nombre, T.pantalla, C.tinta, lineas = 1, minimo = 20, centro = false); Text(resumen(t, yo), color = C.suave) } }
            Pestanas(listOf("Tabla", "Partidos", "Grupo"), ver) { ver = it }
        } }
        if (c.sinRed) SinRed()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.add(WindowInsets(bottom = 24.dp)).asPaddingValues()) { when (ver) { 0 -> tabla(t, yo, p, ctx); 1 -> partidos(vm, e, p, yo, cotejos); else -> grupo(vm, e, p, yo, ctx, c.ocupado) } }
    }
}

private fun resumen(t: List<Lugar>, yo: String): String {
    val mio = t.firstOrNull { it.uid == yo } ?: return ""; val n = t.maxOf { it.jugados }; if (n == 0) return "Todavía no se ha jugado ningún partido del grupo."
    val lider = t.first { it.uid != yo }
    return (if (mio.puesto == 1) { if (lider.puesto == 1) "Vas adelante, empatado con ${lider.apodo}" else "Vas adelante por ${cuantos(mio.puntos - lider.puntos, "punto", "puntos").let { if (mio.puntos == lider.puntos) "marcadores exactos" else it }}" }
        else "Vas de ${mio.puesto}.º, " + (t.first().puntos - mio.puntos).let { if (it == 0) "igual en puntos que ${t.first().apodo}" else "a ${cuantos(it, "punto", "puntos")} de ${t.first().apodo}" }) + ". ${cuantos(n, "partido jugado", "partidos jugados")}."
}

/** Los tres primeros, cada uno en su escalón: el primero al centro y más alto, el segundo a la izquierda y el tercero a la derecha. */
@Composable
private fun Podio(l: List<Lugar>, yo: String) = Row(Modifier.fillMaxWidth().padding(MARGEN, 24.dp, MARGEN, 0.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
    for (i in listOf(1, 0, 2)) { val x = l[i]; val primero = i == 0; val fondo = if (primero) C.acento else C.hueco; val letra = if (primero) C.sobreAcento else C.tinta
        Column(Modifier.weight(1f).semantics { traversalIndex = i.toFloat() }.clearAndSetSemantics { traversalIndex = i.toFloat(); contentDescription = voz(x, yo) }, horizontalAlignment = Alignment.CenterHorizontally) {
            if (x.uid == null) { Marca(18.dp); Spacer(Modifier.height(4.dp)) }
            Nombre(x.apodo, if (primero) T.seccion else T.fuerte, C.tinta, Modifier.fillMaxWidth(), lineas = 2, minimo = 12)
            if (x.uid == yo) Text("tú", style = T.chico, color = C.suave)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().heightIn(min = listOf(156, 122, 98)[i].dp).background(fondo).padding(4.dp, 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${x.puntos}", style = T.cifra(if (primero) 56 else 38), color = letra, maxLines = 1, softWrap = false); Text(if (x.puntos == 1) "punto" else "puntos", style = T.chico, color = letra)
                Spacer(Modifier.height(4.dp)); Nombre("${x.puesto}.º · " + cuantos(x.exactos, "exacto", "exactos"), T.chico, letra.copy(alpha = .8f), lineas = 1, minimo = 9)
            }
        } }
}

private fun voz(x: Lugar, yo: String) = "Puesto ${x.puesto}, ${if (x.uid == yo) "tú" else x.apodo}: ${cuantos(x.puntos, "punto", "puntos")}, ${cuantos(x.exactos, "marcador exacto", "marcadores exactos")} y ${cuantos(x.aciertos, "acierto", "aciertos")} en ${cuantos(x.jugados, "partido", "partidos")}"

/** La foto del grupo, o sus iniciales si no tiene. */
@Composable
private fun FotoGrupo(vm: Modelo, p: Polla, tam: androidx.compose.ui.unit.Dp) {
    val c by vm.circulo.collectAsStateWithLifecycle(); val f = remember(p.id, p.foto, c.fotos) { vm.amigos?.foto(p) }
    val b by produceState<ImageBitmap?>(null, f) { value = f?.let { withContext(Dispatchers.IO) { abrirFoto(it.readBytes()) } } }
    Cuadro(b, p.nombre, tam)
}

@Composable
private fun Cuadro(b: ImageBitmap?, nombre: String, tam: androidx.compose.ui.unit.Dp) = Box(Modifier.size(tam).clip(ESQUINA).background(C.hueco).clearAndSetSemantics { }, Alignment.Center) {
    if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else Text(nombre.split(' ').filter { x -> x.firstOrNull()?.isLetterOrDigit() == true }.let { l -> l.filter { it.length > 3 }.ifEmpty { l } }.take(2).joinToString("") { it.take(1).uppercase() }, style = T.cifra((tam.value * .42f).toInt()), color = C.suave)
}

/** Pantalla angosta o letra grande: la tabla deja los exactos para la voz y el detalle de cada partido. */
@Composable
private fun angosta() = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp / it.fontScale } < 320

private fun LazyListScope.tabla(t: List<Lugar>, yo: String, p: Polla, ctx: Context) {
    // sin partidos jugados no hay a quién subir al podio
    val podio = if (t.size >= 3 && t.any { it.jugados > 0 }) t.take(3) else emptyList(); val resto = t.drop(podio.size)
    if (podio.isNotEmpty()) item { Podio(podio, yo) }
    if (resto.isNotEmpty()) item { Row(Modifier.fillMaxWidth().padding(MARGEN, 16.dp, MARGEN, 8.dp).clearAndSetSemantics { }) { Spacer(Modifier.weight(1f)); for ((x, w) in listOf("Exactos" to 62, "Aciertos" to 66, "Pts" to 44).drop(if (angosta()) 1 else 0)) Text(x, maxLines = 1, softWrap = false, style = T.chico, color = C.suave, textAlign = TextAlign.End, modifier = Modifier.width(w.dp)) }; Linea() }
    filas(resto, { it.uid ?: "modelo" }) { _, x ->
        val mio = x.uid == yo
        Row(Modifier.fillMaxWidth().background(if (mio) C.hueco else Color.Transparent).heightIn(min = 52.dp).padding(MARGEN, 8.dp).clearAndSetSemantics { contentDescription = voz(x, yo) }, verticalAlignment = Alignment.CenterVertically) {
            Text("${x.puesto}", style = T.cifra(18, if (mio) FontWeight.Bold else FontWeight.Medium), color = if (mio) C.tinta else C.suave, modifier = Modifier.width(30.dp))
            if (x.uid == null) { Marca(16.dp); Spacer(Modifier.width(8.dp)) }
            Column(Modifier.weight(1f)) { Nombre(if (mio) "${x.apodo} (tú)" else x.apodo, if (mio) T.fuerte else T.medio, C.tinta, lineas = 1, minimo = 11, centro = false); Nombre(cuantos(x.jugados, "marcador", "marcadores"), T.chico, C.suave, lineas = 1, minimo = 9, centro = false) }
            if (!angosta()) Text("${x.exactos}", style = T.cifra(17, FontWeight.Medium), color = C.suave, textAlign = TextAlign.End, modifier = Modifier.width(62.dp)); Text("${x.aciertos}", style = T.cifra(17, FontWeight.Medium), color = C.suave, textAlign = TextAlign.End, modifier = Modifier.width(66.dp))
            Text("${x.puntos}", style = T.cifra(24), textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
        }
    }
    item { Column(Modifier.padding(MARGEN, 14.dp)) {
        Text("3 puntos por el marcador exacto y 1 por acertar quién gana o el empate. Si hay empate en puntos, va primero quien tenga más exactos, que también suman como aciertos. Cuentan los 90 minutos.", style = T.nota, color = C.suave)
        if (p.miembros.size == 1) { Spacer(Modifier.height(18.dp)); Boton("Invitar amigos", Modifier.fillMaxWidth()) { invitar(ctx, p) } }
    } }
}

private fun LazyListScope.partidos(vm: Modelo, e: Estado, p: Polla, yo: String, l: List<Cotejado>) {
    val ahora = System.currentTimeMillis() / 1000; val hoy = (ahora / 86400).toInt()
    val empezo = { c: Cotejado -> c.cita.inicio.epochSecond <= ahora || cierre(c.partido).epochSecond <= ahora }
    val jugando = l.filter { !it.partido.jugado && empezo(it) && it.partido.dia >= hoy - 7 }.sortedByDescending { it.cita.inicio }; val listos = l.filter { it.partido.jugado }.sortedByDescending { it.partido.inicio ?: (it.partido.dia * 86400L) }.take(60)
    val porJugar = e.partidos.filter { !it.jugado && !it.aplazado && it.div in p.torneos && it.dia <= hoy + 10 && cierre(it).epochSecond > ahora }.sortedWith(compareBy({ it.inicio ?: (it.dia * 86400L) }, { Estado.orden(it.div) })).take(40)
    if (jugando.isNotEmpty()) { item { Titulo("Empezaron") }; filas(jugando, { "j" + it.cita.id }) { _, c -> Destapado(vm, e, p, yo, c, true) } }
    item { Titulo("Por jugar", "Toca uno y pon tu marcador. Vale para todos tus grupos.") }
    if (porJugar.isEmpty()) item { Text("No hay partidos de estas competiciones en los próximos 10 días.", color = C.suave, modifier = Modifier.padding(MARGEN, 8.dp)) }
    filas(porJugar, { "p" + e.clave(it) }, sangria = 0.dp) { _, x -> PorPoner(vm, e, p, x) }
    if (listos.isNotEmpty()) { item { Titulo("Terminados") }; filas(listos, { "t" + it.cita.id }) { _, c -> Destapado(vm, e, p, yo, c, false) } }
}

@Composable
private fun PorPoner(vm: Modelo, e: Estado, p: Polla, x: Partido) {
    val g by vm.repo.gustos.pronosticos.collectAsStateWithLifecycle(); val k = e.clave(x); val m = g[k]; val r = remember(e, x) { e.predecir(x) }
    val estado = if (m == null) "" else if (p.tiene(e, m)) "Tu marcador · " else "Tu marcador, por subir · "
    FilaCotejo(x.local, x.visita, m?.gl, m?.gv, r, "$estado${e.competencia(x.div)} · ${fechaYHora(x)}") { a, b -> if (a != null && b != null) vm.repo.gustos.guardar(Pronostico(k, x.div, x.local, x.visita, x.dia, a, b, r.marcador.local, r.marcador.visita)) }
}

/** Un partido que ya empezó: el mío a la vista y los de todos al tocarlo. */
@Composable
private fun Destapado(vm: Modelo, e: Estado, p: Polla, yo: String, c: Cotejado, abiertoYa: Boolean) {
    var abierto by rememberSaveable(c.cita.id) { mutableStateOf(abiertoYa) }; val x = c.partido; val vivo = enVivo(x); val mia = c.jugadas?.get(yo); val n = c.puntosDe(yo)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().tocar { abierto = !abierto }.semantics(true) { stateDescription = if (abierto) "Abierto" else "Cerrado" }.padding(MARGEN, 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Escudo(x.local, 26.dp); Spacer(Modifier.width(4.dp)); Escudo(x.visita, 26.dp); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${e.nombre(x.local)} - ${e.nombre(x.visita)}", style = T.fuerte, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text((if (x.jugado) "Final ${x.gl}-${x.gv}" else if (vivo != null) "${vivo.minuto}, ${vivo.local.goles}-${vivo.visita.goles}" else fechaYHora(x)) + if (mia != null) ". Tú ${mia.gl}-${mia.gv}" else ". No pusiste marcador", style = T.nota, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (n != null) Suma(n); Spacer(Modifier.width(6.dp)); Icono(R.drawable.ic_abajo, null, Modifier.rotate(if (abierto) 180f else 0f), C.suave, 22.dp)
        }
        AnimatedVisibility(abierto) { Column(Modifier.padding(start = MARGEN + 66.dp, end = MARGEN + 28.dp, bottom = 12.dp)) {
            Jugadas(p, c, yo); Text("Ver el partido", style = T.fuerte, modifier = Modifier.clip(ESQUINA).tocar { vm.ir(Ruta.Partido(x.cruce(e))) }.heightIn(min = 44.dp).wrapContentHeight())
        } }
    }
}

@Composable
private fun Suma(n: Int) = Text(if (n > 0) "+$n" else "0", style = T.cifra(24), color = if (n > 0) C.bien else C.suave)

/** Lo que puso cada uno en un partido que ya empezó. */
@Composable
private fun Jugadas(p: Polla, c: Cotejado, yo: String) {
    val j = c.jugadas; if (j == null) { Text("Los marcadores de los demás llegan en un momento.", style = T.nota, color = C.suave, modifier = Modifier.padding(vertical = 6.dp)); return }
    val l = p.miembros.mapNotNull { m -> j[m.uid]?.let { Triple(if (m.uid == yo) "Tú" else m.apodo, it, c.puntosDe(m.uid)) } }.sortedWith(compareBy({ -(it.third ?: 0) }, { it.first.lowercase() }))
    @Composable fun fila(n: String, m: String, q: Int?, nota: String? = null) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(true) { }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(n, style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis); if (nota != null) Text(nota, style = T.chico, color = C.suave) }; Text(m, style = T.cifra(19)); if (q != null) Text(if (q > 0) "+$q" else "0", style = T.cifra(16), color = if (q > 0) C.bien else C.suave, textAlign = TextAlign.End, modifier = Modifier.width(38.dp))
    }
    for ((n, x, q) in l) fila(n, "${x.gl}-${x.gv}", q, if (c.vale(x)) null else "Puesto con el partido empezado: no cuenta")
    fila("Modelo", "${c.cita.ml}-${c.cita.mv}", c.puntosModelo); val faltan = p.miembros.count { it.uid !in j }
    if (faltan > 0) Text(if (faltan == 1) "1 persona no puso marcador." else "$faltan personas no pusieron marcador.", style = T.nota, color = C.suave, modifier = Modifier.padding(top = 2.dp))
}

private fun LazyListScope.grupo(vm: Modelo, e: Estado, p: Polla, yo: String, ctx: Context, ocupado: Boolean) {
    item { Seccion("Invitar") {
        Text("Código para entrar", style = T.nota, color = C.suave); Text(p.codigo, style = T.cifra(44), modifier = Modifier.semantics { contentDescription = "Código: " + p.id.toList().joinToString(" ") })
        Text("Quien tenga el código puede entrar. Compártelo solo con quien quieras en el grupo.", style = T.nota, color = C.suave); Spacer(Modifier.height(12.dp)); Boton("Compartir invitación", Modifier.fillMaxWidth()) { invitar(ctx, p) }; Falla(vm)
    } }
    item { Titulo("Personas") }
    filas(p.miembros, { "m" + it.uid }) { _, m ->
        var seguro by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = MARGEN, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) { Text(if (m.uid == yo) "${m.apodo} (tú)" else m.apodo, style = T.fuerte, maxLines = 1, overflow = TextOverflow.Ellipsis); if (m.uid == p.dueno) Text("Administra el grupo", style = T.nota, color = C.suave) }
            if (yo == p.dueno && m.uid != yo) BotonIcono(R.drawable.ic_equis, "Sacar a ${m.apodo}", C.suave) { if (!ocupado) seguro = true }
        }
        if (seguro) Confirmar("¿Sacar a ${m.apodo}?", "Se borran sus marcadores del grupo y no podrá volver a entrar.", "Sacar", { seguro = false }) { vm.conAmigos { it.sacar(p.id, m.uid) } }
    }
    item { Seccion("Competiciones que cuentan") { Text(p.torneos.mapNotNull { k -> if (k in e.ligas || k in e.torneos) e.competencia(k) else null }.joinToString(", ") + "."); if (yo == p.dueno) { Spacer(Modifier.height(12.dp)); BotonLinea("Cambiar foto, nombre o competiciones", Modifier.fillMaxWidth()) { vm.fallaPolla = null; vm.ir(Ruta.ArmarPolla(p.id)) } } } }
    item { var seguro by remember { mutableStateOf(false) }; val sola = p.miembros.size == 1
        Column(Modifier.padding(MARGEN, 26.dp)) { BotonLinea(if (sola) "Borrar el grupo" else "Salir del grupo", Modifier.fillMaxWidth(), color = C.mal) { if (!ocupado) seguro = true } }
        if (seguro) Confirmar(if (sola) "¿Borrar «${p.nombre}»?" else "¿Salir de «${p.nombre}»?", if (sola) "Se borra con todos sus marcadores. No se puede deshacer." else "Se borran tus marcadores y tus puntos en este grupo, y no se pueden recuperar." + if (yo == p.dueno) " ${p.miembros.first { it.uid != yo }.apodo} queda a cargo." else "", if (sola) "Borrar" else "Salir", { seguro = false }) { vm.conAmigos({ vm.volver() }) { it.salir(p.id) } }
    }
}

// ---- crear, entrar y la cuenta ----

/** Crea un grupo o, con [id], cambia uno. */
@Composable
fun ArmarPolla(vm: Modelo, id: String?) {
    val c by vm.circulo.collectAsStateWithLifecycle(); val p = c.pollas.firstOrNull { it.id == id }; val e = LocalEstado.current; val b = remember(e) { Buscador(e) }; val favoritas = vm.repo.gustos.tablas.collectAsStateWithLifecycle().value
    var nombre by rememberSaveable { mutableStateOf(p?.nombre.orEmpty()) }; var sel by rememberSaveable { mutableStateOf(p?.torneos ?: emptyList()) }; var q by rememberSaveable { mutableStateOf("") }; val antes = remember { p?.torneos.orEmpty() }
    val ctx = LocalContext.current; val ambito = rememberCoroutineScope()
    // nula: no se ha tocado; vacía: se quitó
    var foto by rememberSaveable { mutableStateOf<ByteArray?>(null) }; val elegir = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) ambito.launch { val x = withContext(Dispatchers.IO) { achicar(ctx, u) }; if (x != null) { foto = x; vm.fallaPolla = null } else vm.fallaPolla = "Esa imagen no se pudo abrir. Prueba con otra." } }
    val vista = remember(foto) { foto?.takeIf { it.isNotEmpty() }?.let(::abrirFoto) }; val hay = if (foto != null) foto!!.isNotEmpty() else p?.foto?.isNotEmpty() == true
    val l = remember(q, b, favoritas) { (if (q.isNotBlank()) b.buscar(q) else b.todas.sortedBy { if (it.codigo in antes) 0 else if (it.codigo in favoritas) 1 else 2 }).filter { it.codigo != MUNDO } }
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) { BarraArriba(if (id == null) "Crear un grupo" else "Cambiar el grupo", vm::volver) }
        LazyColumn(Modifier.weight(1f)) {
            item { Row(Modifier.padding(MARGEN, 12.dp, MARGEN, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (foto == null && p != null) FotoGrupo(vm, p, 84.dp) else Cuadro(vista, nombre, 84.dp); Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BotonLinea(if (hay) "Cambiar foto" else "Agregar foto", Modifier.fillMaxWidth(), R.drawable.ic_foto) { elegir.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    if (hay) Text("Quitar foto", style = T.fuerte, color = C.suave, modifier = Modifier.clip(ESQUINA).tocar { foto = ByteArray(0) }.heightIn(min = 44.dp).wrapContentHeight())
                }
            } }
            item { Column(Modifier.padding(MARGEN, 12.dp, MARGEN, 0.dp)) { Campo("Nombre del grupo", nombre, "Por ejemplo, Los del barrio") { nombre = it.take(30) } } }
            item { Titulo("¿Qué competiciones cuentan?", "Con pocas es más fácil que todos pongan sus marcadores.") }; item { CampoBuscar(q, "Liga, copa, país o equipo") { q = it } }
            if (l.isEmpty()) item { Text("Ninguna coincide.", color = C.suave, modifier = Modifier.padding(MARGEN, 8.dp)) }
            filas(l, { it.codigo }, sangria = 58.dp) { _, d ->
                val si = d.codigo in sel
                Row(Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { sel = if (si) sel - d.codigo else if (sel.size < 30) sel + d.codigo else sel }.semantics { toggleableState = if (si) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off }.heightIn(min = 56.dp).padding(horizontal = MARGEN), verticalAlignment = Alignment.CenterVertically) {
                    Emblema(d.bandera, 26.dp); Spacer(Modifier.width(16.dp)); Column(Modifier.weight(1f)) { Text(d.nombre, style = if (si) T.fuerte else T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(d.lugar, style = T.chico, color = C.suave) }
                    Box(Modifier.size(24.dp).background(if (si) C.acento else Color.Transparent, ESQUINA).border(1.5.dp, if (si) C.acento else C.suave, ESQUINA), Alignment.Center) { if (si) Icono(R.drawable.ic_visto, null, color = C.sobreAcento, tam = 18.dp) }
                }
            }
        }
        Linea(); Column(Modifier.navigationBarsPadding().padding(MARGEN, 10.dp)) {
            Falla(vm); val n = cuantos(sel.size, "competición", "competiciones"); val falta = nombre.isBlank() || sel.isEmpty()
            Boton(if (c.ocupado) "Guardando…" else if (nombre.isBlank()) "Falta el nombre" else if (sel.isEmpty()) "Elige al menos una competición" else if (id == null) "Crear con $n" else "Guardar con $n", Modifier.fillMaxWidth(), !falta && !c.ocupado) {
                if (id != null) vm.conAmigos({ vm.volver() }) { a -> if (nombre.trim() != p?.nombre || sel != p.torneos) a.cambiar(id, nombre, sel); foto?.let { f -> a.ponerFoto(id, f.takeIf { it.isNotEmpty() }) } } else vm.conAmigos({ g: String -> vm.volver(); vm.ir(Ruta.Polla(g)) }) { a ->
                    // si la foto falla, el grupo ya quedó: se abre igual y se cuenta allá
                    a.crear(nombre, sel).also { g -> foto?.takeIf { it.isNotEmpty() }?.let { f -> try { a.ponerFoto(g, f) } catch (x: Aviso) { vm.fallaPolla = x.message } } }
                }
            }
        }
    }
}

@Composable
fun EntrarPolla(vm: Modelo) {
    val c by vm.circulo.collectAsStateWithLifecycle(); val e = LocalEstado.current; var t by rememberSaveable { mutableStateOf("") }; var visto by remember { mutableStateOf<Polla?>(null) }; val cod = leerCodigo(t)
    fun buscar() { if (cod != null && !c.ocupado) vm.conAmigos({ x: Polla? -> visto = x; if (x == null) vm.fallaPolla = "No hay ningún grupo con ese código. Revisa que esté completo." }) { it.mirar(cod) } }
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) { BarraArriba("Entrar con código", vm::volver) }
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(MARGEN, 12.dp)) {
            Campo("Código", t, "ABCD-2345, o pega la invitación", KeyboardCapitalization.Characters, ::buscar) { x -> t = leerCodigo(x)?.takeIf { x.length > 9 }?.let { it.take(4) + "-" + it.drop(4) } ?: x; visto = null; vm.fallaPolla = null }
            Falla(vm); Spacer(Modifier.height(16.dp)); val p = visto
            if (p == null) Boton(if (c.ocupado) "Buscando…" else "Buscar grupo", Modifier.fillMaxWidth(), cod != null && !c.ocupado, ::buscar)
            else {
                Filete(); Spacer(Modifier.height(12.dp)); Text(p.nombre, style = T.titulo); Text("Cuentan: " + p.torneos.mapNotNull { k -> if (k in e.ligas || k in e.torneos) e.competencia(k) else null }.joinToString(", ") + ".", color = C.suave)
                Spacer(Modifier.height(6.dp)); Text("Las personas del grupo verán tu apodo, ${c.apodo}, y tus marcadores cuando empiece cada partido.", style = T.nota, color = C.suave); Spacer(Modifier.height(16.dp))
                Boton(if (c.ocupado) "Entrando…" else "Entrar al grupo", Modifier.fillMaxWidth(), !c.ocupado) { vm.conAmigos({ vm.volver(); vm.ir(Ruta.Polla(p.id)) }) { it.unirse(p.id) } }
            }
        }
    }
}

@Composable
fun PantallaCuenta(vm: Modelo) {
    val c by vm.circulo.collectAsStateWithLifecycle(); val ctx = LocalContext.current; var borrar by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) { BarraArriba("Tu cuenta", vm::volver) }
        if (c.uid == null) { Vacio("No has entrado", "Entra con Google desde Tú, Amigos."); return@Column }
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            ElegirApodo(vm, c) { vm.volver() }
            Seccion("Sesión") { Text("Al cerrarla sigues en tus grupos. Cuando vuelvas a entrar, todo estará ahí.", style = T.nota, color = C.suave); Spacer(Modifier.height(12.dp)); BotonLinea("Cerrar sesión", Modifier.fillMaxWidth()) { vm.cerrarSesion(ctx) } }
            Seccion("Tus datos") {
                Text("En internet se guardan tu correo de Google, tu apodo, tus grupos y los marcadores que pones en ellos. Borrar la cuenta elimina todo eso. Lo que está en este teléfono, como tus equipos, se queda.", style = T.nota, color = C.suave)
                Spacer(Modifier.height(12.dp)); BotonLinea("Borrar mi cuenta", Modifier.fillMaxWidth(), color = C.mal) { if (!c.ocupado) borrar = true }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
    if (borrar) Confirmar("¿Borrar tu cuenta?", "Sales de todos tus grupos y se borran tus marcadores en ellos. No se puede deshacer. Google te pedirá confirmar que eres tú.", "Borrar", { borrar = false }) { vm.borrarCuenta(ctx) }
}

// ---- en la pantalla de un partido ----

/** En qué grupos cuenta este partido y si el marcador ya llegó a cada uno. */
@Composable
fun CuentaEn(vm: Modelo, e: Estado, p: Partido, g: Pronostico?) {
    val c by vm.circulo.collectAsStateWithLifecycle(); val l = c.pollas.filter { p.div in it.torneos }; if (l.isEmpty()) return
    val faltan = if (g == null) emptyList() else l.filter { !it.tiene(e, g) }; val n = l.joinToString(", ") { it.nombre }
    Spacer(Modifier.height(4.dp)); Text(if (g == null) "Cuenta para tus grupos: $n." else if (faltan.isEmpty()) "Ya está en tus grupos: $n." else "Por subir a ${faltan.joinToString(", ") { it.nombre }}. Necesita internet antes de que empiece el partido.", style = T.nota, color = C.suave)
}

/** Lo que pusieron los amigos, desde que empieza el partido. */
@Composable
fun EnTusGrupos(vm: Modelo, e: Estado, p: Partido) {
    val c by vm.circulo.collectAsStateWithLifecycle(); val yo = c.uid ?: return; val ahora = System.currentTimeMillis() / 1000
    for (x in c.pollas) { val k = remember(e, x, p) { x.cotejos(e).firstOrNull { it.partido == p } } ?: continue; if (k.cita.inicio.epochSecond > ahora) continue
        Seccion(x.nombre, "Marcadores del grupo") { Jugadas(x, k, yo) } }
}
