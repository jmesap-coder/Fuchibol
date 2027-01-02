package com.fuchibol.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.fuchibol.app.datos.Fuentes
import com.fuchibol.app.datos.normal
import com.fuchibol.app.vivo.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Noticias de lesiones por fuera de los partidos (entrenamientos, partes médicos), solo de los equipos que se siguen. */
object AvisoLesiones {
    const val CANAL = "lesiones"
    const val ETIQUETA = "lesion"
    const val CLASE = 32
    private const val GOOGLE = "google"
    /** De dónde salen las noticias además de ESPN. Las pruebas ponen su propio servidor. */
    @Volatile internal var google = "https://news.google.com/rss/search"
    private val turno = Mutex()
    private fun guardado(c: Context) = c.getSharedPreferences("lesiones", Context.MODE_PRIVATE)
    private fun leer(c: Context) = MemoriaLesiones.de(guardado(c).getString("memoria", null))
    private fun guardar(c: Context, m: MemoriaLesiones) = guardado(c).edit { putString("memoria", m.texto()) }

    /** Recuerda que esta lesión ya se avisó en el partido. */
    suspend fun anotarPartido(c: Context, jugador: String) = turno.withLock { val m = leer(c); m.partidos[normal(jugador)] = System.currentTimeMillis() / 1000; guardar(c, m) }

    /** Revisa los equipos a los que ya les toca y avisa lo nuevo. Devuelve si al menos una fuente respondió, o si no había nada que pedir. */
    suspend fun revisar(app: App): Boolean = withContext(Dispatchers.IO) {
        turno.withLock {
            val g = app.repo.gustos; val fav = g.favoritos.value
            if (!g.avisos.value || g.clases.value and CLASE == 0 || fav.isEmpty() || !Vivos.puedeAvisar(app)) return@withLock true
            val m = leer(app); val eq = Vivos.equivalencias(app); m.limpiar(fav, ahora()); var pedidas = 0; var bien = 0
            fun toca(clave: String, fuente: String, cada: Long) = ahora() - (m.consultas["$clave>$fuente"] ?: 0) >= cada
            suspend fun pedir(f: () -> List<Titular>): List<Titular>? { pedidas++; return runCatching(f).getOrNull()?.also { bien++ } }
            try {
                val equipos = fav.filter { it in eq.ids }
                for (k in equipos) if (toca(k, LectorLesiones.ESPN, 20 * 60) && conPlantel(m, eq, k)) {
                    val estreno = "$k>${LectorLesiones.ESPN}" !in m.consultas
                    val l = pedir { LectorLesiones.espn(Vivos.pedir("news?team=${eq.ids[k]}&limit=${if (estreno) 50 else 15}&lang=es&region=co")) } ?: continue
                    contar(app, eq.nombre(k), m.nuevas(k, LectorLesiones.ESPN, l, eq.nombre(k), ahora()))
                }
                // Google corta a quien pregunta mucho: una vez por hora y equipo, de a pocos, y si se queja se le deja descansar
                if (ahora() >= m.pausa) for (k in equipos.filter { toca(it, GOOGLE, 55 * 60) && m.planteles[it]?.second?.isNotEmpty() == true }.sortedBy { m.consultas["$it>$GOOGLE"] ?: 0 }.take(12)) {
                    val l = pedir { LectorLesiones.google(noticias(buscado(eq, k), "$k>$GOOGLE" !in m.consultas)) }
                    if (l == null) { m.pausa = ahora() + 2 * 3600; break }
                    contar(app, eq.nombre(k), m.nuevas(k, GOOGLE, l, eq.nombre(k), ahora())); delay(1500)
                }
            } finally { guardar(app, m) }
            pedidas == 0 || bien > 0
        }
    }

    private fun ahora() = System.currentTimeMillis() / 1000
    private fun buscado(eq: Equivalencias, k: String) = if ('|' in k) eq.nombre(k) else "Selección ${eq.nombre(k)}"

    /** El plantel dice qué nombres buscar. Se renueva cada tres días; si no llega el nuevo, sirve el anterior. */
    private fun conPlantel(m: MemoriaLesiones, eq: Equivalencias, k: String): Boolean {
        val p = m.planteles[k]; if (p != null && ahora() - p.first < (if (p.second.isEmpty()) 1 else 3) * 86400L) return p.second.isNotEmpty()
        var respondio = false
        for (r in eq.rutasDe(k)) { val l = runCatching { LectorLesiones.plantel(Vivos.pedir("teams/${eq.ids[k]}/roster", r)) }.getOrNull() ?: continue; respondio = true; if (l.isNotEmpty()) { m.planteles[k] = ahora() to l; return true } }
        // un equipo sin plantel en la fuente se vuelve a mirar al otro día
        if (respondio && p?.second.isNullOrEmpty()) m.planteles[k] = ahora() to emptyList()
        return p?.second?.isNotEmpty() == true
    }

    private fun noticias(equipo: String, estreno: Boolean): String {
        val q = "\"$equipo\" (lesión OR lesionado OR lesiona OR lesionó OR fractura OR desgarro OR esguince) when:${if (estreno) "21d" else "2d"}"
        val con = URL("$google?q=${URLEncoder.encode(q, "UTF-8")}&hl=es-419&gl=CO&ceid=CO:es-419").openConnection() as HttpURLConnection
        try { con.setRequestProperty("User-Agent", Fuentes.AGENTE); con.connectTimeout = 10000; con.readTimeout = 20000; check(con.responseCode == 200) { con.responseCode }; return con.inputStream.use { it.reader().readText() } } finally { con.disconnect() }
    }

    @SuppressLint("MissingPermission")
    private fun contar(c: Context, equipo: String, l: List<Lesion>) {
        for (x in l) runCatching {
            val t = x.mejor; val abrir = PendingIntent.getActivity(c, x.jugador.hashCode(), Intent(Intent.ACTION_VIEW, Uri.parse(t.enlace)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            NotificationManagerCompat.from(c).notify("$ETIQUETA/${x.jugador}", 8, NotificationCompat.Builder(c, CANAL).setSmallIcon(R.drawable.ic_banderin).setColor(0xFFD5320F.toInt())
                .setContentTitle("Lesión en $equipo: ${x.jugador}").setContentText(t.texto).setStyle(NotificationCompat.BigTextStyle().bigText("${t.texto}\n${t.medio}"))
                .setWhen(t.cuando * 1000).setShowWhen(true).setContentIntent(abrir).setAutoCancel(true).build())
        }
    }
}

/** Corre cada media hora con internet, aunque la app esté cerrada. */
class RevisorLesiones(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { runCatching { AvisoLesiones.revisar(applicationContext as App) }; return Result.success() }
}
