package com.fuchibol.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.vivo.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Lesiones por fuera de los partidos, con titulares reales del 31 de diciembre de 2026 al 2 de enero de 2027. */
class LesionesTest {
    private fun archivo(n: String) = javaClass.getResource("/lesiones/$n")!!.readText()
    private fun plantel(n: String) = LectorLesiones.plantel(archivo("$n.json"))
    private fun google(n: String, equipo: String) = LectorLesiones.buscar(LectorLesiones.google(archivo("$n.xml")), plantel(n), equipo).filter { it.segura }.map { it.jugador }.toSet()
    private fun uno(t: String, medio: String = "ESPN", n: String = "madrid", equipo: String = "Real Madrid") = LectorLesiones.buscar(listOf(Titular(t, medio, AHORA, "")), plantel(n), equipo).filter { it.segura }.map { it.jugador }

    @Test fun titularesReales() {
        assertEquals(setOf("Endrick", "Thibaut Courtois"), LectorLesiones.buscar(LectorLesiones.espn(archivo("madrid_espn.json")), plantel("madrid"), "Real Madrid").filter { it.segura }.map { it.jugador }.toSet())
        assertEquals(setOf("Thibaut Courtois", "Endrick", "Trent Alexander-Arnold"), google("madrid", "Real Madrid"))
        // Lamine Yamal volvía ese día y Cubarsí solo aparece nombrado: ninguno de los dos está lesionado
        assertEquals(setOf("Joan García", "Frenkie de Jong", "Rodri"), google("barcelona", "Barcelona"))
        // casi todos los titulares son de otros equipos, con tocayos como Diego y Didier Moreno
        assertEquals(emptySet<String>(), google("nacional", "Atlético Nacional"))
    }

    @Test fun aQuienLePaso() {
        assertEquals(listOf("Thibaut Courtois"), uno("Lunin será titular en el Real Madrid: Courtois se lesionó el tobillo"))
        assertEquals(listOf("Thibaut Courtois"), uno("Lunin será el portero del Real Madrid en enero por la lesión de Courtois, que estará fuera tres semanas"))
        assertEquals(setOf("Thibaut Courtois", "Endrick"), uno("Real Madrid confirma lesiones de Courtois y Endrick; el delantero será operado").toSet())
        assertEquals("regreso", emptyList<String>(), uno("Courtois vuelve a entrenar tras su lesión y estará fuera solo un partido"))
        assertEquals("no fue nada", emptyList<String>(), uno("El Real Madrid confirma que Courtois no sufre lesión"))
        assertEquals("otro con el mismo apellido", emptyList<String>(), uno("Sergio Courtois sufre una lesión de rodilla"))
        assertEquals("un solo medio con el puro apellido no basta", emptyList<String>(), uno("Courtois sufre una lesión en el tobillo", "Un blog"))
        assertEquals(listOf("Thibaut Courtois"), uno("Thibaut Courtois sufre una lesión y será baja en el Real Madrid", "Un blog"))
    }

    @Test fun unaVezPorLesion() {
        var m = MemoriaLesiones(); m.planteles["ESP|Real Madrid"] = AHORA to plantel("madrid")
        fun ver(t: Long, vararg l: Titular) = m.nuevas("ESP|Real Madrid", "ESPN", l.toList(), "Real Madrid", t).map { it.jugador }.also { m = MemoriaLesiones.de(m.texto()) }
        val courtois = Titular("Courtois estará de baja tres semanas por una lesión", "ESPN", AHORA - 3600, ""); val endrick = Titular("Endrick sufrió una fractura en el pie", "ESPN", AHORA + 7200, "")
        assertEquals("lo de antes de seguir al equipo no es noticia", emptyList<String>(), ver(AHORA, courtois))
        assertEquals(listOf("Endrick"), ver(AHORA + 7300, courtois, endrick)); assertEquals("no se repite", emptyList<String>(), ver(AHORA + 9000, courtois, endrick))
        assertEquals("un titular viejo no es noticia", emptyList<String>(), ver(AHORA + 9000, Titular("Militão sufrió una lesión muscular", "ESPN", AHORA - 5 * 86400, "")))
        // salió lesionado del partido y ya se avisó: solo cuenta lo que se publique horas después
        m.partidos["jude bellingham"] = AHORA + 10000
        assertEquals(emptyList<String>(), ver(AHORA + 12000, Titular("Bellingham salió lesionado ante Getafe", "ESPN", AHORA + 11000, "")))
        assertEquals(listOf("Jude Bellingham"), ver(AHORA + 90000, Titular("Parte médico: Bellingham sufre una lesión muscular", "ESPN", AHORA + 80000, "")))
    }

    companion object { const val AHORA = 1798923600L }
}

/** El recorrido completo en el teléfono: plantel, noticias y notificación, contra un servidor de mentira. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AvisoLesionesTest {
    private lateinit var app: App; private lateinit var s: ServidorFalso
    private val avisos get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val pedidos = java.util.Collections.synchronizedList(ArrayList<String>())
    @Volatile private var noticias = emptyList<String>()
    @Volatile private var google = 503
    private val antes = Vivos.fuente to AvisoLesiones.google

    @Before fun preparar() {
        app = ApplicationProvider.getApplicationContext(); shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.getSharedPreferences("lesiones", Context.MODE_PRIVATE).edit().clear().commit()
        s = ServidorFalso { r ->
            pedidos += r
            when {
                "/esp.1/teams/86/roster" in r -> ServidorFalso.Respuesta(200, javaClass.getResource("/lesiones/madrid.json")!!.readBytes())
                "/roster" in r -> ServidorFalso.Respuesta(200, "{}".toByteArray())
                "/news?team=86" in r -> ServidorFalso.Respuesta(200, """{"articles":[${noticias.joinToString(",") { """{"headline":"$it","published":"${java.time.Instant.now().minusSeconds(600)}","links":{"web":{"href":"https://www.espn.com.co/nota"}}}""" }}]}""".toByteArray())
                "/google" in r -> ServidorFalso.Respuesta(google, "<rss></rss>".toByteArray())
                else -> ServidorFalso.Respuesta(404)
            }
        }
        Vivos.fuente = s.base; AvisoLesiones.google = s.base + "/google"
        // sin encender los avisos por el camino normal, para que la app no revise por su cuenta durante la prueba
        val g = app.repo.gustos; g.favoritos.value = setOf("ESP|Real Madrid"); g.clases.value = 63; g.avisos.value = true
    }
    @After fun cerrar() { app.repo.gustos.avisos.value = false; app.repo.gustos.favoritos.value = emptySet(); Vivos.fuente = antes.first; AvisoLesiones.google = antes.second; s.cerrar() }

    /** Hace de cuenta que ya pasó el tiempo entre una revisión y otra. */
    private fun pasarRato() { val p = app.getSharedPreferences("lesiones", Context.MODE_PRIVATE); val m = MemoriaLesiones.de(p.getString("memoria", null)); for (k in m.consultas.keys.toList()) m.consultas[k] = 1; p.edit().putString("memoria", m.texto()).commit() }
    private fun aviso(j: String) = avisos.getNotification("${AvisoLesiones.ETIQUETA}/$j", 8)

    @Test fun lesionEnUnEntrenamiento() = runBlocking {
        noticias = listOf("Militão sufre una lesión muscular"); assertTrue(AvisoLesiones.revisar(app)); assertEquals("la primera vez solo toma nota", 0, avisos.size())
        noticias = listOf("Real Madrid: Courtois estará de baja tres semanas por una lesión") + noticias
        AvisoLesiones.revisar(app); assertEquals("todavía no toca preguntar", 0, avisos.size())
        pasarRato(); AvisoLesiones.revisar(app)
        val n = aviso("Thibaut Courtois"); assertNotNull(n); assertEquals(AvisoLesiones.CANAL, n.channelId)
        assertEquals("Lesión en Real Madrid: Thibaut Courtois", n.extras.getString("android.title")); assertEquals("Real Madrid: Courtois estará de baja tres semanas por una lesión\nESPN", n.extras.getCharSequence("android.bigText").toString())
        assertEquals("https://www.espn.com.co/nota", shadowOf(n.contentIntent).savedIntent.dataString); assertEquals(1, avisos.size())
        avisos.let { app.getSystemService(NotificationManager::class.java).cancelAll() }; pasarRato(); AvisoLesiones.revisar(app); assertEquals("no se repite", 0, avisos.size())
        // Google respondió que no: se le deja descansar y ESPN sigue sirviendo
        assertEquals(1, pedidos.count { "/google" in it }); assertEquals("el plantel se pide una sola vez", 1, pedidos.count { "esp.1/teams/86/roster" in it })
    }

    @Test fun apagadoNoPregunta() = runBlocking {
        app.repo.gustos.clases.value = 31; assertTrue(AvisoLesiones.revisar(app)); assertEquals(0, pedidos.size)
        app.repo.gustos.clases.value = 63; app.repo.gustos.favoritos.value = emptySet(); AvisoLesiones.revisar(app); assertEquals("solo equipos seguidos", 0, pedidos.size)
    }

    @Test fun planteles() { val eq = Vivos.equivalencias(app); assertEquals(listOf("esp.1", "esp.2"), eq.rutasDe("ESP|Real Madrid").sorted()); assertEquals("208", eq.ids["Colombia"]); assertEquals("Atlético Nacional", eq.equipos.values.map(eq::nombre).first { "Nacional" in it && "Atl" in it }) }

    /** Con FUCHIBOL_RED=1: qué diría hoy la fuente de verdad para varios equipos. */
    @Test fun fuenteReal() {
        assumeTrue(System.getenv("FUCHIBOL_RED") == "1"); Vivos.fuente = antes.first; val eq = Vivos.equivalencias(app)
        for (k in listOf("ESP|Real Madrid", "ESP|Barcelona", "ENG|Arsenal", "ENG|Liverpool", "ENG|Man City", "ITA|Milan", "GER|Bayern Munich", "ARG|Boca Juniors", "ARG|River Plate", "COL|Junior", "COL|Millonarios", "Colombia", "Argentina", "Spain")) {
            val id = eq.ids[k] ?: run { println("RED $k sin id"); continue }
            val p = eq.rutasDe(k).firstNotNullOfOrNull { r -> runCatching { LectorLesiones.plantel(Vivos.pedir("teams/$id/roster", r)) }.getOrNull()?.takeIf { it.isNotEmpty() } }.orEmpty()
            val t = LectorLesiones.espn(Vivos.pedir("news?team=$id&limit=50&lang=es&region=co"))
            println("RED $k plantel=${p.size} titulares=${t.size}"); for (l in LectorLesiones.buscar(t, p, eq.nombre(k))) println("RED    ${l.segura} ${l.jugador}: ${l.mejor.texto}")
        }
    }
}
