package com.fuchibol.app.datos

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/** Descarga las fuentes públicas directamente desde el teléfono. No hay servidor propio ni claves. */
class Fuentes(private val carpeta: File) {
    class Fuente(val archivo: String, val url: String, val div: String? = null)
    /** [caidas]: sitios de los que no llegó ni un archivo, por su nombre corto. */
    class Resumen(val cambios: Int, val bien: Int, val total: Int, val caidas: Set<String>)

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

    /** Pide solo lo que cambió desde la última vez. Si una fuente falla, se conserva lo que ya había. */
    suspend fun bajar(hoy: LocalDate): Resumen = coroutineScope {
        carpeta.mkdirs(); carpeta.listFiles().orEmpty().filter { it.name.startsWith("hora_") || it.name.startsWith("liga_") }.forEach { it.delete() }; val cupo = Semaphore(5); val l = lista(hoy)
        val r = l.map { f -> async(Dispatchers.IO) { cupo.withPermit { runCatching { pedir(f) }.getOrDefault(-1).let { r -> if (r != 200 && r != 304 && "//football-data" in f.url) runCatching { pedir(Fuente(f.archivo, f.url.replace("//football-data", "//www.football-data"), f.div)) }.getOrDefault(-1) else r } } } }.awaitAll()
        Resumen(r.count { it == 200 }, r.count { it == 200 || it == 304 }, l.size,
            l.indices.groupBy { SITIOS[URL(l[it].url).host] }.filter { (k, v) -> k != null && v.none { r[it] == 200 || r[it] == 304 } }.keys.filterNotNull().toSet())
    }

    private fun pedir(f: Fuente): Int {
        val destino = File(carpeta, f.archivo); val marca = File(carpeta, f.archivo + ".marca")
        val c = URL(f.url).openConnection() as HttpURLConnection
        try {
            c.setRequestProperty("User-Agent", AGENTE); c.connectTimeout = 12000; c.readTimeout = 30000
            if (destino.exists() && marca.exists()) marca.readLines().let { m ->
                m.getOrNull(0)?.takeIf { it.isNotEmpty() }?.let { c.setRequestProperty("If-None-Match", it) }
                m.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { c.setRequestProperty("If-Modified-Since", it) }
            }
            val codigo = c.responseCode
            if (codigo == 200) {
                val tmp = File(carpeta, f.archivo + ".tmp")
                c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                val inicio = tmp.inputStream().use { i -> ByteArray(200).let { b -> String(b, 0, maxOf(0, i.read(b)), Charsets.ISO_8859_1) } }
                // un portal cautivo o una página de error no debe reemplazar datos buenos
                if ("<html" in inicio.lowercase() || "<!doctype" in inicio.lowercase()) { tmp.delete(); return -1 }
                if (f.archivo.startsWith("copa_")) tmp.writeText(Lector.resumirCopa(tmp.readText()))
                if (f.archivo.startsWith("ligas_")) tmp.writeText(Lector.resumirLiga(tmp.readText()))
                // hay fuentes que no avisan si algo cambió: si llegó lo mismo, no hay nada que rehacer
                if (destino.exists() && destino.length() == tmp.length() && destino.readBytes().contentEquals(tmp.readBytes())) { tmp.delete(); destino.setLastModified(System.currentTimeMillis()); return 304 }
                if (!tmp.renameTo(destino)) return -1
                marca.writeText("${c.getHeaderField("ETag").orEmpty()}\n${c.getHeaderField("Last-Modified").orEmpty()}")
            }
            if (codigo == 304) destino.setLastModified(System.currentTimeMillis())
            return codigo
        } finally { c.disconnect() }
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
        const val AGENTE = "Fuchibol/2.4"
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
        private val SITIOS = mapOf("football-data.co.uk" to "football-data.co.uk", "site.api.espn.com" to "ESPN", "raw.githubusercontent.com" to "GitHub")
        val EUROPA = mapOf("en.1" to "E0", "en.2" to "E1", "es.1" to "SP1", "it.1" to "I1", "de.1" to "D1", "fr.1" to "F1", "nl.1" to "N1", "pt.1" to "P1")
        /** Copia diaria de football-data.co.uk para las cinco ligas grandes (dominio público). */
        val DATAHUB = mapOf("premier-league" to "E0", "la-liga" to "SP1", "serie-a" to "I1", "bundesliga" to "D1", "ligue-1" to "F1")
        val ANUALES = mapOf("br.1" to "BRA", "co.1" to "COL", "ar.1" to "ARG")
        val PRINCIPALES = listOf("E0", "E1", "E2", "E3", "EC", "SC0", "SC1", "SC2", "SC3", "D1", "D2", "I1", "I2", "SP1", "SP2", "F1", "F2", "N1", "B1", "P1", "T1", "G1")
        val EXTRAS = listOf("ARG", "AUT", "BRA", "CHN", "DNK", "FIN", "IRL", "JPN", "MEX", "NOR", "POL", "ROU", "RUS", "SWE", "SWZ", "USA")
        val SEMILLAS = EUROPA.map { (f, d) -> "2026-27_$f.json" to d } + ("2026_br.1.json" to "BRA")
    }
}
