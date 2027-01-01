package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files
import java.time.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Las fuentes fallan, cambian de formato o mandan la mitad: con un servidor de mentira en el propio computador. */
class DescargaTest {
    private val dir = Files.createTempDirectory("fuentes").toFile(); private val esperas = java.util.Collections.synchronizedList(ArrayList<Long>())
    private val pedidos = ConcurrentHashMap<String, AtomicInteger>()
    /** Respuesta de cada ruta según el número de intento. */
    private val rutas = ConcurrentHashMap<String, (Int) -> Triple<Int, String, Map<String, String>>>()
    private val servidor = ServidorFalso { k -> val (c, t, h) = rutas.getValue(k)(pedidos.getOrPut(k) { AtomicInteger() }.incrementAndGet()); ServidorFalso.Respuesta(c, t.toByteArray(), h) }
    private val f = Fuentes(dir) { esperas += it }
    @After fun cerrar() { servidor.cerrar(); dir.deleteRecursively() }

    private fun fuente(archivo: String) = Fuentes.Fuente(archivo, "${servidor.base}/$archivo")
    private fun bajar(vararg a: String) = runBlocking { f.bajar(a.map(::fuente)) }.pasos.entries.associate { it.key.archivo to it.value }
    private fun csv(n: Int) = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG\n" + (1..n).joinToString("") { "E0,${"%02d".format(it % 28 + 1)}/10/2026,20:00,A$it,B$it,1,0\n" }

    @Test fun reintentaLoPasajero() {
        rutas["/fd_1.csv"] = { if (it < 3) Triple(503, "", emptyMap()) else Triple(200, csv(20), emptyMap()) }
        rutas["/fd_2.csv"] = { if (it < 2) Triple(429, "", mapOf("Retry-After" to "7")) else Triple(200, csv(20), emptyMap()) }
        rutas["/fd_3.csv"] = { Triple(404, "", emptyMap()) }; rutas["/fd_4.csv"] = { Triple(403, "", emptyMap()) }; rutas["/fd_5.csv"] = { Triple(429, "", mapOf("Retry-After" to "3600")) }
        val r = bajar("fd_1.csv", "fd_2.csv", "fd_3.csv", "fd_4.csv", "fd_5.csv")
        assertEquals(listOf(Paso.NUEVO, Paso.NUEVO, Paso.NO_HAY, Paso.SIN_RESPUESTA, Paso.SIN_RESPUESTA), (1..5).map { r["fd_$it.csv"] })
        assertEquals(listOf(3, 2, 1, 1, 1), (1..5).map { pedidos.getValue("/fd_$it.csv").get() }); assertTrue(7_000L in esperas)
        val s = f.salud().getValue(Sitio.DATAHUB); assertEquals(setOf("fd_4.csv", "fd_5.csv"), s.fallas.keys); assertFalse(s.caida)
    }

    /** Todos los primeros intentos fallan a la vez: un tropiezo del sitio no lo da por muerto. */
    @Test fun unTropiezoNoCortaElSitio() {
        val l = (1..20).map { "fd_$it.csv" }; for (a in l) rutas["/$a"] = { if (it == 1) Triple(503, "", emptyMap()) else Triple(200, csv(20), emptyMap()) }
        assertTrue(bajar(*l.toTypedArray()).values.all { it == Paso.NUEVO })
    }

    @Test fun unSitioMuertoNoSeInsisteArchivoPorArchivo() {
        val l = (1..40).map { "fd_$it.csv" }; for (a in l) rutas["/$a"] = { Triple(500, "", emptyMap()) }
        val r = bajar(*l.toTypedArray()); assertTrue(r.values.none { it.llego }); assertTrue("${pedidos.values.sumOf { it.get() }}", pedidos.values.sumOf { it.get() } <= 24)
        assertTrue("sin internet no se culpa a las fuentes", f.salud().isEmpty())
    }

    @Test fun conservaLoBuenoSiLaFuenteCambia() {
        var texto = csv(30); rutas["/fd_1.csv"] = { Triple(200, texto, emptyMap()) }; val g = File(dir, "fd_1.csv")
        assertEquals(Paso.NUEVO, bajar("fd_1.csv").values.single()); val bueno = g.readText(); assertEquals(Paso.IGUAL, bajar("fd_1.csv").values.single())
        for ((t, p) in listOf(bueno.replace("FTHG", "HomeGoals") to Paso.CAMBIO, bueno.replace("/10/2026", " Oct 2026") to Paso.CAMBIO, "{\"error\":1}" to Paso.CAMBIO, "" to Paso.CAMBIO, "<!DOCTYPE html><p>Acepta los términos" to Paso.SIN_RESPUESTA, csv(12) to Paso.RECORTADO)) {
            texto = t; assertEquals(t.take(50), p, bajar("fd_1.csv").values.single()); assertEquals(bueno, g.readText())
        }
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".tmp") })
        // si insiste una semana con menos, será verdad
        g.setLastModified(System.currentTimeMillis() - 8 * 86400_000L); assertEquals(Paso.NUEVO, bajar("fd_1.csv").values.single())
        texto = csv(31); assertEquals(Paso.NUEVO, bajar("fd_1.csv").values.single())
    }

    @Test fun reconoceCadaFormato() {
        val e0 = javaClass.getResource("/liga_E0.json")!!.readText(); val col = javaClass.getResource("/vivo/col_202612.json")!!.readText()
        for ((a, t) in listOf("ligas_E0_202612.tsv" to e0, "esp_col_202612.json" to col, "copa_UCL_p_202612.tsv" to "{\"events\":[]}", "of_2026-27_en.1.json" to leerDato("semilla/2026-27_en.1.json"), "of_2026_br.1.json" to leerDato("semilla/2026_br.1.json"),
            "fd_new_MEX.csv" to "\uFEFFCountry,League,Season,Date,Time,Home,Away,HG,AG\nMexico,Liga MX,2025/2026,10/01/2026,02:00,America,Cruz Azul,2,1\n", "fd_proximos.csv" to "Div,Date,Time,HomeTeam,AwayTeam\n", "dh_2627_E0.csv" to "Date,HomeTeam,AwayTeam,FTHG,FTAG\n2026-08-15,Arsenal,Coventry,3,0\n",
            Fuentes.SELECCIONES to "date,home_team,away_team,home_score,away_score,tournament,city,country,neutral\n")) assertTrue(a, Control.legible(a, t))
        assertFalse(Control.legible("esp_col_202612.json", col.replace("\"competitors\"", "\"teams\""))); assertFalse(Control.legible("ligas_E0_202612.tsv", "{\"games\":[]}")); assertFalse(Control.legible("of_x.json", "{\"matches\":[{\"date\":\"2026-08-15\",\"home\":\"A\"}]}"))
        assertEquals(3, Control.resultados("ligas_E0_202612.tsv", Lector.resumirLiga(e0))); assertTrue(Control.resultados("esp_col_202612.json", col) > 5)
    }

    @Test fun saludYTextos() {
        val zona = ZoneId.systemDefault(); val t = LocalDateTime.of(2027, 1, 3, 15, 0).atZone(zona).toInstant().toEpochMilli(); val h = 3600_000L
        val bien = Salud.NUEVA.con(mapOf("a" to Paso.NUEVO, "b" to Paso.IGUAL, "c" to Paso.NO_HAY), t - 2 * h, true); assertTrue(bien.fallas.isEmpty()); assertEquals("Al día. Respondió hoy, 13:00.", parte(Sitio.ESPN, bien, t).texto)
        val cae = bien.con(mapOf("a" to Paso.SIN_RESPUESTA, "b" to Paso.OMITIDO, "c" to Paso.SIN_RESPUESTA), t, true); assertTrue(cae.caida); assertEquals(t - 2 * h, cae.visto); assertFalse(parte(Sitio.ESPN, cae, t).bien)
        val media = cae.con(mapOf("a" to Paso.NUEVO, "b" to Paso.NUEVO), t, false); assertEquals(setOf("c"), media.fallas.keys); assertEquals(3, media.total); assertTrue(parte(Sitio.ESPN, media, t).bien)
        assertTrue("se mudó", bien.con(mapOf("a" to Paso.NO_HAY, "b" to Paso.NO_HAY), t, true).caida)
        Salud.guardar(dir, mapOf(Sitio.ESPN to cae, Sitio.DATAHUB to bien)); val l = Salud.leer(dir); assertEquals(cae.fallas, l.getValue(Sitio.ESPN).fallas); assertEquals(bien.visto, l.getValue(Sitio.DATAHUB).visto)
        assertNull(frescura(t - h, mapOf(Sitio.ESPN to bien), t)); assertNull(frescura(0, emptyMap(), t)); assertNotNull(frescura(t - h, mapOf(Sitio.ESPN to cae), t)); assertNull(frescura(t - h, mapOf(Sitio.DATAHUB to cae), t))
        assertEquals("La última actualización fue el 31 de diciembre. Desliza hacia abajo para traer lo nuevo.", frescura(t - 75 * h, emptyMap(), t)); assertEquals("ayer, 14:00", cuando(t - 25 * h, t))
    }
}
