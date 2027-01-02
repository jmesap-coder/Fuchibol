package com.fuchibol.app.ui

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fuchibol.app.App
import com.fuchibol.app.juego.*
import com.fuchibol.app.polla.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface Ruta {
    data class Partido(val c: Cruce) : Ruta
    data class Equipo(val clave: String) : Ruta
    data class Jugar(val c: Cruce, val arranque: Arranque = Arranque()) : Ruta
    /** lado: 0 local, 1 visitante, 2 favorito, 3 buscar un equipo para ver su ficha, 100+i puesto i del torneo propio */
    data class Elegir(val lado: Int) : Ruta
    data object BuscarTabla : Ruta
    data object ElegirTorneo : Ruta
    data object Ajustes : Ruta
    /** Un grupo de amigos. */
    data class Polla(val id: String) : Ruta
    /** Crear un grupo, o cambiar el de [id]. */
    data class ArmarPolla(val id: String?) : Ruta
    data object EntrarPolla : Ruta
    data object Cuenta : Ruta
    /** Activación inicial: elegir equipos, explicar avisos y ofrecer una notificación de prueba. */
    data object Onboarding : Ruta
}

/** Filtro de la lista de Partidos para el día elegido. "Con campana" son solo campanas explícitas. */
enum class FiltroPartidos { TODOS, VIVO, MIOS, CAMPANA }

class Modelo(a: Application) : AndroidViewModel(a) {
    private val app = a as App
    val repo = app.repo
    val fallo = MutableStateFlow(false)
    /** 0 Partidos, 1 Simulador, 2 Competiciones, 3 Tú. */
    var pestana by mutableIntStateOf(0)
    val rutas = mutableStateListOf<Ruta>()

    // Partidos
    /** La fecha elegida a mano se recuerda entre arranques; el día automático no se guarda. */
    var dia by mutableStateOf(repo.gustos.diaGuardado())
    var filtro by mutableStateOf(FiltroPartidos.TODOS)
    fun elegirDia(d: LocalDate) { dia = d; repo.gustos.guardarDia(d) }
    /** Salto desde el detalle o desde un vacío: Inicio, ese día y sin filtros que lo escondan. */
    fun abrirDia(d: LocalDate) { filtro = FiltroPartidos.TODOS; elegirDia(d); rutas.clear(); pestana = 0 }
    /** Desde un partido: su competición entera, en la primera vista. */
    fun abrirTabla(div: String, ed: Int?) { liga = div; vista = 0; edicion = ed?.let { div to it }; rutas.clear(); pestana = 2 }
    // Predecir
    var modoSeleccion by mutableStateOf(false)
    var local by mutableStateOf<String?>(null)
    var visita by mutableStateOf<String?>(null)
    var sede by mutableIntStateOf(0)
    var torneo by mutableStateOf("FIFA World Cup")
    // Tablas
    var liga by mutableStateOf("E0")
    var vista by mutableIntStateOf(0)
    /** La tabla con ganados, empatados, perdidos y goles, en lugar de la resumida con la forma. */
    var tablaCompleta by mutableStateOf(false)
    /** Edición elegida de una copa: código y año. */
    var edicion by mutableStateOf<Pair<String, Int>?>(null)
    /** Simulador: 0 partido, 1 torneo. */
    var vistaPron by mutableIntStateOf(0)
    /** Tú: 0 marcadores, 1 aciertos, 2 equipos, 3 amigos. */
    var vistaTu by mutableIntStateOf(0)
    var mios by mutableStateOf(false)
    var mes by mutableStateOf<java.time.YearMonth?>(null)
    var todosLosMeses by mutableStateOf(false)
    // Torneo
    var torneoSim by mutableStateOf("UCL")
    var simHoy by mutableStateOf(true)
    var sim by mutableStateOf<Simulacion?>(null)
    /** Probabilidad de ser campeón antes de jugar nada, para contarla al final. */
    var previa by mutableStateOf<Map<String, Double>>(emptyMap())
    /** Campeones de las simulaciones de esta sesión, por torneo. */
    val palmares = mutableStateMapOf<String, List<String>>()
    var propioSel by mutableStateOf(false)
    var propios by mutableStateOf<List<String>>(emptyList())
    private var tor: Pair<com.fuchibol.app.datos.Estado, Torneador>? = null
    fun torneador(e: com.fuchibol.app.datos.Estado): Torneador = synchronized(palmares) { tor?.takeIf { it.first === e }?.second ?: Torneador(e).also { tor = e to it } }
    fun abrirTorneo(cod: String, hoy: Boolean) { torneoSim = cod; simHoy = hoy; sim = null; previa = emptyMap() }
    fun poner(s: Simulacion) { val antes = sim?.campeon; sim = s; val c = s.campeon; if (c != null && antes == null) palmares[torneoSim] = palmares[torneoSim].orEmpty() + c }

    init { viewModelScope.launch { runCatching { repo.cargar() }.onFailure { fallo.value = true } } }

    /** Abre por un aviso: no debe taparse con la activación inicial. */
    private var abrioAviso = false
    fun alAbrir() {
        viewModelScope.launch { runCatching { repo.actualizar() }; app.sincronizarAmigos() }
        revisarVersion()
        abrirSiCorresponde()
    }
    /**
     * Muestra la activación inicial en una instalación limpia, en cuanto los datos están listos.
     * No se llama desde la composición: solo al abrir la app, para no interrumpir una ruta
     * (ni un aviso, que tiene prioridad) ni las pruebas que montan la pantalla directamente.
     */
    /** Cada apertura de la activación estrena estado de pasos: si se saltó, al volver desde la tarjeta empieza de nuevo. */
    var onboardingSesion by mutableIntStateOf(0)
        private set
    fun abrirSiCorresponde() {
        viewModelScope.launch {
            runCatching { repo.estado.filterNotNull().first() }.getOrNull() ?: return@launch
            val g = repo.gustos
            // Quien ya tenía equipos no necesita la activación inicial, aunque entre por un aviso;
            // si más tarde los quita, solo le queda la tarjeta de Inicio, no un onboarding que nunca pidió.
            if (g.favoritos.value.isNotEmpty()) {
                if (!g.onboardingVisto.value) g.marcarOnboardingVisto()
                return@launch
            }
            // Un aviso tiene prioridad; otra ruta o pestaña abierta tampoco se interrumpe.
            if (abrioAviso || rutas.isNotEmpty() || pestana != 0 || g.onboardingVisto.value) return@launch
            onboardingSesion++; rutas += Ruta.Onboarding
        }
    }
    /** Desde la tarjeta de Inicio. Sirve aunque la activación ya se hubiera saltado antes. */
    fun abrirOnboarding() { if (Ruta.Onboarding !in rutas) { onboardingSesion++; rutas += Ruta.Onboarding } }
    /** Fin o "Saltar": la activación no vuelve a abrirse sola, pero la tarjeta sigue si no hay favoritos. */
    fun cerrarOnboarding() {
        repo.gustos.marcarOnboardingVisto()
        if (rutas.lastOrNull() == Ruta.Onboarding) rutas.removeAt(rutas.size - 1)
    }
    /** Solo gira el indicador si la persona pidió actualizar; la actualización automática no distrae. */
    var pedido by mutableStateOf(false)
    fun actualizar() { viewModelScope.launch { pedido = true; try { runCatching { repo.actualizar(true) } } finally { pedido = false } } }
    /** Desde un aviso: [k] es "local>visita>día". Si los datos aún se están abriendo, espera. */
    fun abrirPartido(k: String) {
        val (a, b, d) = k.split('>').takeIf { it.size == 3 } ?: return
        abrioAviso = true
        viewModelScope.launch {
            val e = repo.estado.filterNotNull().first()
            val p = e.partidos.filter { it.local == a && it.visita == b }.minByOrNull { kotlin.math.abs(it.dia - (d.toIntOrNull() ?: 0)) } ?: return@launch
            rutas.clear(); rutas += Ruta.Partido(p.cruce(e))
        }
    }
    /** Desde el widget de la polla: [id] es el grupo, o vacío para entrar a Amigos. */
    fun abrirGrupo(id: String) {
        abrioAviso = true; rutas.clear(); pestana = 3; vistaTu = if (amigos != null) 3 else 0
        if (circulo.value.pollas.any { it.id == id }) rutas += Ruta.Polla(id)
    }
    /** Desde el widget de partidos cuando no hay equipos. */
    fun abrirEquipos() { abrioAviso = true; rutas.clear(); pestana = 0; rutas += Ruta.Elegir(2) }
    /** Sube cada vez que hay que llevar la vista a la tarjeta de la versión nueva. */
    var verVersion by mutableIntStateOf(0)
    /** Desde la notificación: la tarjeta vuelve aunque se le hubiera dicho "Ahora no". */
    fun abrirVersion() { abrioAviso = true; rutas.clear(); pestana = 0; repo.gustos.traerVersion(); verVersion++; viewModelScope.launch { versiones.abrir(); if (versiones.nueva.value == null) buscarAhora() } }
    // Versión de la app
    val versiones get() = app.versiones
    /** Pregunta por una versión nueva, como mucho cada seis horas. */
    private fun revisarVersion() { viewModelScope.launch {
        versiones.abrir(); val ahora = System.currentTimeMillis()
        if (ahora - repo.gustos.versionVista !in 0 until 6 * 3600_000L) buscarAhora()
    } }
    private suspend fun buscarAhora() { if (versiones.buscar()) repo.gustos.versionVista = System.currentTimeMillis() }
    fun buscarVersion() { viewModelScope.launch { buscarAhora() } }
    fun bajarVersion(alListo: (java.io.File) -> Unit) { viewModelScope.launch { versiones.bajar()?.let(alListo) } }
    fun posponerVersion() { versiones.nueva.value?.let { repo.gustos.posponerVersion(it.codigo) } }

    // Amigos
    val amigos get() = app.amigos
    val circulo: MutableStateFlow<Circulo> by lazy { amigos?.circulo ?: MutableStateFlow(Circulo()) }
    var fallaPolla by mutableStateOf<String?>(null)
    /** El nombre de pila de la cuenta de Google, solo para proponer un apodo. */
    var nombreGoogle = ""
    fun <X> conAmigos(alListo: (X) -> Unit = {}, f: suspend (Amigos) -> X) {
        val a = amigos ?: return; fallaPolla = null
        viewModelScope.launch { try { alListo(f(a)) } catch (e: Aviso) { fallaPolla = e.message } }
    }
    fun entrarConGoogle(actividad: android.content.Context) = conAmigos<Unit> { a -> Google.elegir(actividad, app.proyecto!!.clienteWeb)?.let { nombreGoogle = it.nombre; a.entrar(it.credencial) } }
    fun cerrarSesion(c: android.content.Context) = conAmigos({ volver() }) { it.cerrar(); Google.olvidar(c) }
    fun borrarCuenta(actividad: android.content.Context) = conAmigos({ si: Boolean -> if (si) volver() }) { a -> Google.elegir(actividad, app.proyecto!!.clienteWeb)?.let { a.borrarTodo(it.credencial); Google.olvidar(actividad); true } ?: false }

    fun ir(r: Ruta) { rutas += r }
    fun volver() { rutas.removeLastOrNull() }
    private fun <T> MutableList<T>.removeLastOrNull(): T? = if (isEmpty()) null else removeAt(size - 1)

    fun elegir(lado: Int, clave: String) {
        repo.gustos.registrarReciente(clave)
        when (lado) {
            0 -> { local = clave; if (visita == clave || !compatibles(clave, visita)) visita = null }
            1 -> { visita = clave; if (local == clave || !compatibles(clave, local)) local = null }
            2 -> repo.gustos.alternar(clave)
            else -> { val l = propios.toMutableList(); val i = lado - 100; val j = l.indexOf(clave); if (j >= 0) l[j] = l[i]; l[i] = clave; propios = l; sim = null }
        }
    }

    /** Un club no puede enfrentar a una selección. */
    private fun compatibles(a: String, b: String?): Boolean {
        if (b == null) return true
        val e = repo.estado.value ?: return true
        return e.esSeleccion(a) == e.esSeleccion(b)
    }
}
