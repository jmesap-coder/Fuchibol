package com.fuchibol.app

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.*
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.polla.*
import kotlinx.coroutines.*
import com.fuchibol.app.vivo.EnVivo
import com.fuchibol.app.vivo.Vivos
import com.fuchibol.app.widget.Widgets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class App : Application() {
    val repo by lazy { Repositorio(this) }
    /** Avisa de versiones nuevas de la app y las descarga. */
    val versiones by lazy { Versiones(File(cacheDir, "version"), PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0)).toInt(), Build.VERSION.SDK_INT, baseVersiones, apiVersiones) }
    /** De dónde salen las versiones nuevas. Las pruebas ponen su propio servidor. */
    var baseVersiones = Versiones.BASE
    var apiVersiones = Versiones.API
    /** El proyecto de Firebase de la polla; nulo si la app se armó sin google-services.json. */
    val proyecto by lazy { runCatching { assets.open("google-services.json").use { it.reader().readText() } }.getOrNull()?.let { Proyecto.leer(it, packageName, Google.cabeceras(this)) } }
    /** Los grupos de amigos. Nulo si no hay proyecto: esa parte no se muestra. */
    var amigos: Amigos? = null

    /** Pone al día los grupos con lo que la app sabe en este momento. */
    suspend fun sincronizarAmigos(forzar: Boolean = false) { val e = repo.estado.value ?: return; amigos?.sincronizar(e, repo.gustos.pronosticos.value.values, forzar) }
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var vigilia: Job? = null
    /** Empieza a redibujar los widgets con cada cambio. Sin ninguno puesto no hace nada. */
    @Synchronized fun vigilarWidgets() { if (vigilia == null && Widgets.hay(this)) vigilia = ambito.launch { Widgets.vigilar(this@App) } }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(CANAL, "Partidos de tus equipos", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CANAL_GOLES, "Goles, penaltis, rojas y lesiones", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
            NotificationChannel(CANAL_SEGUIMIENTO, "Marcador mientras se juega", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(AvisoLesiones.CANAL, "Noticias de lesiones de tus equipos", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(AvisoVersion.CANAL, "Versiones nuevas de la app", NotificationManager.IMPORTANCE_DEFAULT)))
        // cualquier cambio de equipos, campanas o avisos rehace la lista de partidos por seguir
        ambito.launch {
            combine(repo.gustos.favoritos, repo.gustos.campanas, repo.gustos.avisos, repo.gustos.clases) { a, b, c, d -> listOf(a, b, c, d) }
                .collectLatest { delay(1500); runCatching { Vivos.planear(this@App) }; runCatching { AvisoLesiones.revisar(this@App) } }
        }
        amigos = proyecto?.let { Amigos(Nube(it), File(filesDir, "polla.json"), repo.gustos::guardar) }
        // un marcador recién puesto sube a los grupos sin esperar a que se abran
        if (amigos != null) ambito.launch { repo.gustos.pronosticos.drop(1).collectLatest { delay(1200); sincronizarAmigos(true) } }
        vigilarWidgets()
        val red = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        runCatching {
            WorkManager.getInstance(this).enqueueUniquePeriodicWork("actualizar", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<Actualizador>(8, TimeUnit.HOURS).setConstraints(red).setInitialDelay(4, TimeUnit.HOURS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES).build())
            WorkManager.getInstance(this).enqueueUniquePeriodicWork("version", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<RevisorVersion>(3, TimeUnit.HOURS).setConstraints(red).setInitialDelay(3, TimeUnit.HOURS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES).build())
            WorkManager.getInstance(this).enqueueUniquePeriodicWork("lesiones", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<RevisorLesiones>(30, TimeUnit.MINUTES).setConstraints(red).build())
        }
    }

    companion object { const val CANAL = "partidos"; const val CANAL_GOLES = "goles"; const val CANAL_SEGUIMIENTO = "seguimiento" }
}

/** Gustos y pronósticos del usuario. Todo queda en el teléfono. */
class Gustos(c: Context) {
    private val p = c.getSharedPreferences("gustos", Context.MODE_PRIVATE)
    val favoritos = MutableStateFlow(p.getStringSet("favoritos", emptySet())!!.toSet())
    val pronosticos = MutableStateFlow(deTexto(p.getString("pronosticos", "[]")!!).associateBy { it.clave })
    val tema = MutableStateFlow(p.getInt("tema", 0))
    val avisos = MutableStateFlow(p.getBoolean("avisos", false))
    /** Qué se avisa: las clases en vivo (1, 2, 4, 8 y 32, las lesiones) y, con 16, el pronóstico del día. */
    val clases = MutableStateFlow(p.getInt("clases", 63).let { v ->
        // las lesiones llegaron en la 4.1: quien ya tenía elegido qué avisar las recibe encendidas, una sola vez
        if (p.getBoolean("conLesiones", false)) v else (v or 32).also { n -> p.edit { putBoolean("conLesiones", true); putInt("clases", n) } }
    })
    /** Partidos sueltos marcados con la campana: "local>visita>día". */
    val campanas = MutableStateFlow(p.getStringSet("campanas", emptySet())!!.toSet())
    var revisado: Long get() = p.getLong("revisado", 0); set(v) = p.edit { putLong("revisado", v) }
    /** Versión de la app con la que se bajaron los datos: una nueva puede necesitar fuentes que la anterior no pedía. */
    var version: Int get() = p.getInt("version", 0); set(v) = p.edit { putInt("version", v) }
    /** Última vez que se insistió con lo que no había llegado. */
    var reintento: Long get() = p.getLong("reintento", 0); set(v) = p.edit { putLong("reintento", v) }
    /** Última vez que se preguntó si hay un modelo más nuevo. */
    var modeloVisto: Long get() = p.getLong("modelo", 0); set(v) = p.edit { putLong("modelo", v) }
    /** Última vez que se preguntó si hay una versión nueva de la app. */
    var versionVista: Long get() = p.getLong("versionVista", 0); set(v) = p.edit { putLong("versionVista", v) }
    /** Si se manda una notificación cuando sale una versión nueva, y la última que ya se avisó o se vio en la app. */
    val avisosVersion = MutableStateFlow(p.getBoolean("avisosVersion", true))
    fun ponerAvisosVersion(v: Boolean) { avisosVersion.value = v; p.edit { putBoolean("avisosVersion", v) } }
    var versionAvisada: Int get() = p.getInt("versionAvisada", 0); set(v) = p.edit { putInt("versionAvisada", v) }
    /** La versión a la que se le dijo "Ahora no" y cuándo. */
    val versionPospuesta = MutableStateFlow(p.getInt("versionPospuesta", 0) to p.getLong("versionPospuestaEl", 0))
    fun posponerVersion(codigo: Int) { val t = System.currentTimeMillis(); versionPospuesta.value = codigo to t; p.edit { putInt("versionPospuesta", codigo); putLong("versionPospuestaEl", t) } }
    fun traerVersion() { versionPospuesta.value = 0 to 0L; p.edit { putInt("versionPospuesta", 0) } }
    var avisados: Set<String> get() = p.getStringSet("avisados", emptySet())!!; set(v) = p.edit { putStringSet("avisados", v) }
    /** La activación inicial ya se mostró (aunque se saltara): no se vuelve a abrir sola. */
    val onboardingVisto = MutableStateFlow(p.getBoolean("onboardingVisto", false))
    /**
     * Ya se pidió el permiso de notificaciones alguna vez: distingue "sin pedir" de "denegado para siempre".
     * Observable: la pantalla de activación y Ajustes la leen para reaccionar a una denegación.
     */
    private val permisoPedidoEstado = mutableStateOf(p.getBoolean("permisoPedido", false))
    var permisoPedido: Boolean
        get() = permisoPedidoEstado.value
        set(v) { permisoPedidoEstado.value = v; p.edit { putBoolean("permisoPedido", v) } }
    fun marcarOnboardingVisto() { onboardingVisto.value = true; p.edit { putBoolean("onboardingVisto", true) } }
    /** Último día del calendario elegido a mano en Partidos (epochDay); null si nunca se eligió. */
    private var ultimoDia: Long get() = p.getLong("ultimoDia", Long.MIN_VALUE); set(v) = p.edit { putLong("ultimoDia", v) }
    fun diaGuardado(): LocalDate? = ultimoDia.takeIf { it != Long.MIN_VALUE }?.let { LocalDate.ofEpochDay(it) }
    fun guardarDia(d: LocalDate) { ultimoDia = d.toEpochDay() }
    /** Últimos equipos elegidos en el selector, del más reciente al más antiguo. Clave propia, tope 10. */
    val recientes = MutableStateFlow(p.getString("recientes", "").orEmpty().split('\n').filter { it.isNotBlank() })
    fun registrarReciente(clave: String) {
        recientes.value = (listOf(clave) + recientes.value.filter { it != clave }).take(10)
        p.edit { putString("recientes", recientes.value.joinToString("\n")) }
    }

    fun alternar(clave: String) { favoritos.value = favoritos.value.let { if (clave in it) it - clave else it + clave }; p.edit { putStringSet("favoritos", favoritos.value) } }
    /** Ligas y copas que la persona quiere tener a la mano en Tablas. */
    val tablas = MutableStateFlow(p.getStringSet("tablas", setOf("COL", "UCL", "LIB", "E0", "SP1"))!!.toSet())
    fun alternarTabla(k: String) { tablas.value = tablas.value.let { if (k in it) it - k else it + k }; p.edit { putStringSet("tablas", tablas.value) } }
    fun ponerClase(bit: Int, si: Boolean) { clases.value = if (si) clases.value or bit else clases.value and bit.inv(); p.edit { putInt("clases", clases.value) } }
    fun alternarCampana(k: String) { campanas.value = campanas.value.let { if (k in it) it - k else it + k }; p.edit { putStringSet("campanas", campanas.value) } }
    fun limpiarCampanas() { val hoy = LocalDate.now().toEpochDay(); campanas.value = campanas.value.filter { it.substringAfterLast('>').toLong() >= hoy - 2 }.toSet(); p.edit { putStringSet("campanas", campanas.value) } }
    fun guardar(x: Pronostico) { pronosticos.value += x.clave to x; escribir() }
    fun borrar(clave: String) { pronosticos.value -= clave; escribir() }
    private fun escribir() = p.edit { putString("pronosticos", aTexto(pronosticos.value.values)) }
    fun ponerTema(v: Int) { tema.value = v; p.edit { putInt("tema", v) } }
    fun ponerAvisos(v: Boolean) { avisos.value = v; p.edit { putBoolean("avisos", v) } }
}

const val VERSION = 15

enum class Sincro { QUIETO, BAJANDO, LISTO, SIN_RED }

class Repositorio(private val app: Context) {
    val gustos = Gustos(app)
    val estado = MutableStateFlow<Estado?>(null)
    val sincro = MutableStateFlow(Sincro.QUIETO)
    private val paquetes = Paquetes(File(app.filesDir, "modelo")) { n -> app.assets.open("datos/$n").use { it.reader().readText() } }
    /** El modelo que se está usando: el de la app o uno más nuevo que se descargó. */
    val paquete = MutableStateFlow(paquetes.vigente())
    private val fuentes = Fuentes(File(app.filesDir, "fuentes"))
    /** Cómo está cada fuente: cuándo respondió y qué le falta. */
    val salud = MutableStateFlow(fuentes.salud())
    private val turno = Mutex()
    private val finales = Finales(File(File(app.filesDir, "fuentes"), Finales.ARCHIVO))
    /** Sube cada vez que se conoce un final que el estado todavía no tiene. La pantalla lo rehace cuando está a la vista. */
    val porIncorporar = MutableStateFlow(0)
    @Volatile private var incorporados = 0

    fun anotarFinales(l: List<EnVivo>) {
        val ligas = Vivos.equivalencias(app).ligas; val equipos = Vivos.equivalencias(app).equipos; val copas = estado.value?.idsCopa.orEmpty()
        if (finales.anotar(l) { x -> if (x.liga in ligas) x.detalle == "STATUS_FULL_TIME" && x.local.id in equipos && x.visita.id in equipos else x.id in copas }) porIncorporar.update { it + 1 }
    }

    /** Pide los días con partidos que ya debieron terminar y siguen sin marcador. No pide nada si no falta ninguno. */
    suspend fun buscarFinales() = withContext(Dispatchers.IO) {
        val e = estado.value ?: return@withContext; val eq = Vivos.equivalencias(app)
        for (d in Finales.diasPendientes(e.partidos, System.currentTimeMillis() / 1000) { it.copa != null || eq.ruta(it.div) != null }) {
            if (finales.diaListo(d)) continue
            val l = runCatching { Vivos.dia(d) }.getOrNull() ?: continue
            anotarFinales(l)
            // si todos los de ese día ya se definieron (o se aplazaron), no hay que volver a pedirlo
            if (d < Vivos.hoy() && l.none { it.estado == "in" || (it.estado == "pre" && it.liga in eq.ligas) }) finales.marcarDia(d)
        }
    }

    suspend fun incorporar() {
        if (porIncorporar.value == incorporados || estado.value == null) return
        turno.withLock { val n = porIncorporar.value; if (n != incorporados) { estado.value = withContext(Dispatchers.Default) { construir() }; incorporados = n } }
    }

    private fun construir() = paquetes.usar { p -> Estado.construir(p::leer, fuentes.leer()).also { paquete.value = p } }

    /** Busca un modelo más nuevo, como mucho una vez al día. Si llega uno bueno, rehace el estado con él. */
    private suspend fun buscarModelo(forzar: Boolean) {
        val ahora = System.currentTimeMillis()
        if (!forzar && ahora - gustos.modeloVisto in 0 until 20 * 3600_000L) return
        val hay = withContext(Dispatchers.IO) { runCatching { paquetes.buscar() }.onSuccess { gustos.modeloVisto = ahora }.getOrDefault(false) }
        if (hay) turno.withLock { val n = porIncorporar.value; estado.value = withContext(Dispatchers.Default) { construir() }; incorporados = n }
    }

    suspend fun cargar() = turno.withLock { if (estado.value == null) { val n = porIncorporar.value; estado.value = withContext(Dispatchers.Default) { construir() }; incorporados = n } }

    /** Hay archivos que no llegaron por un problema que puede ser pasajero. */
    val faltaAlgo get() = salud.value.values.any { s -> s.fallas.values.any { it.pasajero } }

    /**
     * Baja lo nuevo y rehace el estado. Sin [forzar], no molesta a las fuentes más de una vez cada tres horas; si algo no llegó, lo pide
     * de nuevo a los diez minutos, solo eso.
     */
    suspend fun actualizar(forzar: Boolean = false) {
        cargar(); buscarFinales()
        val ahora = System.currentTimeMillis(); val reciente = !forzar && gustos.version == VERSION && ahora - gustos.revisado in 0 until 3 * 3600_000L
        if (reciente && (!faltaAlgo || ahora - maxOf(gustos.reintento, gustos.revisado) < REINTENTO)) return
        turno.withLock {
            sincro.value = Sincro.BAJANDO; gustos.reintento = ahora
            val r = withContext(Dispatchers.IO) { runCatching { fuentes.bajar(LocalDate.now(), soloFallidos = reciente) }.getOrNull() }
            salud.value = fuentes.salud()
            // si solo se insistía con una fuente caída y sigue sin responder, no es que falte internet
            if (r == null || r.bien == 0) { sincro.value = if (reciente) Sincro.LISTO else Sincro.SIN_RED; return }
            val n = porIncorporar.value
            if (r.cambios > 0 || n != incorporados) { estado.value = withContext(Dispatchers.Default) { construir() }; incorporados = n }
            if (!reciente) gustos.revisado = System.currentTimeMillis()
            gustos.version = VERSION; sincro.value = Sincro.LISTO
        }
        buscarModelo(forzar)
    }

    private companion object { const val REINTENTO = 10 * 60_000L }
}

/** Corre solo, unas tres veces al día y con internet: actualiza y avisa si juega un equipo favorito. */
class Actualizador(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as App).repo
        repo.actualizar(); avisar(repo); (applicationContext as App).sincronizarAmigos(true); runCatching { Vivos.planear(applicationContext as App) }
        return if ((repo.sincro.value == Sincro.SIN_RED || repo.faltaAlgo) && runAttemptCount < 3) Result.retry() else Result.success()
    }

    private fun avisar(repo: Repositorio) {
        val c = applicationContext; val e = repo.estado.value ?: return
        if (!repo.gustos.avisos.value || repo.gustos.clases.value and 16 == 0) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val ahora = System.currentTimeMillis() / 1000; val fav = repo.gustos.favoritos.value
        for (p in e.partidos) {
            val t = p.inicio ?: continue; val k = e.clave(p)
            if (p.jugado || t !in ahora..ahora + 24 * 3600 || (p.local !in fav && p.visita !in fav) || k in repo.gustos.avisados) continue
            val r = e.predecir(p); val q = pct3(r.p)
            val abrir = PendingIntent.getActivity(c, k.hashCode(), Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.PARTIDO, Vivos.campana(p.local, p.visita, p.dia)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(c, App.CANAL).setSmallIcon(R.drawable.ic_banderin).setColor(0xFFD5320F.toInt())
                .setContentTitle("${e.nombre(p.local)} vs. ${e.nombre(p.visita)}, ${p.hora(ZONA)}")
                .setContentText("Gana ${e.equipo(p.local).abr} ${q[0]}% · Empate ${q[1]}% · Gana ${e.equipo(p.visita).abr} ${q[2]}%")
                .setContentIntent(abrir).setAutoCancel(true).build()
            NotificationManagerCompat.from(c).notify(k.hashCode(), n)
            repo.gustos.avisados = (repo.gustos.avisados + k).toList().takeLast(200).toSet()
        }
    }
}
