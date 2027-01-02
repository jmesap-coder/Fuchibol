package com.fuchibol.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.vivo.EnVivo
import com.fuchibol.app.vivo.Vivos
import kotlinx.coroutines.delay

/**
 * Pide el permiso de notificaciones si hace falta y luego ejecuta la acción.
 * Si ya está denegado de forma permanente no se vuelve a lanzar la solicitud: se abren los ajustes.
 */
@Composable
internal fun conPermiso(vm: Modelo, alPedir: () -> Unit = {}, alResultar: () -> Unit = {}, encender: () -> Unit = { vm.repo.gustos.ponerAvisos(true) }): (() -> Unit) -> Unit {
    val ctx = LocalContext.current; val g = vm.repo.gustos; var luego by remember { mutableStateOf<(() -> Unit)?>(null) }
    val pedirActual by rememberUpdatedState(alPedir)
    val resultarActual by rememberUpdatedState(alResultar)
    // Un contrato estable evita que el launcher se vuelva a registrar en cada recomposición.
    val contratoPermiso = remember { ActivityResultContracts.RequestPermission() }
    val pedir = rememberLauncherForActivityResult(contratoPermiso) { si ->
        if (si) { encender(); luego?.invoke() }
        luego = null
        resultarActual()
    }
    return { f ->
        when {
            AvisoPermiso.concedido(ctx) -> { encender(); f() }
            AvisoPermiso.denegadoPermanente(ctx, g) -> AvisoPermiso.abrirAjustes(ctx)
            else -> { pedirActual(); AvisoPermiso.marcarPedido(g); luego = f; pedir.launch(AvisoPermiso.PERMISO) }
        }
    }
}

@Composable
fun SeccionAvisos(vm: Modelo) {
    val g = vm.repo.gustos; val ctx = LocalContext.current
    val puestos by g.avisos.collectAsStateWithLifecycle(); val clases by g.clases.collectAsStateWithLifecycle()
    var libre by remember { mutableStateOf(sinRestriccion(ctx)) }; var permitido by remember { mutableStateOf(AvisoPermiso.concedido(ctx)) }
    var bloqueado by remember { mutableStateOf(AvisoPermiso.denegadoPermanente(ctx, g)) }
    /** Mientras el diálogo del sistema está abierto no se anuncia una denegación que aún no ha ocurrido. */
    var esperando by remember { mutableStateOf(false) }
    fun refrescar() { libre = sinRestriccion(ctx); permitido = AvisoPermiso.concedido(ctx); bloqueado = AvisoPermiso.denegadoPermanente(ctx, g) }
    val con = conPermiso(vm, alPedir = { esperando = true }, alResultar = { esperando = false; refrescar() })
    LifecycleResumeEffect(Unit) { refrescar(); onPauseOrDispose { } }
    val si = puestos && permitido
    Seccion("Avisos") {
        Interruptor("Avisarme de mis partidos", "De tus equipos y de los partidos que marques con la campana.", si) { if (si) g.ponerAvisos(false) else con {} }
        if (!permitido && bloqueado) {
            Spacer(Modifier.height(10.dp))
            Text("Las notificaciones están bloqueadas para Fuchibol. Actívalas en los ajustes del sistema; aquí no volveremos a pedírtelo.", style = T.nota, color = C.suave)
            Spacer(Modifier.height(8.dp)); BotonLinea("Abrir ajustes del sistema", Modifier.fillMaxWidth(), R.drawable.ic_campana) { AvisoPermiso.abrirAjustes(ctx) }
        } else if (!permitido && g.permisoPedido && !esperando) {
            Spacer(Modifier.height(10.dp))
            Text("No se concedió el permiso de notificaciones. Puedes intentarlo de nuevo; si el sistema ya no muestra el diálogo, actívalo en los ajustes del sistema.", style = T.nota, color = C.suave)
        }
        if (si) {
            Linea()
            Interruptor("Goles", "Con el autor y el minuto.", clases and 1 != 0) { g.ponerClase(1, clases and 1 == 0) }
            Interruptor("Penaltis", "Cuando lo pitan, y si lo fallan o lo anula el VAR.", clases and 2 != 0) { g.ponerClase(2, clases and 2 == 0) }
            Interruptor("Tarjetas rojas", null, clases and 4 != 0) { g.ponerClase(4, clases and 4 == 0) }
            Interruptor("Lesiones", "Solo de tus equipos: si alguien sale lesionado del partido o si sale la noticia de una lesión.", clases and 32 != 0) { g.ponerClase(32, clases and 32 == 0) }
            Interruptor("Inicio y final", null, clases and 8 != 0) { g.ponerClase(8, clases and 8 == 0) }
            Interruptor("Pronóstico del día", "Unas horas antes del partido.", clases and 16 != 0) { g.ponerClase(16, clases and 16 == 0) }
            if (!libre) {
                Spacer(Modifier.height(10.dp)); Text("Tu teléfono puede cortar los avisos para ahorrar batería.", style = T.nota, color = C.suave)
                Spacer(Modifier.height(8.dp)); BotonLinea("Permitir en segundo plano", Modifier.fillMaxWidth(), R.drawable.ic_campana) { pedirSinRestriccion(ctx) }
            }
            Spacer(Modifier.height(10.dp))
            Text("Cada partido tiene su propio bloque de notificaciones, con el marcador y sus avisos. Al tocarlo se abre el partido. No hay marcador en vivo para Finlandia, Irlanda, Polonia, Rumania, Suiza ni las dos últimas divisiones de Escocia.", style = T.nota, color = C.suave)
        }
    }
}

private fun sinRestriccion(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

@SuppressLint("BatteryLife")
private fun pedirSinRestriccion(c: Context) {
    runCatching { c.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}"))) }
        .onFailure { runCatching { c.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
}

@Composable
internal fun Interruptor(titulo: String, texto: String?, si: Boolean, alTocar: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tocar(Role.Switch, alTocar).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(titulo, style = T.medio); if (texto != null) Text(texto, style = T.nota, color = C.suave) }
        Spacer(Modifier.width(12.dp)); Switch(si, { alTocar() }, colors = SwitchDefaults.colors(checkedTrackColor = C.acento, checkedThumbColor = C.sobreAcento, uncheckedTrackColor = C.hueco, uncheckedThumbColor = C.suave, uncheckedBorderColor = C.hueco))
    }
}

/** Campana de un partido: sigue ese partido aunque no juegue un equipo favorito. */
@Composable
fun Campana(vm: Modelo, p: Partido) {
    val ctx = LocalContext.current; val g = vm.repo.gustos
    if (remember(p) { p.div !in Vivos.equivalencias(ctx).divisiones || p.aplazado || (p.inicio ?: 0) < System.currentTimeMillis() / 1000 - 3 * 3600 }) return
    val campanas by g.campanas.collectAsStateWithLifecycle(); val fav by g.favoritos.collectAsStateWithLifecycle(); val puestos by g.avisos.collectAsStateWithLifecycle()
    val k = Vivos.campana(p.local, p.visita, p.dia); val marcado = k in campanas; val mio = p.local in fav || p.visita in fav; val si = puestos && (marcado || mio); val con = conPermiso(vm)
    BotonIcono(if (si) R.drawable.ic_campana_llena else R.drawable.ic_campana, if (si) "Quitar los avisos de este partido" else "Avisarme de goles, penaltis y rojas de este partido") {
        if (!si) con { if (!marcado && !mio) g.alternarCampana(k) } else if (marcado) g.alternarCampana(k) else vm.ir(Ruta.Ajustes)
    }
}

/** Mientras la pantalla está a la vista, trae los marcadores del día: cada medio minuto si hay partidos en juego. */
@Composable
fun SeguirMarcadores(hay: Boolean) {
    val ctx = LocalContext.current; val dueno = LocalLifecycleOwner.current
    LaunchedEffect(hay) {
        if (hay) dueno.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { Vivos.refrescar(ctx); delay(if (Vivos.ahora.value.values.any { it.estado == "in" }) 30_000L else 180_000L) }
        }
    }
}

/** El marcador en vivo de un partido, si ya empezó y todavía no llegó el resultado definitivo. */
@Composable
fun enVivo(p: Partido?): EnVivo? {
    val todos by Vivos.ahora.collectAsStateWithLifecycle()
    if (p == null || p.jugado) return null
    val x = todos["${p.local}>${p.visita}"] ?: return null
    return x.takeIf { (it.estado == "in" || it.terminado) && kotlin.math.abs(it.inicio / 86400 - p.dia) <= 1 }
}

