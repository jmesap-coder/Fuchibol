package com.fuchibol.app.datos

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/** Descarga las fuentes públicas directamente desde el teléfono. No hay servidor propio ni claves. */
class Fuentes(private val carpeta: File, private val esperar: suspend (Long) -> Unit = { delay(it) }) {
    class Fuente(val archivo: String, val url: String, val div: String? = null) { val sitio = Sitio.de(url) }
    class Resumen(val pasos: Map<Fuente, Paso>) {
        val cambios = pasos.values.count { it == Paso.NUEVO }; val bien = pasos.values.count { it.llego }; val total = pasos.size
    }

    fun lista(hoy: LocalDate): List<Fuente> {
        val a = if (hoy.monthValue >= 7) hoy.year else hoy.year - 1
        val out = ArrayList<Fuente>()
        val of = "https://raw.githubusercontent.com/openfootball/football.json/master"
        val cruzada = "$a-${(a + 1) % 100}"
        for ((f, div) in EUROPA) out += Fuente("of_${cruzada}_$f.json", "$of/$cruzada/$f.json", div)
        for ((f, div) in ANUALES) out += Fuente("of_${hoy.year}_$f.json", "$of/${hoy.year}/$f.json", div)
        val fd = "https://football-data.co.uk"
        val t = "%02d%02d".format(a % 100, (a + 1) % 100)
        for ((l, div) in DATAHUB) out += Fuente("dh_${t}_$div.csv", "https://raw.githubusercontent.com/datasets/football-datasets/main/datasets/$l/season-$t.csv", div)
        for (d in PRINCIPALES) out += Fuente("fd_${t}_$d.csv", "$fd/mmz4281/$t/$d.csv")
        for (d in EXTRAS) out += Fuente("fd_new_$d.csv", "$fd/new/$d.csv")
        // Liga BetPlay por meses: los que ya pasaron se bajan una sola vez
        var mes = YearMonth.of(2026, 12); val este = YearMonth.from(hoy)
        while (mes <= este.plusMonths(1)) {
            val f = "esp_col_%d%02d.json".format(mes.year, mes.monthValue)
            if (mes >= este.minusMonths(1) || !File(carpeta, f).exists()) out += Fuente(f, "https://site.api.espn.com/apis/site/v2/sports/soccer/col.1/scoreboard?dates=%d%02d&limit=300".format(mes.year, mes.monthValue), "COL")
            mes = mes.plusMonths(1)
        }
        // copas internacionales y nacionales, igual por meses
        mes = YearMonth.of(2026, 12)
        while (mes <= este.plusMonths(1)) {
            for ((slug, cod) in COPAS + NACIONALES) {
                val f = "copa_%s_%s_%d%02d.tsv".format(cod, if (slug.endsWith("_qual")) "q" else "p", mes.year, mes.monthValue)
                if (mes >= este || (mes == este.minusMonths(1) && hoy.dayOfMonth <= 5) || !File(carpeta, f).exists())
                    out += Fuente(f, "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/scoreboard?dates=%d%02d&limit=500".format(mes.year, mes.monthValue), cod)
            }
            mes = mes.plusMonths(1)
        }
        // las supercopas son tan pocos partidos que basta un archivo por año
        for (y in 2026..hoy.plusDays(31).year) for ((slug, cod) in SUPERCOPAS) {
            val f = "copa_${cod}_p_$y.tsv"
            if (y >= hoy.minusDays(5).year || !File(carpeta, f).exists()) out += Fuente(f, "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/scoreboard?dates=$y&limit=50", cod)
        }
        // resultados con tiros al arco y horas confirmadas de las próximas tres semanas, una vez al día. Un mes deja de pedirse cuando ya se bajó completo
        mes = YearMonth.of(2026, 12)
        while (mes <= YearMonth.from(hoy.plusDays(21))) {
            val completo = mes.plusMonths(1).atDay(3).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            for ((slug, div) in LIGAS) {
                val f = "ligas_%s_%d%02d.tsv".format(div, mes.year, mes.monthValue); val m = File(carpeta, f).lastModified()
                if (m < completo && System.currentTimeMillis() - m > 20 * 3600_000L) out += Fuente(f, "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/scoreboard?dates=%d%02d&limit=300".format(mes.year, mes.monthValue), div)
            }
            mes = mes.plusMonths(1)
        }
        out += Fuente("fd_proximos.csv", "$fd/fixtures.csv")
        out += Fuente("fd_proximos_extra.csv", "$fd/new_league_fixtures.csv")
        out += Fuente(SELECCIONES, "https://raw.githubusercontent.com/martj42/international_results/master/results.csv")
        return out
    }

    /** Cómo quedó cada fuente la última vez. */
    fun salud(): Map<Sitio, Salud> = Salud.leer(carpeta)

    /** Pide solo lo que cambió desde la última vez. Si una fuente falla, se conserva lo que ya había. Con [soloFallidos], nada más lo que no llegó. */
    suspend fun bajar(hoy: LocalDate, soloFallidos: Boolean = false): Resumen {
        carpeta.mkdirs(); carpeta.listFiles().orEmpty().filter { it.name.startsWith("hora_") || it.name.startsWith("liga_") }.forEach { it.delete() }
        val antes = salud(); val faltan = antes.values.flatMap { s -> s.fallas.filter { it.value.pasajero }.keys }.toSet()
        return bajar(lista(hoy).filter { !soloFallidos || it.archivo in faltan }, !soloFallidos)
    }

    suspend fun bajar(l: List<Fuente>, completo: Boolean = true): Resumen = coroutineScope {
        carpeta.mkdirs(); val cupo = Semaphore(5); val cortes = ConcurrentHashMap<String, Corte>()
        val r = Resumen(l.map { f -> async(Dispatchers.IO) { f to cupo.withPermit { insistir(f, cortes) } } }.awaitAll().toMap())
        // sin nada de internet no se sabe cómo están las fuentes: queda lo último que se supo
        if (r.bien > 0) {
            val ahora = System.currentTimeMillis(); val s = salud().toMutableMap()
            for ((o, x) in r.pasos.entries.groupBy { it.key.sitio }) s[o] = (s[o] ?: Salud.NUEVA).con(x.associate { it.key.archivo to it.value }, ahora, completo)
            Salud.guardar(carpeta, s)
        }
        r
    }

    /** Un sitio con varios archivos perdidos, ya con sus reintentos, y que no ha respondido ninguno se deja de consultar por esta vez, en lugar de esperar archivo por archivo. */
    private class Corte { private val perdidos = AtomicInteger(); val abierto get() = perdidos.get() >= 4; fun respondio() = perdidos.set(-1000); fun perdido() { perdidos.incrementAndGet() } }

    private suspend fun insistir(f: Fuente, cortes: ConcurrentHashMap<String, Corte>): Paso {
        val p = insistir(f, f.url, cortes)
        // el mismo sitio contesta a veces con www y a veces sin él
        return if (p.llego || p == Paso.CAMBIO || p == Paso.RECORTADO || "//football-data" !in f.url) p else insistir(f, f.url.replace("//football-data", "//www.football-data"), cortes).let { q -> if (q == Paso.OMITIDO) p else q }
    }

    /** Hasta tres intentos, cada vez más espaciados, y solo cuando el problema puede ser pasajero. */
    private suspend fun insistir(f: Fuente, url: String, cortes: ConcurrentHashMap<String, Corte>): Paso {
        val corte = cortes.getOrPut(URL(url).authority) { Corte() }
        for (vez in 0..2) {
            if (corte.abierto) return if (vez == 0) Paso.OMITIDO else Paso.SIN_RESPUESTA
            val r = try { pedir(f, url) } catch (e: SocketTimeoutException) { Respuesta(Paso.SIN_RESPUESTA, reintentar = vez == 0) } catch (e: IOException) { Respuesta(Paso.SIN_RESPUESTA, reintentar = true) } catch (e: RuntimeException) { Respuesta(Paso.CAMBIO) }
            if (r.paso != Paso.SIN_RESPUESTA) { corte.respondio(); return r.paso }
            val pausa = r.pausa ?: ((if (vez == 0) 1_000L else 4_000L) + Random.nextLong(500))
            if (!r.reintentar || vez == 2 || pausa > 20_000) { corte.perdido(); return r.paso }
            esperar(pausa)
        }
        return Paso.SIN_RESPUESTA
    }

    /** [pausa]: lo que pidió esperar el propio sitio, en milisegundos. */
    private class Respuesta(val paso: Paso, val reintentar: Boolean = false, val pausa: Long? = null)

    private fun pedir(f: Fuente, url: String): Respuesta {
        val destino = File(carpeta, f.archivo); val marca = File(carpeta, f.archivo + ".marca"); val tmp = File(carpeta, f.archivo + ".tmp")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.setRequestProperty("User-Agent", AGENTE); c.connectTimeout = 12000; c.readTimeout = 30000
            if (destino.exists() && marca.exists()) marca.readLines().let { m ->
                m.getOrNull(0)?.takeIf { it.isNotEmpty() }?.let { c.setRequestProperty("If-None-Match", it) }
                m.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { c.setRequestProperty("If-Modified-Since", it) }
            }
            val codigo = c.responseCode
            if (codigo == 304) { destino.setLastModified(System.currentTimeMillis()); return Respuesta(Paso.IGUAL) }
            if (codigo == 404 || codigo == 410) return Respuesta(Paso.NO_HAY)
            if (codigo != 200) return Respuesta(Paso.SIN_RESPUESTA, codigo == 408 || codigo == 429 || codigo >= 500, c.getHeaderField("Retry-After")?.trim()?.toLongOrNull()?.let { it * 1000 })
            c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            val inicio = tmp.inputStream().use { i -> ByteArray(200).let { b -> String(b, 0, maxOf(0, i.read(b)), Charsets.ISO_8859_1) } }.lowercase()
            // un portal cautivo o una página de error no debe reemplazar datos buenos
            if ("<html" in inicio || "<!doctype" in inicio) return Respuesta(Paso.SIN_RESPUESTA)
            val texto = tmp.readText()
            if (!Control.legible(f.archivo, texto)) return Respuesta(Paso.CAMBIO)
            if (f.archivo.startsWith("copa_")) tmp.writeText(Lector.resumirCopa(texto))
            if (f.archivo.startsWith("ligas_")) tmp.writeText(Lector.resumirLiga(texto))
            // hay fuentes que no avisan si algo cambió: si llegó lo mismo, no hay nada que rehacer
            if (destino.exists() && destino.length() == tmp.length() && destino.readBytes().contentEquals(tmp.readBytes())) { destino.setLastModified(System.currentTimeMillis()); return Respuesta(Paso.IGUAL) }
            if (destino.exists() && Control.recortado(Control.resultados(f.archivo, destino.readText()), Control.resultados(f.archivo, tmp.readText()), System.currentTimeMillis() - destino.lastModified())) return Respuesta(Paso.RECORTADO)
            if (!tmp.renameTo(destino)) return Respuesta(Paso.SIN_RESPUESTA)
            marca.writeText("${c.getHeaderField("ETag").orEmpty()}\n${c.getHeaderField("Last-Modified").orEmpty()}")
            return Respuesta(Paso.NUEVO)
        } finally { tmp.delete(); c.disconnect() }
    }

    fun leer(): Bajados {
        val fs = carpeta.listFiles().orEmpty().filter { it.extension == "csv" || it.extension == "json" || it.extension == "tsv" }.sortedByDescending { it.name }
        fun latino(f: File) = f.readText(Charsets.UTF_8).let { if ('\uFFFD' in it) f.readText(Charsets.ISO_8859_1) else it }
        val divs = (EUROPA + ANUALES)
        return Bajados(
            // primero los resultados, al final los calendarios
            fs.filter { it.name.startsWith("fd_") }.sortedBy { it.name.startsWith("fd_proximos") }.map(::latino),
            fs.filter { it.name.startsWith("of_") }.mapNotNull { f -> divs[f.nameWithoutExtension.substringAfterLast('_')]?.let { it to f.readText() } },
            File(carpeta, SELECCIONES).takeIf { it.exists() }?.readText(),
            finales = File(carpeta, Finales.ARCHIVO).takeIf { it.exists() }?.readText().orEmpty(),
            copas = fs.filter { it.name.startsWith("copa_") }.map { it.name.split('_')[1] to it.readText() },
            ligas = fs.filter { it.name.startsWith("ligas_") }.map { it.name.split('_')[1] to it.readText() },
            espn = fs.filter { it.name.startsWith("esp_col_") }.map { it.readText() },
            datahub = fs.filter { it.name.startsWith("dh_") }.map { it.nameWithoutExtension.substringAfterLast('_') to latino(it) },
        )
    }

    companion object {
        const val AGENTE = "Fuchibol/3.2"
        val COPAS = listOf("uefa.champions" to "UCL", "uefa.champions_qual" to "UCL", "uefa.europa" to "UEL", "uefa.europa_qual" to "UEL", "uefa.europa.conf" to "UECL",
            "uefa.europa.conf_qual" to "UECL", "uefa.super_cup" to "USC", "conmebol.libertadores" to "LIB", "conmebol.sudamericana" to "SUD", "conmebol.recopa" to "REC",
            "concacaf.champions" to "CCC", "concacaf.leagues.cup" to "LGC", "afc.champions" to "ACL", "afc.cup" to "AC2", "caf.champions" to "CAF", "fifa.cwc" to "CWC", "fifa.intercontinental_cup" to "INT")
        val NACIONALES = listOf("eng.fa" to "FAC", "eng.league_cup" to "EFL", "esp.copa_del_rey" to "CDR", "ger.dfb_pokal" to "DFB", "ita.coppa_italia" to "CIT", "fra.coupe_de_france" to "CDF",
            "ned.cup" to "KNV", "por.taca.portugal" to "TDP", "sco.tennents" to "SCC", "sco.cis" to "SLC", "usa.open" to "USO", "bra.copa_do_brazil" to "CDB", "arg.copa" to "CAR", "col.copa" to "CCO")
        val SUPERCOPAS = listOf("eng.charity" to "ECS", "esp.super_cup" to "SES", "ger.super_cup" to "SAL", "ita.super_cup" to "SIT", "fra.super_cup" to "SFR", "ned.supercup" to "SNE", "bra.supercopa_do_brazil" to "SBR",
            "arg.supercopa" to "SAR", "arg.trofeo_de_la_campeones" to "TCA", "arg.supercopa.internacional" to "SIN", "col.superliga" to "SLG", "mex.campeon" to "CMX")
        /** Ligas de la app en los marcadores de ESPN. La colombiana va aparte, porque de ahí salen también sus resultados. */
        val LIGAS = listOf("eng.1" to "E0", "eng.2" to "E1", "eng.3" to "E2", "eng.4" to "E3", "eng.5" to "EC", "sco.1" to "SC0", "sco.2" to "SC1", "ger.1" to "D1", "ger.2" to "D2", "ita.1" to "I1", "ita.2" to "I2", "esp.1" to "SP1", "esp.2" to "SP2",
            "fra.1" to "F1", "fra.2" to "F2", "ned.1" to "N1", "bel.1" to "B1", "por.1" to "P1", "tur.1" to "T1", "gre.1" to "G1", "arg.1" to "ARG", "aut.1" to "AUT", "bra.1" to "BRA", "chn.1" to "CHN", "den.1" to "DEN", "jpn.1" to "JAP", "mex.1" to "MEX",
            "nor.1" to "NOR", "rus.1" to "RUS", "swe.1" to "SWE", "usa.1" to "USA")
        const val SELECCIONES = "selecciones.csv"
        val EUROPA = mapOf("en.1" to "E0", "en.2" to "E1", "es.1" to "SP1", "it.1" to "I1", "de.1" to "D1", "fr.1" to "F1", "nl.1" to "N1", "pt.1" to "P1")
        /** Copia diaria de football-data.co.uk para las cinco ligas grandes (dominio público). */
        val DATAHUB = mapOf("premier-league" to "E0", "la-liga" to "SP1", "serie-a" to "I1", "bundesliga" to "D1", "ligue-1" to "F1")
        val ANUALES = mapOf("br.1" to "BRA", "co.1" to "COL", "ar.1" to "ARG")
        val PRINCIPALES = listOf("E0", "E1", "E2", "E3", "EC", "SC0", "SC1", "SC2", "SC3", "D1", "D2", "I1", "I2", "SP1", "SP2", "F1", "F2", "N1", "B1", "P1", "T1", "G1")
        /** Ligas en las que el modelo usa los tiros y córners de ESPN. Argentina no: se probó y en 2023-2026 no mejoró. */
        val TIROS_DE_ESPN = setOf("BRA", "COL")
        val EXTRAS = listOf("ARG", "AUT", "BRA", "CHN", "DNK", "FIN", "IRL", "JPN", "MEX", "NOR", "POL", "ROU", "RUS", "SWE", "SWZ", "USA")
        val SEMILLAS = EUROPA.map { (f, d) -> "2026-27_$f.json" to d } + ("2026_br.1.json" to "BRA")
    }
}
