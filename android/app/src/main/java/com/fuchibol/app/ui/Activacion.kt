package com.fuchibol.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.normal

private val ListaSaver = listSaver<List<String>, String>(save = { it }, restore = { it })

private val SUGERENCIAS_CLUBES = listOf(
    "COL|Millonarios", "COL|Atletico Nacional", "ESP|Real Madrid", "ESP|Barcelona",
    "ENG|Arsenal", "ENG|Liverpool", "ARG|Boca Juniors", "ARG|River Plate", "BRA|Flamengo RJ",
)
private val SUGERENCIAS_SELECCIONES = listOf("Colombia", "Argentina", "Brazil", "France", "Spain", "England", "Mexico", "United States")

/** Tarjeta persistente de Inicio mientras no haya equipos elegidos. Lleva a la activación inicial. */
@Composable
fun TarjetaActivacion(vm: Modelo) {
    Column(
        Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 4.dp)
            .background(C.hoja, RoundedCornerShape(12.dp)).border(1.dp, C.linea, RoundedCornerShape(12.dp)).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icono(R.drawable.ic_estrella, null, color = C.local, tam = 20.dp); Spacer(Modifier.width(8.dp))
            Text("Elige tus equipos y activa avisos", style = T.seccion, modifier = Modifier.weight(1f).semantics { heading() })
        }
        Spacer(Modifier.height(8.dp))
        Text("Marca tus equipos o selecciones y te avisamos de goles, penaltis, rojas, inicio y final, y del pronóstico del día. También verás sus partidos primero.", style = T.nota, color = C.suave)
        Spacer(Modifier.height(12.dp))
        Boton("Elegir equipos", Modifier.fillMaxWidth()) { vm.abrirOnboarding() }
    }
}

/**
 * Activación inicial en tres pasos: elegir 1-3 equipos, explicar los avisos y pedir el permiso
 * con contexto, y ofrecer una notificación de prueba. Se puede saltar en cualquier momento.
 */
@Composable
fun PantallaOnboarding(vm: Modelo) {
    val e = LocalEstado.current
    val ctx = LocalContext.current
    val g = vm.repo.gustos
    val fav by g.favoritos.collectAsStateWithLifecycle()
    // Los favoritos que ya había al entrar no se tocan; los que se elijan aquí sí se pueden quitar.
    val base by rememberSaveable(stateSaver = ListaSaver) { mutableStateOf(fav.toList()) }
    var paso by rememberSaveable { mutableIntStateOf(0) }
    var elegidos by rememberSaveable(stateSaver = ListaSaver) { mutableStateOf(base.take(3)) }
    var q by rememberSaveable { mutableStateOf("") }
    var avisoLimite by rememberSaveable { mutableStateOf(false) }
    var intento by rememberSaveable { mutableIntStateOf(0) }

    var permitido by remember { mutableStateOf(AvisoPermiso.concedido(ctx)) }
    var permanente by remember { mutableStateOf(AvisoPermiso.denegadoPermanente(ctx, g)) }
    /** Mientras el diálogo del sistema está abierto no se anuncia una denegación que aún no ha ocurrido. */
    var esperando by remember { mutableStateOf(false) }
    fun refrescar() {
        permitido = AvisoPermiso.concedido(ctx)
        permanente = AvisoPermiso.denegadoPermanente(ctx, g)
    }
    val pasoActual by rememberUpdatedState(paso)
    // Un contrato estable evita que el launcher se vuelva a registrar en cada recomposición.
    val contratoPermiso = remember { ActivityResultContracts.RequestPermission() }
    val pedir = rememberLauncherForActivityResult(contratoPermiso) { si ->
        esperando = false
        if (si) { g.ponerAvisos(true); if (pasoActual == 1) paso = 2 }
        refrescar()
    }
    LifecycleResumeEffect(Unit) { refrescar(); onPauseOrDispose { } }
    BackHandler { if (paso > 0) paso-- else vm.cerrarOnboarding() }

    val indice = remember(e) { indiceDeEquipos(e) }
    val duplicados = remember(indice) { nombresDuplicados(e, indice.map { it.first }) }
    val porClave = remember(indice) { indice.toMap() }
    val busqueda = normal(q.trim())
    val resultados = remember(busqueda, indice) { if (busqueda.isEmpty()) emptyList() else indice.filter { busqueda in it.second }.map { it.first }.take(40) }
    val sugiClubes = remember(indice) { SUGERENCIAS_CLUBES.filter { it in porClave } }
    val sugiSelecciones = remember(indice) { SUGERENCIAS_SELECCIONES.filter { it in porClave } }

    fun alternarEquipo(k: String) {
        if (k in elegidos) { elegidos = elegidos - k; avisoLimite = false }
        else if (elegidos.size >= 3) avisoLimite = true
        else { elegidos = elegidos + k; avisoLimite = false }
    }
    fun continuarPaso1() {
        val destino = (base + elegidos).toSet()
        for (k in g.favoritos.value - destino) g.alternar(k)
        for (k in destino - g.favoritos.value) g.alternar(k)
        paso = 1
    }

    Column(Modifier.fillMaxSize().background(C.fondo).imePadding()) {
        Column(Modifier.fillMaxWidth().cancha().statusBarsPadding()) {
            Row(Modifier.padding(start = 4.dp, end = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                if (paso > 0) BotonIcono(R.drawable.ic_atras, "Paso anterior", C.cal) { paso-- } else Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Fuchibol", style = T.cifra(18), color = C.cal)
                    Text("Paso ${paso + 1} de 3", style = T.chico, color = C.cal.copy(alpha = .75f))
                }
                TextButton(onClick = { vm.cerrarOnboarding() }) { Text("Saltar", style = T.cifra(15), color = C.cal) }
            }
            Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { i -> Box(Modifier.weight(1f).height(3.dp).background(if (i <= paso) C.cal else C.cal.copy(alpha = .25f))) }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            when (paso) {
                0 -> {
                    Text("Elige tus equipos", style = T.cifra(22), modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(6.dp))
                    Text("Te avisaremos cuando jueguen y verás sus partidos primero. Puedes elegir entre 1 y 3 equipos o selecciones.", style = T.nota, color = C.suave)
                    Spacer(Modifier.height(14.dp))
                    if (elegidos.isNotEmpty()) {
                        Text("Elegidos (${elegidos.size} de 3)", style = T.chico, color = C.suave)
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (k in elegidos) ChipElegido(k, duplicados) { alternarEquipo(k) }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (avisoLimite) {
                        Text("Puedes elegir hasta 3 equipos. Quita uno para agregar otro.", style = T.nota, color = C.amarilla)
                        Spacer(Modifier.height(8.dp))
                    }
                    CampoBuscar(q, "Buscar equipo o selección") { q = it }
                    if (q.isNotBlank()) {
                        if (resultados.isEmpty()) Vacio("Sin resultados", "Prueba con otro nombre.")
                        else {
                            Text("Resultados", style = T.seccion, modifier = Modifier.semantics { heading() })
                            Spacer(Modifier.height(6.dp))
                            Column(Modifier.background(C.hoja)) {
                                for ((i, k) in resultados.withIndex()) {
                                    if (i > 0) Linea()
                                    FilaElegir(k, k in elegidos, duplicados) { alternarEquipo(k) }
                                }
                            }
                        }
                    } else {
                        if (sugiSelecciones.isNotEmpty()) {
                            Text("Selecciones", style = T.seccion, modifier = Modifier.semantics { heading() })
                            Spacer(Modifier.height(6.dp))
                            Column(Modifier.background(C.hoja)) {
                                for ((i, k) in sugiSelecciones.withIndex()) {
                                    if (i > 0) Linea()
                                    FilaElegir(k, k in elegidos, duplicados) { alternarEquipo(k) }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                        if (sugiClubes.isNotEmpty()) {
                            Text("Clubes", style = T.seccion, modifier = Modifier.semantics { heading() })
                            Spacer(Modifier.height(6.dp))
                            Column(Modifier.background(C.hoja)) {
                                for ((i, k) in sugiClubes.withIndex()) {
                                    if (i > 0) Linea()
                                    FilaElegir(k, k in elegidos, duplicados) { alternarEquipo(k) }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                        Text("Escribe arriba para buscar cualquier otro equipo de las ligas y copas que sigue la app.", style = T.nota, color = C.suave)
                    }
                }
                1 -> {
                    Text("Avisos de tus equipos", style = T.cifra(22), modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(6.dp))
                    Text("Cuando jueguen los equipos que elegiste, te avisaremos de:", style = T.nota, color = C.suave)
                    Spacer(Modifier.height(12.dp))
                    for (t in listOf("Goles, con autor y minuto", "Penaltis pitados, fallados o anulados por el VAR", "Tarjetas rojas", "Inicio y final del partido", "Pronóstico del día, unas horas antes del partido")) {
                        Row(Modifier.padding(vertical = 3.dp)) { Text("·", style = T.fuerte, color = C.local); Spacer(Modifier.width(8.dp)); Text(t, style = T.normal) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Para eso necesitamos permiso para enviarte notificaciones. Puedes cambiar qué se avisa o desactivarlas cuando quieras en Ajustes.", style = T.nota, color = C.suave)
                    Spacer(Modifier.height(16.dp))
                    when {
                        permitido -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Icono(R.drawable.ic_visto, null, color = C.bien, tam = 20.dp); Spacer(Modifier.width(8.dp))
                            Text("Notificaciones activas", style = T.fuerte)
                        }
                        permanente -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icono(R.drawable.ic_aviso, null, color = C.amarilla, tam = 20.dp); Spacer(Modifier.width(8.dp))
                                Text("Notificaciones bloqueadas", style = T.fuerte)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("El sistema ya no nos permite pedirte el permiso otra vez. Puedes activarlo en los ajustes de notificaciones de Fuchibol y volver a la app.", style = T.nota, color = C.suave)
                        }
                        g.permisoPedido && !esperando -> Text("No se concedió el permiso. Puedes intentarlo de nuevo o continuar sin avisos.", style = T.nota, color = C.suave)
                        else -> Text("Sin este permiso no podremos avisarte de los partidos.", style = T.nota, color = C.suave)
                    }
                }
                else -> {
                    Text("Prueba un aviso", style = T.cifra(22), modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(6.dp))
                    Text("Así se verán los avisos de tus equipos. Envía una notificación de prueba para comprobar que llegan a tu teléfono.", style = T.nota, color = C.suave)
                    Spacer(Modifier.height(16.dp))
                    if (permitido) {
                        Boton("Enviar aviso de prueba", Modifier.fillMaxWidth()) { intento = if (NotificacionPrueba.enviar(ctx)) 1 else -1 }
                        if (intento == 1) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icono(R.drawable.ic_visto, null, color = C.bien, tam = 20.dp); Spacer(Modifier.width(8.dp))
                                Text("Aviso de prueba enviado. Revisa tu barra de notificaciones.", style = T.nota, color = C.suave)
                            }
                        } else if (intento == -1) {
                            Spacer(Modifier.height(12.dp))
                            Text("No se pudo enviar el aviso. Revisa que las notificaciones de Fuchibol estén activas en los ajustes del sistema.", style = T.nota, color = C.suave)
                        }
                    } else if (permanente) {
                        Text("Las notificaciones están bloqueadas para Fuchibol. Puedes activarlas en los ajustes del sistema y volver aquí para probar.", style = T.nota, color = C.suave)
                        Spacer(Modifier.height(10.dp))
                        BotonLinea("Abrir ajustes del sistema", Modifier.fillMaxWidth(), R.drawable.ic_campana) { AvisoPermiso.abrirAjustes(ctx) }
                    } else {
                        Text("Todavía no has permitido las notificaciones. Puedes permitirlas ahora para recibir la prueba.", style = T.nota, color = C.suave)
                        Spacer(Modifier.height(10.dp))
                        BotonLinea("Permitir avisos", Modifier.fillMaxWidth(), R.drawable.ic_campana) {
                            AvisoPermiso.marcarPedido(g); esperando = true; pedir.launch(AvisoPermiso.PERMISO)
                        }
                    }
                }
            }
        }
        Pie {
            when (paso) {
                0 -> Boton("Continuar", Modifier.fillMaxWidth(), activo = elegidos.isNotEmpty()) { continuarPaso1() }
                1 -> when {
                    permitido -> Boton("Continuar", Modifier.fillMaxWidth()) { g.ponerAvisos(true); paso = 2 }
                    permanente -> {
                        BotonLinea("Abrir ajustes del sistema", Modifier.fillMaxWidth(), R.drawable.ic_campana) { AvisoPermiso.abrirAjustes(ctx) }
                        Spacer(Modifier.height(8.dp)); BotonLinea("Continuar sin avisos", Modifier.fillMaxWidth()) { paso = 2 }
                    }
                    else -> {
                        Boton(if (g.permisoPedido && !esperando) "Volver a intentar" else "Permitir avisos", Modifier.fillMaxWidth()) {
                            AvisoPermiso.marcarPedido(g); esperando = true; pedir.launch(AvisoPermiso.PERMISO)
                        }
                        Spacer(Modifier.height(8.dp)); BotonLinea("Continuar sin avisos", Modifier.fillMaxWidth()) { paso = 2 }
                    }
                }
                else -> Boton("Listo", Modifier.fillMaxWidth()) { vm.cerrarOnboarding() }
            }
        }
    }
}

/** Índice de búsqueda: selecciones con actividad reciente y todos los clubes de las ligas y copas seguidas. */
private fun indiceDeEquipos(e: Estado): List<Pair<String, String>> {
    val ligas = e.ligas.values.filter { it.ultima != null }.sortedWith(compareBy({ Estado.orden(it.codigo) }, { it.pais }, { it.nivel }))
    val selecciones = e.selecciones.equipos.values.filter { e.selecciones.ultima - it.ultimo < 900 }.sortedBy { normal(it.nombre) }.map { it.clave }
    val clubes = ligas.flatMap { e.plantel(it.codigo) } + e.soloCopas
    return (selecciones + clubes).distinct().map { it to (normal(e.nombre(it)) + " " + normal(it)) }
}

@Composable
private fun Pie(contenido: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.hoja)) {
        Linea()
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), content = contenido)
    }
}

@Composable
private fun ChipElegido(clave: String, duplicados: Set<String>, quitar: () -> Unit) {
    val e = LocalEstado.current
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(C.tinta).tocar { quitar() }
            .semantics(true) { contentDescription = descripcionEquipo(e, clave, duplicados, "Quitar") + " de tus equipos" }
            .padding(start = 8.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Escudo(clave, 22.dp); Spacer(Modifier.width(6.dp))
        Text(e.nombre(clave), style = T.cifra(13), color = C.hoja, maxLines = 1)
        Spacer(Modifier.width(8.dp)); Text("×", style = T.cifra(15), color = C.hoja)
    }
}

@Composable
private fun FilaElegir(clave: String, elegido: Boolean, duplicados: Set<String>, alTocar: () -> Unit) {
    val e = LocalEstado.current
    Row(
        Modifier.fillMaxWidth().tocar(Role.Checkbox) { alTocar() }
            .semantics(true) { contentDescription = descripcionEquipo(e, clave, duplicados, if (elegido) "Quitar" else "Elegir"); selected = elegido }
            .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Escudo(clave, 30.dp); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.nombre(clave), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (e.esSeleccion(clave)) "Selección" else e.lugar(clave), style = T.chico, color = C.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (elegido) C.local else Color.Transparent).border(1.dp, if (elegido) C.local else C.linea, CircleShape), Alignment.Center) {
            if (elegido) Text("✓", style = T.cifra(14), color = C.hoja)
        }
    }
}
