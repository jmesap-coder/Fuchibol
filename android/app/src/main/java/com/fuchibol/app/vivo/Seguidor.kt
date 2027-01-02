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
import com.fuchibol.app.datos.Control
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Fuentes
import com.fuchibol.app.datos.Partido
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /** Clave de la app -> id en la fuente. */
    val ids by lazy { equipos.entries.associate { it.value to it.key } }
    /** Ligas donde buscar el plantel de un equipo: las de su país, o las de selecciones. */
    fun rutasDe(clave: String) = if ('|' in clave) rutas.values.filter { it.startsWith(clave.substringBefore('|').lowercase() + ".") } else listOf("fifa.friendly", "fifa.world")
    fun nombre(clave: String) = nombres[clave] ?: clave.substringAfter('|')
    /** Ids en la fuente de las ligas de la app. */
    val ligas = o.getValue("ligas").jsonObject.keys
    val divisiones = o.getValue("ligas").jsonObject.values.map { it.jsonArray[1].jsonPrimitive.content }.toSet() + copas
}

/** Marcadores en vivo: qué se sigue, cuándo despertar y lo último que se supo. */
object Vivos {
    /** La fuente en vivo. Las pruebas ponen una que no responde, para que los partidos de verdad no se mezclen con los suyos. */
    @Volatile internal var fuente = "https://site.api.espn.com/apis/site/v2/sports/soccer"
    private val NUEVA_YORK = ZoneId.of("America/New_York")

    /** Lo último de cada partido del día, por "local>visita" con las claves de la app. */
    val ahora = MutableStateFlow<Map<String, EnVivo>>(emptyMap())
    @Volatile private var eq: Pair<Int, Equivalencias>? = null
    fun equivalencias(c: Context): Equivalencias {
        val p = (c.applicationContext as App).repo.paquete.value; eq?.let { if (it.first == p.version) return it.second }
        return Equivalencias(p.leer("espn.json"), Estado.equivalencias(p::leer), (Fuentes.COPAS + Fuentes.NACIONALES + Fuentes.SUPERCOPAS).map { it.second }.toSet()).also { eq = p.version to it }
    }
    fun memoria(c: Context): SharedPreferences = c.getSharedPreferences("vivo", Context.MODE_PRIVATE)
    fun plan(c: Context) = Seguido.deTexto(memoria(c).getString("plan", null))

    fun pedir(ruta: String, liga: String = "all", conexion: Int = 10000, lectura: Int = 15000): String {
        val con = URL("$fuente/$liga/$ruta").openConnection() as HttpURLConnection
        // sin cerrar la conexión: así la siguiente consulta, unos segundos después, sale por la misma y gasta menos
        try { con.setRequestProperty("User-Agent", Fuentes.AGENTE); con.connectTimeout = conexion; con.readTimeout = lectura; check(con.responseCode == 200) { con.responseCode }; return con.inputStream.use { it.reader().readText() } } catch (e: Exception) { con.disconnect(); throw e }
    }

    /** La fuente ordena los días con la hora de Nueva York. */
    fun dia(d: LocalDate): List<EnVivo> {
        val o = Json.parseToJsonElement(pedir("scoreboard?dates=${d.format(DateTimeFormatter.BASIC_ISO_DATE)}&limit=500")).jsonObject
        // si la fuente cambia de formato, es un fallo y no un día sin partidos: así no se borra lo que ya estaba por seguir
        check(Control.marcadores(o)) { "marcadores ilegibles" }
        return LectorVivo.lista(o)
    }
    fun hoy(): LocalDate = LocalDate.now(NUEVA_YORK)

    fun anotar(c: Context, l: List<EnVivo>) {
        val q = equivalencias(c).equipos
        val nuevos = l.mapNotNull { x -> val a = q[x.local.id]; val b = q[x.visita.id]; if (a == null || b == null) null else "$a>$b" to x }
        ahora.update { it + nuevos }
        (c.applicationContext as App).repo.anotarFinales(l)
    }

    /** Relato y estadísticas de los partidos que se han abierto, por "local>visita>día". */
    val fichas = MutableStateFlow<Map<String, Ficha>>(emptyMap())
    fun hayFicha(c: Context, p: Partido) = p.copa != null || deSelecciones(p) || equivalencias(c).ruta(p.div) != null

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

    private fun deSelecciones(p: Partido) = '|' !in p.local

    private fun buscarId(c: Context, p: Partido): String? {
        val d = LocalDate.ofEpochDay(p.dia.toLong())
        if (deSelecciones(p)) return listOf(d, d.minusDays(1), d.plusDays(1)).firstNotNullOfOrNull { x -> dia(x).firstOrNull { mismaSeleccion(p.local, it.local.nombre) && mismaSeleccion(p.visita, it.visita.nombre) }?.id }
        val q = equivalencias(c); val liga = q.ruta(p.div) ?: return null
        val dias = listOfNotNull(p.inicio?.let { Instant.ofEpochSecond(it).atZone(NUEVA_YORK).toLocalDate() }, d, d.minusDays(1), d.plusDays(1)).distinct()
        for (x in dias) LectorVivo.lista(pedir("scoreboard?dates=${x.format(DateTimeFormatter.BASIC_ISO_DATE)}&limit=100", liga)).firstOrNull { q.equipos[it.local.id] == p.local && q.equipos[it.visita.id] == p.visita }?.let { return it.id }
        return null
    }

    /** Nombres de selecciones que la fuente escribe de otra forma. */
    private val OTROS = mapOf("Turkey" to "Türkiye", "DR Congo" to "Congo DR", "Kyrgyzstan" to "Kyrgyz Republic", "Brunei" to "Brunei Darussalam", "Taiwan" to "Chinese Taipei", "Czech Republic" to "Czechia")
    private fun llano(s: String) = com.fuchibol.app.datos.normal(s).replace("saint ", "st ").replace("st. ", "st ").replace(" and ", " ").filter { it.isLetter() }
    internal fun mismaSeleccion(app: String, fuente: String) = llano(app) == llano(fuente) || OTROS[app]?.let { llano(it) == llano(fuente) } == true

    suspend fun refrescar(c: Context) = withContext(Dispatchers.IO) { runCatching {
        val l = dia(hoy()); anotar(c, l)
        // un partido que pasa de la medianoche de la fuente queda en la lista del día anterior
        val ids = l.map { it.id }.toSet(); if (ahora.value.values.any { it.estado == "in" && it.id !in ids }) anotar(c, dia(hoy().minusDays(1)))
    }.isSuccess }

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

    const val EN_VIVO = 47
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
 * Vive solo mientras se juega algún partido seguido. Consulta una versión liviana de cada partido cada 5 segundos con wifi y cada 8 con datos,
 * cada uno por su lado.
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

    /** Lo último que se contó de cada partido, en el orden en que empezaron. Solo se toca con [turno]. */
    private val vistos = LinkedHashMap<String, Pair<Seguido, EnVivo>>()
    private val turno = Mutex()

    /** Mantiene un [Vigia] por partido: uno que no responde no demora los avisos de los demás. */
    private suspend fun seguir() = coroutineScope {
        val red = getSystemService(ConnectivityManager::class.java); val trabajos = java.util.concurrent.ConcurrentHashMap<String, Job>()
        val vigia = Vigia(
            ligera = { withContext(Dispatchers.IO) { LectorVivo.uno(Vivos.pedir("scoreboard/${it.id}", conexion = 5000, lectura = 5000)) } },
            completa = { withContext(Dispatchers.IO) { LectorVivo.detalle(Vivos.pedir("summary?event=${it.id}", conexion = 8000, lectura = 12000)) } },
            medido = { red.isActiveNetworkMetered }, cuantos = { trabajos.size }, reloj = SystemClock::elapsedRealtime, contar = ::contar)
        turno.withLock { vistos.clear() }
        while (isActive) {
            trabajos.values.removeAll { !it.isActive }
            val t = System.currentTimeMillis() / 1000; val plan = Vivos.plan(this@Seguimiento).filter { it.inicio > t - 4 * 3600 }.map { it.id }.toSet()
            // si falta rato para el siguiente, se apaga y deja la alarma puesta
            val l = Vivos.pendientes(this@Seguimiento).sortedBy { it.inicio }.filter { it.inicio - t < 300 }
            if (!gustos.avisos.value || (l.isEmpty() && trabajos.isEmpty())) break
            // el procesador no se puede dormir entre consultas; el límite evita que se quede así por error
            if (candado == null) candado = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fuchibol:partido").apply { setReferenceCounted(false) }
            candado?.acquire(5 * 60_000L)
            // la persona pudo quitar o agregar partidos mientras tanto
            for ((id, j) in trabajos) if (id !in plan) { j.cancel(); turno.withLock { vistos -= id } }
            for (s in l) if (!trabajos.containsKey(s.id)) trabajos[s.id] = launch(Dispatchers.Default.limitedParallelism(1)) { vigia.seguir(s) }
            delay(3000)
        }
        coroutineContext.cancelChildren()
    }

    /** Compara con lo ya contado, avisa lo nuevo y actualiza los marcadores. De a una lectura por vez, aunque lleguen varias juntas. */
    private suspend fun contar(s: Seguido, x: EnVivo): Boolean = turno.withLock {
        val m = Vivos.memoria(this); val antes = m.getString("m" + s.id, null); val (nueva, avisos) = comparar(Memoria.de(antes), x, s.local, s.visita)
        nueva.texto().let { if (it != antes) m.edit { putString("m" + s.id, it) } }
        // las lesiones solo interesan en los equipos que se siguen, no en los del rival
        val q = Vivos.equivalencias(this).equipos; val mios = listOf(x.local.id, x.visita.id).map { q[it] in gustos.favoritos.value }
        val utiles = avisos.filter { gustos.clases.value and it.clase.bit != 0 && (it.clase != Clase.LESION || mios.getOrElse(it.lado) { false }) }
        for (a in utiles) if (a.clase == Clase.LESION) ambito.launch { AvisoLesiones.anotarPartido(this@Seguimiento, a.jugador) } // aparte: no debe frenar los demás avisos
        if (utiles.isNotEmpty()) { cabeza(s, x); for (a in utiles) avisar(s, x, a) }
        Vivos.anotar(this, listOf(x)); vistos[s.id] = s to x
        val l = vistos.values.sortedBy { it.first.inicio }; mostrarMarcadores(l.map { it.first }, l)
        x.estado != "post"
    }

    /** Al tocar un aviso se abre ese partido. */
    private fun abrir(x: EnVivo?): PendingIntent {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val q = Vivos.equivalencias(this).equipos; val a = x?.let { q[it.local.id] }; val b = x?.let { q[it.visita.id] }
        if (a != null && b != null) i.putExtra(MainActivity.PARTIDO, Vivos.campana(a, b, (x.inicio / 86400).toInt()))
        return PendingIntent.getActivity(this, x?.id?.hashCode() ?: 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun base(canal: String, x: EnVivo?) = NotificationCompat.Builder(this, canal).setSmallIcon(R.drawable.ic_banderin).setColor(BERMELLON).setContentIntent(abrir(x))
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

    private companion object { const val FIJA = 1; const val MARCADOR = 2; const val CABEZA = 3; const val BERMELLON = 0xFFD5320F.toInt() }
}
