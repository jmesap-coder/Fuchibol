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
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.fuchibol.app.*
import com.fuchibol.app.R
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Fuentes
import com.fuchibol.app.datos.Partido
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import java.io.File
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
    private val rutas = o.getValue("ligas").jsonObject.values.associate { it.jsonArray[1].jsonPrimitive.content to it.jsonArray[0].jsonPrimitive.content }
    /** Nombre de una liga en la fuente, para pedir solo sus partidos. */
    fun ruta(div: String) = rutas[div]
    /** Ids en la fuente de las ligas de la app. */
    val ligas = o.getValue("ligas").jsonObject.keys
    val divisiones = o.getValue("ligas").jsonObject.values.map { it.jsonArray[1].jsonPrimitive.content }.toSet() + copas
}

/** Marcadores en vivo: qué se sigue, cuándo despertar y lo último que se supo. */
object Vivos {
    private const val API = "https://site.api.espn.com/apis/site/v2/sports/soccer"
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

    fun pedir(ruta: String, liga: String = "all"): String {
        val con = URL("$API/$liga/$ruta").openConnection() as HttpURLConnection
        // sin cerrar la conexión: así la siguiente consulta, unos segundos después, sale por la misma y gasta menos
        try { con.setRequestProperty("User-Agent", Fuentes.AGENTE); con.connectTimeout = 10000; con.readTimeout = 15000; check(con.responseCode == 200) { con.responseCode }; return con.inputStream.use { it.reader().readText() } } catch (e: Exception) { con.disconnect(); throw e }
    }

    /** La fuente ordena los días con la hora de Nueva York. */
    fun dia(d: LocalDate): List<EnVivo> = LectorVivo.lista(pedir("scoreboard?dates=${d.format(DateTimeFormatter.BASIC_ISO_DATE)}&limit=500"))
    fun hoy(): LocalDate = LocalDate.now(NUEVA_YORK)

    fun anotar(c: Context, l: List<EnVivo>) {
        val q = equivalencias(c).equipos
        ahora.value = ahora.value + l.mapNotNull { x -> val a = q[x.local.id]; val b = q[x.visita.id]; if (a == null || b == null) null else "$a>$b" to x }
        (c.applicationContext as App).repo.anotarFinales(l)
    }

    /** Relato y estadísticas de los partidos que se han abierto, por "local>visita>día". */
    val fichas = MutableStateFlow<Map<String, Ficha>>(emptyMap())
    fun hayFicha(c: Context, p: Partido) = p.copa != null || equivalencias(c).ruta(p.div) != null

    /** Trae la ficha de un partido. Las de partidos terminados quedan guardadas y no se vuelven a pedir. Falla si no hay red; devuelve null si la fuente no tiene el partido. */
    suspend fun ficha(c: Context, p: Partido): Ficha? = withContext(Dispatchers.IO) {
        val k = campana(p.local, p.visita, p.dia); val carpeta = File(c.cacheDir, "fichas2"); val archivo = File(carpeta, k.replace(Regex("[^\\p{L}0-9]"), "_") + ".json")
        fun poner(f: Ficha) = f.also { fichas.value = fichas.value + (k to it) }
        fichas.value[k]?.takeIf { archivo.exists() }?.let { return@withContext it }
        if (archivo.exists()) runCatching { LectorFicha.leer(archivo.readText()) }.onSuccess { return@withContext poner(it) }.onFailure { archivo.delete() }
        val id = p.copa?.id ?: ahora.value["${p.local}>${p.visita}"]?.takeIf { kotlin.math.abs(it.inicio / 86400 - p.dia) <= 1 }?.id ?: buscarId(c, p) ?: return@withContext null
        val texto = LectorFicha.recortar(pedir("summary?event=$id")); val f = LectorFicha.leer(texto)
        if (f.vivo.estado == "pre" && !f.hayOnces) f.cuotas?.let { Previas.anotar(c, k, it) }
        // los datos se corrigen durante unas horas después del final
        if (f.vivo.terminado && System.currentTimeMillis() / 1000 - f.vivo.inicio > 8 * 3600) runCatching {
            carpeta.mkdirs(); carpeta.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(80).forEach { it.delete() }
            File(carpeta, archivo.name + ".tmp").let { it.writeText(texto); it.renameTo(archivo) }
        }
        poner(f)
    }

    private fun buscarId(c: Context, p: Partido): String? {
        val q = equivalencias(c); val liga = q.ruta(p.div) ?: return null; val d = LocalDate.ofEpochDay(p.dia.toLong())
        val dias = listOfNotNull(p.inicio?.let { Instant.ofEpochSecond(it).atZone(NUEVA_YORK).toLocalDate() }, d, d.minusDays(1), d.plusDays(1)).distinct()
        for (x in dias) LectorVivo.lista(pedir("scoreboard?dates=${x.format(DateTimeFormatter.BASIC_ISO_DATE)}&limit=100", liga)).firstOrNull { q.equipos[it.local.id] == p.local && q.equipos[it.visita.id] == p.visita }?.let { return it.id }
        return null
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
        val l = dias.filterNotNull().flatten().distinctBy { it.id }.filter { x ->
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

/**
 * Vive solo mientras se juega algún partido seguido. Consulta una versión liviana de cada partido cada 5 segundos con wifi y cada 8 con datos.
 * El detalle, que pesa quince veces más, se pide cada 20 o 40 segundos (trae los penaltis) y apenas cambia algo.
 */
class Seguimiento : Service() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trabajo: Job? = null
    private var candado: PowerManager.WakeLock? = null
    /** El partido cuyo marcador ocupa el aviso fijo que Android exige mientras se consulta. */
    private var titular: String? = null
    private val marcadores = HashSet<String>()
    private val firmas = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val gustos get() = (application as App).repo.gustos

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val tipo = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        val bien = runCatching { ServiceCompat.startForeground(this, FIJA, espera(), tipo) }.isSuccess
        firmas.clear() // el aviso fijo se acaba de reemplazar: hay que volver a poner el marcador
        if (!bien) { stopSelf(); return START_NOT_STICKY }
        if (trabajo?.isActive != true) trabajo = ambito.launch { try { seguir() } finally { withContext(NonCancellable) { Vivos.despertar(this@Seguimiento) }; titular = null; quitarMarcadores(emptySet()); soltar(); stopSelf() } }
        return START_STICKY
    }

    override fun onDestroy() { ambito.cancel(); titular = null; quitarMarcadores(emptySet()); soltar(); super.onDestroy() }
    private fun soltar() { candado?.let { if (it.isHeld) it.release() }; candado = null }

    private suspend fun seguir() {
        while (currentCoroutineContext().isActive) {
            val t = System.currentTimeMillis() / 1000; val quedan = Vivos.pendientes(this).sortedBy { it.inicio }
            // si falta rato para el siguiente, se apaga y deja la alarma puesta
            val l = quedan.filter { it.inicio - t < 300 }
            if (l.isEmpty() || !gustos.avisos.value) return
            // el procesador no se puede dormir entre consultas; el límite evita que se quede así por error
            if (candado == null) candado = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fuchibol:partido").apply { setReferenceCounted(false) }
            candado?.acquire(5 * 60_000L)
            val inicio = SystemClock.elapsedRealtime(); val medido = getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
            // primero lo liviano: si hay gol, el aviso sale sin esperar el detalle
            val vistos = LinkedHashMap<String, Pair<Seguido, EnVivo>>()
            val ligeras = traer(l) { LectorVivo.uno(Vivos.pedir("scoreboard/${it.id}")) }
            for ((s, x) in ligeras) vistos[s.id] = s to fundir(x, detalles[s.id])
            // un partido que se empieza a seguir ya en juego espera su primer detalle: lo anterior no es noticia
            contar(l, vistos.values.filter { (s, x) -> x.estado == "pre" || s.id in pedidos })
            val espera = if (medido) 40_000L else 20_000L
            val tocan = l.filter { s ->
                val x = ligeras.firstOrNull { it.first === s }?.second; val d = detalles[s.id]; val hace = inicio - (pedidos[s.id] ?: -espera)
                hace >= espera - 1000 || (x != null && d != null && hace >= 4000 && (x.local.goles != d.local.goles || x.visita.goles != d.visita.goles || x.estado != d.estado))
            }.take(6)
            if (tocan.isNotEmpty()) {
                for (s in tocan) pedidos[s.id] = inicio
                val nuevos = traer(tocan) { LectorVivo.detalle(Vivos.pedir("summary?event=${it.id}")) }
                for ((s, d) in nuevos) { detalles[s.id] = d; vistos[s.id] = s to (ligeras.firstOrNull { it.first === s }?.let { fundir(it.second, d) } ?: d) }
                if (nuevos.isNotEmpty()) contar(l, vistos.values.toList())
            }
            if (Vivos.pendientes(this).none { it.inicio - t < 300 }) return
            val jugando = vistos.isEmpty() || vistos.values.any { it.second.estado == "in" && it.second.detalle != "STATUS_HALFTIME" }
            val ritmo = if (vistos.isEmpty()) 20_000L else if (!jugando) 30_000L else maxOf(if (medido) 8_000L else 5_000L, l.size * 500L)
            delay((ritmo - (SystemClock.elapsedRealtime() - inicio)).coerceAtLeast(1000))
        }
    }

    private val detalles = HashMap<String, EnVivo>()
    private val pedidos = HashMap<String, Long>()

    /** Compara con lo ya contado, avisa lo nuevo y actualiza los marcadores. */
    private fun contar(l: List<Seguido>, vistos: List<Pair<Seguido, EnVivo>>) {
        if (vistos.isEmpty()) return
        val m = Vivos.memoria(this)
        for ((s, x) in vistos) {
            val antes = m.getString("m" + s.id, null); val (nueva, avisos) = comparar(Memoria.de(antes), x, s.local, s.visita)
            nueva.texto().let { if (it != antes) m.edit { putString("m" + s.id, it) } }
            val utiles = avisos.filter { gustos.clases.value and it.clase.bit != 0 }
            if (utiles.isNotEmpty()) { cabeza(s, x); for (a in utiles) avisar(s, x, a) }
        }
        Vivos.anotar(this, vistos.map { it.second })
        mostrarMarcadores(l, vistos)
    }

    private suspend fun traer(l: List<Seguido>, leer: (Seguido) -> EnVivo) = coroutineScope { l.map { s -> async { runCatching { s to leer(s) }.getOrNull() } }.awaitAll().filterNotNull() }

    /** Al tocar un aviso se abre ese partido. */
    private fun abrir(x: EnVivo?): PendingIntent {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val q = Vivos.equivalencias(this).equipos; val a = x?.let { q[it.local.id] }; val b = x?.let { q[it.visita.id] }
        if (a != null && b != null) i.putExtra(MainActivity.PARTIDO, Vivos.campana(a, b, (x.inicio / 86400).toInt()))
        return PendingIntent.getActivity(this, x?.id?.hashCode() ?: 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun base(canal: String, x: EnVivo?) = NotificationCompat.Builder(this, canal).setSmallIcon(R.drawable.ic_banderin).setColor(VERDE).setContentIntent(abrir(x))
    private fun espera() = base(App.CANAL_SEGUIMIENTO, null).setOngoing(true).setSilent(true).setShowWhen(false).setContentTitle("Siguiendo tus partidos").setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build()

    /** Cada partido tiene su propio bloque: el marcador, que se va actualizando, y debajo los avisos de ese partido. */
    private fun grupo(id: String) = "partido-$id"

    private fun marcador(s: Seguido, x: EnVivo): Notification {
        val t = if (x.estado == "pre") "${s.local} - ${s.visita}" else "${s.local} ${x.local.goles} - ${x.visita.goles} ${s.visita}"; val m = if (x.estado == "pre") "Por empezar" else x.minuto
        val l = relato(s, x)
        return base(App.CANAL_SEGUIMIENTO, x).setGroup(grupo(s.id)).setSortKey("0").setOngoing(true).setSilent(true).setShowWhen(false).setContentTitle(t).setContentText(m)
            .setStyle(if (l.isEmpty()) null else NotificationCompat.BigTextStyle().bigText((listOf(m) + l).joinToString("\n")))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build()
    }

    /** Goles y rojas del partido hasta ahora, una línea por equipo. */
    private fun relato(s: Seguido, x: EnVivo) = listOf(s.local, s.visita).mapIndexedNotNull { lado, n ->
        val l = x.sucesos.filter { it.lado == lado }.mapNotNull { e ->
            when (e.tipo) { Tipo.GOL -> ""; Tipo.GOL_PENAL -> " (penalti)"; Tipo.AUTOGOL -> " (en contra)"; Tipo.ROJA -> " (roja)"; else -> null }?.let { "${e.jugador} ${e.minuto}$it".trim() }
        }
        if (l.isEmpty()) null else "$n: ${l.joinToString(", ")}"
    }

    /** Un marcador por partido. El primero va en el aviso fijo del servicio; al terminar, el siguiente toma su lugar. */
    @SuppressLint("MissingPermission")
    private fun mostrarMarcadores(l: List<Seguido>, vistos: List<Pair<Seguido, EnVivo>>) {
        if (!Vivos.puedeAvisar(this)) return
        val nm = NotificationManagerCompat.from(this); val siguen = l.filter { s -> vistos.none { it.first.id == s.id && it.second.estado == "post" } }
        if (siguen.none { it.id == titular }) titular = siguen.firstOrNull { s -> vistos.any { it.first.id == s.id } }?.id
        quitarMarcadores(siguen.map { it.id }.toSet() - setOfNotNull(titular))
        limpiarCabezas(siguen.map { it.id }.toSet())
        for ((s, x) in vistos) if (siguen.any { it.id == s.id }) {
            // a este ritmo casi nada cambia entre consultas: solo se toca la notificación cuando hay algo distinto
            val firma = listOf(s.id == titular, x.local.goles, x.visita.goles, x.minuto, x.estado, relato(s, x)).toString()
            if (firmas.put(s.id, firma) == firma) continue
            cabeza(s, x)
            if (s.id == titular) nm.notify(FIJA, marcador(s, x)) else { nm.notify(s.id, MARCADOR, marcador(s, x)); marcadores += s.id }
        }
    }

    private fun quitarMarcadores(quedan: Set<String>) {
        val nm = NotificationManagerCompat.from(this)
        for (id in marcadores.toList()) if (id !in quedan) { nm.cancel(id, MARCADOR); marcadores -= id }
        if (quedan.isEmpty() && titular == null) limpiarCabezas(emptySet())
    }

    /** Un bloque sin marcador ni avisos ya no dice nada. */
    private fun limpiarCabezas(siguen: Set<String>) {
        val nm = getSystemService(NotificationManager::class.java); val vistas = nm.activeNotifications
        for (n in vistas) if (n.id == CABEZA && n.tag !in siguen && vistas.none { it.id == 7 && it.tag.orEmpty().startsWith("${n.tag}/") }) nm.cancel(n.tag, CABEZA)
    }

    /** El título del bloque. No suena: suenan los avisos que lleva adentro. */
    @SuppressLint("MissingPermission")
    private fun cabeza(s: Seguido, x: EnVivo) {
        if (!Vivos.puedeAvisar(this)) return
        val t = if (x.estado == "pre") "${s.local} - ${s.visita}" else "${s.local} ${x.local.goles} - ${x.visita.goles} ${s.visita}"
        NotificationManagerCompat.from(this).notify(s.id, CABEZA, base(App.CANAL_SEGUIMIENTO, x).setGroup(grupo(s.id)).setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSilent(true).setAutoCancel(true).setSubText("${s.local} - ${s.visita}").setContentTitle(t).setContentText(if (x.estado == "pre") "Por empezar" else x.minuto).build())
    }

    @SuppressLint("MissingPermission")
    private fun avisar(s: Seguido, x: EnVivo, a: Aviso) {
        if (!Vivos.puedeAvisar(this)) return
        val nm = getSystemService(NotificationManager::class.java); val marca = "${s.id}/${a.clave}"
        // una corrección no debe revivir un aviso que la persona ya quitó
        if (!a.nuevo && nm.activeNotifications.none { it.tag == marca }) return
        NotificationManagerCompat.from(this).notify(marca, 7, base(App.CANAL_GOLES, x).setGroup(grupo(s.id)).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).setSortKey("1")
            .setContentTitle(a.titulo).setContentText(a.texto.replace("\n", " · ")).setStyle(NotificationCompat.BigTextStyle().bigText(a.texto))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_EVENT).setOnlyAlertOnce(true).setAutoCancel(true).build())
    }

    private companion object { const val FIJA = 1; const val MARCADOR = 2; const val CABEZA = 3; const val VERDE = 0xFF2F7D57.toInt() }
}
