package com.fuchibol.app.ui

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fuchibol.app.App
import com.fuchibol.app.juego.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface Ruta {
    data class Partido(val c: Cruce) : Ruta
    data class Equipo(val clave: String) : Ruta
    data class Jugar(val c: Cruce) : Ruta
    /** lado: 0 local, 1 visitante, 2 favorito, 100+i puesto i de la copa */
    data class Elegir(val lado: Int) : Ruta
    data object BuscarTabla : Ruta
    data object Ajustes : Ruta
}

class Modelo(a: Application) : AndroidViewModel(a) {
    val repo = (a as App).repo
    val fallo = MutableStateFlow(false)
    var pestana by mutableIntStateOf(0)
    val rutas = mutableStateListOf<Ruta>()

    // Partidos
    var dia by mutableStateOf<LocalDate?>(null)
    // Predecir
    var modoSeleccion by mutableStateOf(false)
    var local by mutableStateOf<String?>(null)
    var visita by mutableStateOf<String?>(null)
    var sede by mutableIntStateOf(0)
    var torneo by mutableStateOf("FIFA World Cup")
    // Tablas
    var liga by mutableStateOf("E0")
    var vista by mutableIntStateOf(0)
    /** Edición elegida de una copa: código y año. */
    var edicion by mutableStateOf<Pair<String, Int>?>(null)
    // Tu juego: 0 pronósticos, 1 aciertos
    var vistaJuego by mutableIntStateOf(0)
    var mios by mutableStateOf(false)
    var mes by mutableStateOf<java.time.YearMonth?>(null)
    var todosLosMeses by mutableStateOf(false)
    // Copa
    var copa by mutableStateOf<Copa?>(null)

    init { viewModelScope.launch { runCatching { repo.cargar() }.onFailure { fallo.value = true } } }

    fun alAbrir() { viewModelScope.launch { runCatching { repo.actualizar() } } }
    /** Solo gira el indicador si la persona pidió actualizar; la actualización automática no distrae. */
    var pedido by mutableStateOf(false)
    fun actualizar() { viewModelScope.launch { pedido = true; try { runCatching { repo.actualizar(true) } } finally { pedido = false } } }
    /** Desde un aviso: [k] es "local>visita>día". Si los datos aún se están abriendo, espera. */
    fun abrirPartido(k: String) {
        val (a, b, d) = k.split('>').takeIf { it.size == 3 } ?: return
        viewModelScope.launch {
            val e = repo.estado.filterNotNull().first()
            val p = e.partidos.filter { it.local == a && it.visita == b }.minByOrNull { kotlin.math.abs(it.dia - (d.toIntOrNull() ?: 0)) } ?: return@launch
            rutas.clear(); rutas += Ruta.Partido(p.cruce(e))
        }
    }
    fun ir(r: Ruta) { rutas += r }
    fun volver() { rutas.removeLastOrNull() }
    private fun <T> MutableList<T>.removeLastOrNull(): T? = if (isEmpty()) null else removeAt(size - 1)

    fun elegir(lado: Int, clave: String) {
        when (lado) {
            0 -> { local = clave; if (visita == clave || !compatibles(clave, visita)) visita = null }
            1 -> { visita = clave; if (local == clave || !compatibles(clave, local)) local = null }
            2 -> repo.gustos.alternar(clave)
            else -> copa?.let { c ->
                val l = c.equipos.toMutableList(); val i = lado - 100; val j = l.indexOf(clave)
                if (j >= 0) l[j] = l[i]
                l[i] = clave; copa = Copa.nueva(l)
            }
        }
    }

    /** Un club no puede enfrentar a una selección. */
    private fun compatibles(a: String, b: String?): Boolean {
        if (b == null) return true
        val e = repo.estado.value ?: return true
        return e.esSeleccion(a) == e.esSeleccion(b)
    }
}
