package com.fuchibol.app

import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import com.fuchibol.app.ui.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: Modelo by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        val inicio = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT))
        inicio.setKeepOnScreenCondition { vm.repo.estado.value == null && !vm.fallo.value }
        if (savedInstanceState == null) abrirPartido(intent)
        setContent {
            val tema by vm.repo.gustos.tema.collectAsStateWithLifecycle()
            val noche = esNoche(tema)
            // los íconos de la barra de estado siguen el tema elegido en la app, no el del teléfono
            LaunchedEffect(noche) { val b = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { noche }; enableEdgeToEdge(b, b) }
            Tema(tema) { Aplicacion(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); abrirPartido(intent) }
    private fun abrirPartido(i: Intent?) {
        i?.getStringExtra(PARTIDO)?.let(vm::abrirPartido)
        i?.getStringExtra(GRUPO)?.let(vm::abrirGrupo)
        if (i?.getBooleanExtra(EQUIPOS, false) == true) vm.abrirEquipos()
        if (i?.getBooleanExtra(VERSION, false) == true) vm.abrirVersion()
    }

    companion object { /** "local>visita>día" del partido que se abre al tocar un aviso. */ const val PARTIDO = "partido"
        /** Desde un widget: el grupo de la polla que se abre, o vacío para ir a Amigos. */ const val GRUPO = "grupo"
        /** Desde un widget: abre el selector de equipos. */ const val EQUIPOS = "equipos"
        /** Desde el aviso de versión nueva: la muestra arriba en Partidos. */ const val VERSION = "version"
    }

    override fun onStart() { super.onStart(); vm.alAbrir() }
}
