package com.fuchibol.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fuchibol.app.R

private class Destacada(val i: Int, val nombre: String, val icono: Int, val lleno: Int)
private val TABS = listOf(Destacada(0, "Partidos", R.drawable.ic_partidos, R.drawable.ic_partidos_llena), Destacada(2, "Competiciones", R.drawable.ic_copa, R.drawable.ic_copa_llena),
    Destacada(1, "Simulador", R.drawable.ic_simulador, R.drawable.ic_simulador_llena), Destacada(3, "Tú", R.drawable.ic_persona, R.drawable.ic_persona_llena))

@Composable
fun Aplicacion(vm: Modelo) {
    val estado by vm.repo.estado.collectAsStateWithLifecycle(); val fallo by vm.fallo.collectAsStateWithLifecycle()
    val e = estado
    if (e == null) {
        Column(Modifier.fillMaxSize().background(C.fondo).statusBarsPadding()) {
            Row(Modifier.padding(start = MARGEN).heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) { Marca(22.dp); Spacer(Modifier.width(8.dp)); Text("Fuchibol", style = T.cifra(26)) }
            if (fallo) Vacio("No se pudieron abrir los datos", "Algún archivo de la app está dañado. Reinstálala para arreglarlo.") else Esqueleto(8)
        }
        return
    }
    val enOnboarding = vm.rutas.lastOrNull() == Ruta.Onboarding
    // La activación tiene su propio retroceso (paso anterior o saltar); no debe quedar como una ruta huérfana.
    BackHandler(enabled = !enOnboarding && (vm.rutas.isNotEmpty() || vm.pestana != 0)) { if (vm.rutas.isNotEmpty()) vm.volver() else vm.pestana = 0 }
    val dueno = LocalLifecycleOwner.current
    // un partido recién terminado cierra pronósticos y mueve tablas sin tener que actualizar a mano
    LaunchedEffect(Unit) { dueno.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.repo.porIncorporar.collect { runCatching { vm.repo.incorporar() } } } }
    val guardado = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalEstado provides e) {
        AnimatedContent(vm.rutas.lastOrNull(), Modifier.fillMaxSize().background(C.fondo), transitionSpec = {
            val adentro = targetState != null && vm.rutas.size > 0
            (fadeIn(tween(160)) + slideInVertically(tween(200)) { if (adentro) it / 24 else 0 }) togetherWith fadeOut(tween(90))
        }, label = "ruta") { r ->
            val clave = when (r) { null -> "inicio"; Ruta.Onboarding -> "onboarding-${vm.onboardingSesion}"; else -> r.toString() }
            guardado.SaveableStateProvider(clave) {
                when (r) {
                    null -> Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) {
                            guardado.SaveableStateProvider("tab${vm.pestana}") {
                                when (vm.pestana) { 0 -> Partidos(vm); 1 -> Simulador(vm); 2 -> Tablas(vm); else -> Tu(vm) }
                            }
                        }
                        BarraAbajo(vm)
                    }
                    is Ruta.Partido -> PantallaPartido(vm, r.c)
                    is Ruta.Equipo -> PantallaEquipo(vm, r.clave)
                    is Ruta.Jugar -> Jugar(vm, r.c, r.arranque)
                    is Ruta.Elegir -> Elegir(vm, r.lado)
                    Ruta.ElegirTorneo -> ElegirTorneo(vm)
                    Ruta.BuscarTabla -> BuscarTabla(vm)
                    Ruta.Ajustes -> Ajustes(vm)
                    is Ruta.Polla -> PantallaPolla(vm, r.id)
                    is Ruta.ArmarPolla -> ArmarPolla(vm, r.id)
                    Ruta.EntrarPolla -> EntrarPolla(vm)
                    Ruta.Cuenta -> PantallaCuenta(vm)
                    Ruta.Onboarding -> PantallaOnboarding(vm)
                }
            }
        }
    }
}

@Composable
private fun BarraAbajo(vm: Modelo) {
    Column(Modifier.background(C.hoja)) {
        Linea()
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(60.dp)) {
            for (t in TABS) {
                val si = t.i == vm.pestana; val c = if (si) C.tinta else C.suave
                Column(Modifier.weight(1f).fillMaxHeight().drawBehind { if (si) drawRect(c, Offset(size.width * .28f, 0f), Size(size.width * .44f, 3.dp.toPx())) }.selectable(si, role = Role.Tab) { vm.pestana = t.i }, Arrangement.Center, Alignment.CenterHorizontally) {
                    Icono(if (si) t.lleno else t.icono, null, color = c); Spacer(Modifier.height(3.dp)); Nombre(t.nombre, T.cifra(11, if (si) FontWeight.Bold else FontWeight.Medium), c, Modifier.padding(horizontal = 2.dp), lineas = 1, minimo = 7)
                }
            }
        }
    }
}

/** Título grande de las pestañas. */
@Composable
fun Cabecera(titulo: String, acciones: @Composable RowScope.() -> Unit = {}, extra: @Composable ColumnScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.padding(start = MARGEN, end = 4.dp).heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(titulo, style = T.cifra(26), modifier = Modifier.weight(1f).semantics { heading() }); acciones()
        }
        extra()
    }
}
