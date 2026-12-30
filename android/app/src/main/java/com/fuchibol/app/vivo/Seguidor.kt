package com.fuchibol.app.vivo

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.fuchibol.app.*
import com.fuchibol.app.R
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Fuentes
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Un partido que hay que seguir porque juega un equipo favorito o porque se marcó con la campana. */
class Seguido(val id: String, val inicio: Long, val local: String, val visita: String) {
    companion object {
        fun aTexto(l: List<Seguido>) = buildJsonArray { for (s in l) add(buildJsonArray { add(s.id); add(s.inicio); add(s.local); add(s.visita) }) }.toString()
        fun deTexto(t: String?) = runCatching { Json.parseToJsonElement(t!!).jsonArray.map { it.jsonArray.let { a -> Seguido(a[0].jsonPrimitive.content, a[1].jsonPrimitive.long, a[2].jsonPrimitive.content, a[3].jsonPrimitive.content) } } }.getOrDefault(emptyList())
    }
}

/** Relación entre los equipos de la fuente en vivo y los de la app. */
class Equivalencias(json: String, val equipos: Map<String, String>, copas: Set<String>) {
    private val o = Json.parseToJsonElement(json).jsonObject
    private val nombres = o.getValue("nombres").jsonObject.mapValues { it.value.jsonPrimitive.content }
    fun nombre(b: Bando) = equipos[b.id]?.let { nombres[it] ?: it.substringAfter('|') } ?: b.nombre
    /** Divisiones de la app con marcador en vivo. */
    val divisiones = o.getValue("ligas").jsonObject.values.map { it.jsonArray[1].jsonPrimitive.content }.toSet() + copas
}

/** Marcadores en vivo: qué se sigue, cuándo despertar y lo último que se supo. */
object Vivos {
    private const val API = "https://site.api.espn.com/apis/site/v2/sports/soccer/all"
    private val NUEVA_YORK = ZoneId.of("America/New_York")

    /** Lo último de cada partido del día, por "local>visita" con las claves de la app. */
    val ahora = MutableStateFlow<Map<String, EnVivo>>(emptyMap())
    @Volatile private var eq: Equivalencias? = null
    fun equivalencias(c: Context) = eq ?: run {
        fun leer(n: String) = c.assets.open("datos/$n").use { it.reader().readText() }
        Equivalencias(leer("espn.json"), Estado.equivalencias(::leer), (Fuentes.COPAS + Fuentes.NACIONALES + Fuentes.SUPERCOPAS).map { it.second }.toSet()).also { eq = it }
    }
    fun memoria(c: Context): SharedPreferences = c.getSharedPreferences("vivo", Context.MODE_PRIVATE)
    fun plan(c: Context) = Seguido.deTexto(memoria(c).getString("plan", null))

    fun pedir(ruta: String): String {
        val con = URL("$API/$ruta").openConnection() as HttpURLConnection
        try { con.setRequestProperty("User-Agent", Fuentes.AGENTE); con.connectTimeout = 10000; con.readTimeout = 15000; check(con.responseCode == 200) { con.responseCode }; return con.inputStream.use { it.reader().readText() } } finally { con.disconnect() }
    }

    /** La fuente ordena los días con la hora de Nueva York. */
    fun dia(d: LocalDate): List<EnVivo> = LectorVivo.lista(pedir("scoreboard?dates=${d.format(DateTimeFormatter.BASIC_ISO_DATE)}&limit=500"))
    fun hoy(): LocalDate = LocalDate.now(NUEVA_YORK)

    fun anotar(c: Context, l: List<EnVivo>) {
        val q = equivalencias(c).equipos
        ahora.value = ahora.value + l.mapNotNull { x -> val a = q[x.local.id]; val b = q[x.visita.id]; if (a == null || b == null) null else "$a>$b" to x }
    }

    suspend fun refrescar(c: Context) = withContext(Dispatchers.IO) { runCatching { anotar(c, dia(hoy())) }.isSuccess }

    fun puedeAvisar(c: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Busca los partidos de hoy y mañana que hay que seguir y pone el despertador para el primero. */
    suspend fun planear(app: App) = withContext(Dispatchers.IO) {
        val g = app.repo.gustos
        if (!g.avisos.value || g.clases.value and EN_VIVO == 0 || !puedeAvisar(app)) { memoria(app).edit { remove("plan") }; despertar(app); return@withContext }
        val eq = equivalencias(app); val q = eq.equipos; val fav = g.favoritos.value; val campanas = g.campanas.value
        val dias = listOf(hoy(), hoy().plusDays(1)).map { d -> runCatching { dia(d) }.getOrNull() }
        if (dias.all { it == null }) { despertar(app); return@withContext } // sin internet: sirve el plan anterior
        val limite = System.currentTimeMillis() / 1000 - 4 * 3600
        val l = dias.filterNotNull().flatten().filter { x ->
            val a = q[x.local.id]; val b = q[x.visita.id]
            x.estado != "post" && x.inicio > limite && (a in fav || b in fav || (a != null && b != null && campanas.any { deCampana(it, a, b, x.inicio) }))
        }.map { x -> Seguido(x.id, x.inicio, eq.nombre(x.local), eq.nombre(x.visita)) }
        val viejo = plan(app).filter { v -> dias.any { it == null } && v.inicio > limite && l.none { it.id == v.id } }
        memoria(app).edit {
            putString("plan", Seguido.aTexto(l + viejo))
            val vigentes = (l + viejo).map { "m" + it.id }.toSet()
            for (k in memoria(app).all.keys) if (k.startsWith("m") && k !in vigentes) remove(k)
        }
        g.limpiarCampanas(); despertar(app)
    }

    const val EN_VIVO = 15
    fun campana(local: String, visita: String, dia: Int) = "$local>$visita>$dia"
    private fun deCampana(k: String, a: String, b: String, inicio: Long) = k.startsWith("$a>$b>") && kotlin.math.abs(k.substringAfterLast('>').toLong() - inicio / 86400) <= 1

    /** Pone una alarma exacta para el próximo partido. Al sonar, Android permite iniciar el seguimiento aunque la app esté cerrada. */
    @SuppressLint("MissingPermission", "ScheduleExactAlarm")
    fun despertar(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(c, 1, Intent(c, Despertador::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val proximo = if ((c.applicationContext as App).repo.gustos.avisos.value) pendientes(c).minOfOrNull { it.inicio } else null
        if (proximo == null) { am.cancel(pi); return }
        val t = maxOf(System.currentTimeMillis() + 1500, proximo * 1000 - 60_000)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
    }

    /** Partidos del plan que no han terminado. */
    fun pendientes(c: Context): List<Seguido> {
        val limite = System.currentTimeMillis() / 1000 - 4 * 3600; val m = memoria(c)
        return plan(c).filter { it.inicio > limite && Memoria.de(m.getString("m" + it.id, null))?.estado != "post" }
    }
}

/** Suena un minuto antes de cada partido seguido, y al encender o actualizar el teléfono vuelve a poner la alarma. */
class Despertador : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != null) { Vivos.despertar(c); return }
        runCatching { ContextCompat.startForegroundService(c, Intent(c, Seguimiento::class.java)) }
    }
}

/** Vive solo mientras se juega algún partido seguido. Consulta cada 20 segundos con wifi y cada 40 con datos. */
class Seguimiento : Service() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trabajo: Job? = null
    private var candado: PowerManager.WakeLock? = null
    private val gustos get() = (application as App).repo.gustos

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val tipo = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        val bien = runCatching { ServiceCompat.startForeground(this, FIJA, fija(emptyList()), tipo) }.isSuccess
        if (!bien) { stopSelf(); return START_NOT_STICKY }
        if (trabajo?.isActive != true) trabajo = ambito.launch { try { seguir() } finally { withContext(NonCancellable) { Vivos.despertar(this@Seguimiento) }; soltar(); stopSelf() } }
        return START_STICKY
    }

    override fun onDestroy() { ambito.cancel(); soltar(); super.onDestroy() }
    private fun soltar() { candado?.let { if (it.isHeld) it.release() }; candado = null }

    private suspend fun seguir() {
        val m = Vivos.memoria(this)
        while (currentCoroutineContext().isActive) {
            val t = System.currentTimeMillis() / 1000; val quedan = Vivos.pendientes(this).sortedBy { it.inicio }
            // si falta rato para el siguiente, se apaga y deja la alarma puesta
            val l = quedan.filter { it.inicio - t < 300 }
            if (l.isEmpty() || !gustos.avisos.value) return
            // el procesador no se puede dormir entre consultas; el límite evita que se quede así por error
            if (candado == null) candado = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fuchibol:partido").apply { setReferenceCounted(false) }
            candado?.acquire(5 * 60_000L)
            val vistos = consultar(l)
            for ((s, x) in vistos) {
                val (nueva, avisos) = comparar(Memoria.de(m.getString("m" + s.id, null)), x, s.local, s.visita)
                m.edit { putString("m" + s.id, nueva.texto()) }
                for (a in avisos) if (gustos.clases.value and a.clase.bit != 0) avisar(s, a)
            }
            Vivos.anotar(this, vistos.map { it.second })
            NotificationManagerCompat.from(this).let { if (Vivos.puedeAvisar(this)) @SuppressLint("MissingPermission") it.notify(FIJA, fija(vistos)) }
            if (Vivos.pendientes(this).none { it.inicio - t < 300 }) return
            val jugando = vistos.any { it.second.estado == "in" && it.second.detalle != "STATUS_HALFTIME" }
            delay(if (!jugando && vistos.isNotEmpty()) 60_000L else if (getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) 40_000L else 20_000L)
        }
    }

    /** El detalle trae los penaltis pitados; si falla o hay muchos partidos a la vez, la lista del día basta para goles y rojas. */
    private suspend fun consultar(l: List<Seguido>): List<Pair<Seguido, EnVivo>> = coroutineScope {
        val conDetalle = l.take(6).map { s -> async { runCatching { s to LectorVivo.detalle(Vivos.pedir("summary?event=${s.id}")) }.getOrNull() } }.awaitAll().filterNotNull()
        val faltan = l.filter { s -> conDetalle.none { it.first === s } }
        if (faltan.isEmpty()) return@coroutineScope conDetalle
        val dias = faltan.map { Instant.ofEpochSecond(it.inicio).atZone(ZoneId.of("America/New_York")).toLocalDate() }.toSet()
        val lista = dias.flatMap { d -> runCatching { Vivos.dia(d) }.getOrDefault(emptyList()) }.associateBy { it.id }
        conDetalle + faltan.mapNotNull { s -> lista[s.id]?.let { s to it } }
    }

    private fun abrir() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    private fun fija(l: List<Pair<Seguido, EnVivo>>): Notification {
        val lineas = l.map { (s, x) -> if (x.estado == "pre") "${s.local} - ${s.visita}, por empezar" else "${s.local} ${x.local.goles} - ${x.visita.goles} ${s.visita} · ${x.minuto}" }
        return NotificationCompat.Builder(this, App.CANAL_SEGUIMIENTO).setSmallIcon(R.drawable.ic_banderin).setColor(VERDE).setOngoing(true).setSilent(true).setShowWhen(false)
            .setContentTitle(lineas.firstOrNull() ?: "Siguiendo tus partidos").setContentText(lineas.drop(1).firstOrNull()?.let { if (lineas.size > 2) "$it y ${lineas.size - 2} más" else it })
            .setStyle(if (lineas.size > 1) NotificationCompat.InboxStyle().also { for (t in lineas.drop(1).take(6)) it.addLine(t) } else null)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).setContentIntent(abrir()).build()
    }

    @SuppressLint("MissingPermission")
    private fun avisar(s: Seguido, a: Aviso) {
        if (!Vivos.puedeAvisar(this)) return
        val nm = getSystemService(NotificationManager::class.java); val marca = "${s.id}/${a.clave}"
        // una corrección no debe revivir un aviso que la persona ya quitó
        if (!a.nuevo && nm.activeNotifications.none { it.tag == marca }) return
        NotificationManagerCompat.from(this).notify(marca, 7, NotificationCompat.Builder(this, App.CANAL_GOLES).setSmallIcon(R.drawable.ic_banderin).setColor(VERDE)
            .setContentTitle(a.titulo).setContentText(a.texto.replace("\n", " · ")).setStyle(NotificationCompat.BigTextStyle().bigText(a.texto))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_EVENT).setOnlyAlertOnce(true).setAutoCancel(true).setContentIntent(abrir()).build())
    }

    private companion object { const val FIJA = 1; const val VERDE = 0xFF0C6B3B.toInt() }
}
