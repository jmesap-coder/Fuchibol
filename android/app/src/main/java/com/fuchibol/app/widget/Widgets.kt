package com.fuchibol.app.widget

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.work.*
import com.fuchibol.app.App
import com.fuchibol.app.ui.Escudos
import com.fuchibol.app.vivo.LectorVivo
import com.fuchibol.app.vivo.Vivos
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Mantiene al día los widgets. Mientras la app o el seguimiento en vivo están despiertos, cada cambio se dibuja enseguida. Con la app cerrada, [Reloj]
 * suena cuando algo de lo que se ve va a cambiar (un partido empieza, pasa la medianoche) y cada dos minutos durante un partido, solo con la pantalla prendida.
 */
object Widgets {
    private val turno = Mutex()
    private fun archivo(c: Context) = File(c.filesDir, "widgets.json")
    internal fun memoria(c: Context): SharedPreferences = c.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    internal fun ids(c: Context, k: Class<*>): IntArray = AppWidgetManager.getInstance(c)?.getAppWidgetIds(ComponentName(c, k)) ?: IntArray(0)
    fun hay(c: Context) = ids(c, WidgetPartidos::class.java).isNotEmpty() || ids(c, WidgetPolla::class.java).isNotEmpty()
    fun leer(c: Context): Resumen? = runCatching { archivo(c).readText() }.getOrNull()?.let(Resumen::deTexto)
    private fun ahora() = System.currentTimeMillis() / 1000

    /** Redibuja cuando cambia algo de lo que se muestra, como mucho una vez por segundo. */
    suspend fun vigilar(app: App) {
        val g = app.repo.gustos
        combine(listOf(app.repo.estado, g.favoritos, g.campanas, g.tema, Vivos.ahora, app.amigos?.circulo ?: flowOf(null))) { }.conflate().collect { if (hay(app)) runCatching { alDia(app) }; delay(1000) }
    }

    /** Rehace el resumen con lo que la app sabe, lo guarda y lo dibuja. Si los modelos no están abiertos, solo cambian los marcadores. */
    suspend fun alDia(app: App, leidas: Set<String> = emptySet()) = withContext(Dispatchers.Default) {
        turno.withLock {
            val antes = leer(app); val e = app.repo.estado.value; val g = app.repo.gustos; val t = ahora()
            val r = (if (e != null) resumir(app, e, g.favoritos.value, g.campanas.value, app.amigos?.circulo?.value, antes, t) else antes)?.conVivos(Vivos.ahora.value, leidas, t)
            if (r != null && r != antes) { val f = archivo(app); val x = File(f.path + ".tmp"); x.writeText(r.aTexto()); x.renameTo(f) }
            pintar(app, r); r
        }
    }

    /** Dibuja todos con lo guardado y pone el reloj para el próximo cambio. */
    internal fun pintar(c: Context, r: Resumen? = leer(c), buscando: Boolean = false) {
        val m = AppWidgetManager.getInstance(c) ?: return; val d = Dibujo(c)
        for (i in ids(c, WidgetPartidos::class.java)) runCatching { m.updateAppWidget(i, repartir(m.getAppWidgetOptions(i)) { d.partidos(r, it, buscando) }) }
        for (i in ids(c, WidgetPolla::class.java)) { val g = memoria(c).getString("g$i", null); runCatching { m.updateAppWidget(i, repartir(m.getAppWidgetOptions(i)) { d.polla(r, it, g, i) }) } }
        programar(c, r)
    }

    /** Un dibujo por cada tamaño en que el teléfono lo puede mostrar. */
    internal fun repartir(o: Bundle?, f: (SizeF) -> RemoteViews): RemoteViews {
        if (Build.VERSION.SDK_INT >= 31) {
            @Suppress("DEPRECATION") val l = o?.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().distinct().take(8)
            if (l.isNotEmpty()) return RemoteViews(l.associateWith(f))
        }
        fun n(k: String) = o?.getInt(k, 0) ?: 0
        val a = n(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH); val b = n(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT); val x = n(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH); val y = n(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        if (a <= 0 || b <= 0) return f(SizeF(280f, 160f))
        val parado = f(SizeF(a.toFloat(), b.toFloat())); return if (x <= 0 || y <= 0 || (x == a && y == b)) parado else RemoteViews(f(SizeF(x.toFloat(), y.toFloat())), parado)
    }

    internal fun alTocar(c: Context, accion: String, widget: Int): PendingIntent =
        PendingIntent.getBroadcast(c, widget, Intent(c, if (accion == WidgetPolla.OTRO) WidgetPolla::class.java else WidgetPartidos::class.java).setAction(accion).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** La alarma no despierta el teléfono: si la pantalla está apagada, suena al prenderla, que es cuando alguien va a mirar. */
    @SuppressLint("MissingPermission", "ScheduleExactAlarm")
    private fun programar(c: Context, r: Resumen?) {
        val am = c.getSystemService(AlarmManager::class.java); val pi = PendingIntent.getBroadcast(c, 2, Intent(c, Reloj::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (r == null || !hay(c)) { am.cancel(pi); return }
        val t = r.proximo(ahora()) * 1000
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, t, pi) else am.set(AlarmManager.RTC, t, pi)
    }

    /** Sale a internet solo si hay algo que buscar: un partido en curso, una tabla por cerrar o datos que nunca se prepararon. */
    internal fun buscarSiHaceFalta(c: Context, r: Resumen? = leer(c)): Boolean {
        val t = ahora(); val polla = ids(c, WidgetPolla::class.java).isNotEmpty() && r?.pollaPorVer(t, memoria(c).getLong("polla", 0)) == true
        if (r != null && !polla && r.partidos.none { it.porSeguir(t) }) return false
        val p = OneTimeWorkRequestBuilder<PonerAlDia>()
        if (Build.VERSION.SDK_INT >= 31) p.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(c).enqueueUniqueWork("widgets", ExistingWorkPolicy.KEEP, p.build()); return true
    }

    /** Lo que hace el trabajo de fondo. */
    suspend fun buscar(app: App) {
        val t = ahora(); var r = leer(app); val m = memoria(app)
        if (r == null) { app.repo.cargar(); r = alDia(app) ?: return }
        val (conId, sinId) = r.partidos.filter { it.porSeguir(t) }.partition { it.id != null }; val leidas = HashSet<String>()
        withContext(Dispatchers.IO) {
            val l = conId.map { x -> async { runCatching { LectorVivo.uno(Vivos.pedir("scoreboard/${x.id}", conexion = 6000, lectura = 6000)) }.getOrNull() } }.awaitAll().filterNotNull()
            if (l.isNotEmpty()) { leidas += l.map { it.id }; Vivos.anotar(app, l) }
            // la lista del día pesa mucho más: se pide para conocer el id de un partido, y no a cada rato
            if (sinId.isNotEmpty() && t - m.getLong("lista", 0) !in 0 until 600 && Vivos.refrescar(app)) m.edit { putLong("lista", t) }
        }
        if (ids(app, WidgetPolla::class.java).isNotEmpty() && r.pollaPorVer(t, m.getLong("polla", 0))) {
            m.edit { putLong("polla", t) }; app.repo.cargar(); app.repo.buscarFinales(); app.repo.incorporar(); app.sincronizarAmigos(true)
        }
        alDia(app, leidas)
    }

    /** Baja los escudos que falten de los partidos que se ven. Devuelve si llegó alguno. */
    suspend fun traerEscudos(c: Context): Boolean {
        if (!Escudos.activo || ids(c, WidgetPartidos::class.java).isEmpty()) return false
        val l = leer(c)?.enOrden(ahora()).orEmpty().take(8).flatMap { listOf(it.local, it.visita) }.distinct().mapNotNull { Escudos.id(c, it) }.flatMap { listOf(it to true, it to false) }.filter { (i, n) -> Escudos.guardado(c, i, n) == null }
        return withTimeoutOrNull(20_000) { coroutineScope { l.map { (i, n) -> async { Escudos.traer(c, i, n) != null } }.awaitAll() } }.orEmpty().any { it }
    }
}

/** Lo que tarda o usa internet se hace aquí, fuera del widget. */
class PonerAlDia(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { val app = applicationContext as App; runCatching { Widgets.buscar(app); if (Widgets.traerEscudos(app)) Widgets.pintar(app) }.onFailure { Widgets.pintar(app) }; return Result.success() }
}

private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Default)
/** Un trabajo corto después de que Android avisa, sin trabar la pantalla de inicio. */
private fun BroadcastReceiver.aparte(f: () -> Unit) { val p = goAsync(); ambito.launch { try { runCatching(f) } finally { p?.finish() } } }

/** Suena cuando algo de lo que se ve va a cambiar, o si la persona cambió la hora del teléfono. */
class Reloj : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (Widgets.hay(c)) aparte { val r = Widgets.leer(c); Widgets.pintar(c, r); Widgets.buscarSiHaceFalta(c, r) } }
}

abstract class WidgetBase : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = aparte { (c.applicationContext as App).vigilarWidgets(); val r = Widgets.leer(c); Widgets.pintar(c, r); Widgets.buscarSiHaceFalta(c, r) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = aparte { Widgets.pintar(c) }
}

/** El partido que importa de tus equipos, con el marcador en vivo o el pronóstico, y los que siguen. */
class WidgetPartidos : WidgetBase() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == REFRESCAR) aparte { Widgets.pintar(c, buscando = true); if (!Widgets.buscarSiHaceFalta(c)) Widgets.pintar(c) } else super.onReceive(c, i) }
    companion object { const val REFRESCAR = "com.fuchibol.app.widget.REFRESCAR" }
}

/** La tabla de un grupo de amigos. Con varios grupos, la flecha pasa al siguiente. */
class WidgetPolla : WidgetBase() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != OTRO) { super.onReceive(c, i); return }
        aparte {
            val l = Widgets.leer(c)?.grupos.orEmpty().map { it.id }; val k = "g" + i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0); val m = Widgets.memoria(c)
            if (l.isNotEmpty()) m.edit { putString(k, l[(maxOf(0, l.indexOf(m.getString(k, null))) + 1) % l.size]) }; Widgets.pintar(c)
        }
    }
    override fun onDeleted(c: Context, ids: IntArray) { Widgets.memoria(c).edit { for (i in ids) remove("g$i") } }
    companion object { const val OTRO = "com.fuchibol.app.widget.OTRO" }
}
