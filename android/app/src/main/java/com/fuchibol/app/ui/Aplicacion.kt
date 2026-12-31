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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fuchibol.app.R

private val TABS = listOf(Triple("Partidos", R.drawable.ic_partidos, R.drawable.ic_partidos_llena), Triple("Pronósticos", R.drawable.ic_predecir, R.drawable.ic_predecir_llena), Triple("Competiciones", R.drawable.ic_copa, R.drawable.ic_copa_llena))

@Composable
fun Aplicacion(vm: Modelo) {
    val estado by vm.repo.estado.collectAsStateWithLifecycle(); val fallo by vm.fallo.collectAsStateWithLifecycle()
    val e = estado
    if (e == null) {
        Box(Modifier.fillMaxSize().cancha(), Alignment.Center) { if (fallo) Text("No se pudieron abrir los datos. Reinstala la app.", color = C.cal, modifier = Modifier.padding(32.dp)) }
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
                                when (vm.pestana) { 0 -> Partidos(vm); 1 -> Pronosticos(vm); else -> Tablas(vm) }
                            }
                        }
                        BarraAbajo(vm)
                    }
                    is Ruta.Partido -> PantallaPartido(vm, r.c)
                    is Ruta.Equipo -> PantallaEquipo(vm, r.clave)
                    is Ruta.Jugar -> Jugar(vm, r.c)
                    is Ruta.Elegir -> Elegir(vm, r.lado)
                    Ruta.ElegirTorneo -> ElegirTorneo(vm)
                    Ruta.BuscarTabla -> BuscarTabla(vm)
                    Ruta.Ajustes -> Ajustes(vm)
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
            TABS.forEachIndexed { i, (n, ic, lleno) ->
                val si = i == vm.pestana; val c = if (si) C.local else C.suave
                Column(Modifier.weight(1f).fillMaxHeight().selectable(si, role = Role.Tab) { vm.pestana = i }, Arrangement.Center, Alignment.CenterHorizontally) {
                    Icono(if (si) lleno else ic, null, color = c); Spacer(Modifier.height(2.dp)); Text(n, style = T.cifra(12, if (si) FontWeight.Bold else FontWeight.SemiBold), color = c)
                }
            }
        }
    }
}

/** Franja superior de las pestañas. */
@Composable
fun Cabecera(titulo: String, vm: Modelo, extra: @Composable ColumnScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().cancha().statusBarsPadding()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(titulo, style = T.titulo, color = C.cal, modifier = Modifier.weight(1f))
            BotonIcono(R.drawable.ic_ajustes, "Ajustes", C.cal) { vm.ir(Ruta.Ajustes) }
        }
        extra()
    }
}
