import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.motor.*
import com.fuchibol.app.vivo.LectorVivo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Hace en un computador de GitHub lo que la app de Android hace en el teléfono (baja las fuentes, pone al día el modelo y predice) y deja
 * el resultado en archivos que la web lee tal cual. Uso: Volcar <carpeta de fuentes> <carpeta de salida> [sin-red]
 */
fun main(a: Array<String>) {
    val fuentes = File(a[0]); val salida = File(a[1]); val red = a.getOrNull(2) != "sin-red"
    val assets = File("../../android/app/src/main/assets/datos")
    val paquetes = Paquetes(File(fuentes, "modelo")) { File(assets, it).readText() }
    val bajada = Fuentes(File(fuentes, "fuentes"))
    if (red) {
        runCatching { paquetes.buscar() }.onFailure { println("modelo: $it") }
        val r = runBlocking { bajada.bajar(LocalDate.now()) }
        println("fuentes: ${r.bien} de ${r.total}, ${r.cambios} con cambios")
        for ((f, p) in r.pasos) if (!p.llego && p != Paso.NO_HAY) println("  $p ${f.archivo}")
        check(r.bien > r.total / 2) { "Casi ninguna fuente respondió: se deja publicado lo anterior." }
    }
    fun construir() = paquetes.usar { p -> Estado.construir(p::leer, bajada.leer()) to Ids(p::leer) }
    var (e, ids) = construir()
    if (red && buscarFinales(File(fuentes, "fuentes"), e, ids)) e = construir().first
    escribir(e, ids, salida)
}

class Ids(leer: (String) -> String) {
    val equipos = Estado.equivalencias(leer)
    /** id de la liga en ESPN -> (nombre allá, división). */
    val ligas = Json.parseToJsonElement(leer("espn.json")).jsonObject.getValue("ligas").jsonObject.mapValues { (_, v) -> v.jsonArray.let { it[0].jsonPrimitive.content to it[1].jsonPrimitive.content } }
}

/** Lo mismo que Repositorio.buscarFinales: cierra con ESPN los partidos que ya terminaron y las otras fuentes aún no traen. */
private fun buscarFinales(carpeta: File, e: Estado, ids: Ids): Boolean {
    val finales = Finales(File(carpeta, Finales.ARCHIVO)); val divs = ids.ligas.values.map { it.second }.toSet(); val hoy = LocalDate.now(ZoneId.of("America/New_York")); var hay = false
    for (d in Finales.diasPendientes(e.partidos, System.currentTimeMillis() / 1000) { it.copa != null || it.div in divs }) {
        if (finales.diaListo(d)) continue
        val l = runCatching {
            val c = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard?dates=${d.format(DateTimeFormatter.BASIC_ISO_DATE)}&limit=500").openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", Fuentes.AGENTE); c.connectTimeout = 10000; c.readTimeout = 20000
            val o = Json.parseToJsonElement(c.inputStream.use { it.reader().readText() }).jsonObject; check(Control.marcadores(o)); LectorVivo.lista(o)
        }.onFailure { println("finales de $d: $it") }.getOrNull() ?: continue
        if (finales.anotar(l) { x -> if (x.liga in ids.ligas) x.detalle == "STATUS_FULL_TIME" && x.local.id in ids.equipos && x.visita.id in ids.equipos else x.id in e.idsCopa }) hay = true
        if (d < hoy && l.none { it.estado == "in" || (it.estado == "pre" && it.liga in ids.ligas) }) finales.marcarDia(d)
    }
    return hay
}

private fun n(x: Double, d: Int = 5): JsonPrimitive { val k = Math.pow(10.0, d.toDouble()); return JsonPrimitive(Math.round(x * k) / k) }
private fun lista(vararg x: Any?): JsonArray = JsonArray(x.map { when (it) { null -> JsonNull; is JsonElement -> it; is Number -> JsonPrimitive(it); is Boolean -> JsonPrimitive(it); else -> JsonPrimitive(it.toString()) } })
private fun p3(p: DoubleArray) = JsonArray(p.map { n(it, 9) }) // con menos decimales cambiaría el redondeo a enteros de algún partido

private const val PRIMER_MES = 202612

private fun escribir(e: Estado, ids: Ids, salida: File) {
    salida.deleteRecursively(); File(salida, "detalle").mkdirs(); File(salida, "meses").mkdirs()
    fun guardar(f: String, x: JsonElement) = File(salida, f).writeText(x.toString())
    val hoy = LocalDate.now().toEpochDay().toInt(); val registros = e.registros.associateBy { e.clave(it.partido) }
    fun mes(p: Partido) = LocalDate.ofEpochDay(p.dia.toLong()).let { it.year * 100 + it.monthValue }
    val visibles = e.partidos.filter { mes(it) >= PRIMER_MES && it.dia <= hoy + 31 }
    val usados = LinkedHashSet<String>(); val detalles = HashMap<Int, LinkedHashMap<String, JsonElement>>()

    // un renglón por partido, en el orden que lee Partido.de en web/app/datos.js
    fun renglon(p: Partido): JsonArray {
        usados += p.local; usados += p.visita; val k = e.clave(p); val r = registros[k]; val pred = if (p.jugado || r != null) null else e.predecir(p).takeIf { x -> x.p.all(Double::isFinite) } // un aplazado viejo, con partidos posteriores ya jugados, no tiene pronóstico
        if (!p.jugado && pred != null && p.dia >= hoy - 2) detalles.getOrPut(p.dia) { LinkedHashMap() }[k] = detalle(e, p, usados)
        val q = r?.p ?: pred?.p; val m = r?.marcador ?: pred?.marcador; val c = p.copa
        return lista(k.substringAfterLast('|'), p.div, p.dia, p.inicio, p.local, p.visita, p.gl, p.gv, q?.let(::p3), m?.local, m?.visita, if (p.aplazado) 1 else 0,
            c?.let { lista(it.id, nombreEtapa(it.etapa), it.alargue?.let { (x, y) -> lista(x, y) }, it.penales?.let { (x, y) -> lista(x, y) }, if (p.div in NACIONALES && !Torneo.idaYVuelta(p.div, it.etapa)) 1 else 0) })
    }
    val meses = visibles.groupBy(::mes).toSortedMap(); for ((m, l) in meses) guardar("meses/$m.json", JsonArray(l.map(::renglon)))
    for ((d, o) in detalles) guardar("detalle/$d.json", JsonObject(o))
    check(visibles.count { !it.jugado && it.dia in hoy..hoy + 14 } >= 10) { "No hay calendario: se deja publicado lo anterior." }

    val deId = HashMap<String, MutableList<String>>(); for ((i, k) in ids.equipos) deId.getOrPut(k) { ArrayList() } += i
    val divs = visibles.map { it.div }.toSet() + Buscador(e).todas.map { it.codigo }.filter { it != MUNDO }
    guardar("estado.json", buildJsonObject {
        put("generado", System.currentTimeMillis()); put("meses", JsonArray(meses.keys.map { JsonPrimitive(it) }))
        putJsonObject("divs") { for (d in divs.sortedBy { Estado.orden(it) }) put(d, lista(e.competencia(d), e.paisDe(d)?.second ?: Buscador.INTERNACIONAL, e.paisDe(d)?.first, Estado.orden(d), if (d in e.ligas) 0 else 1)) }
        // las que se pueden elegir para un grupo, en el orden de la app
        put("elegibles", JsonArray(Buscador(e).todas.map { it.codigo }.filter { it != MUNDO }.map { JsonPrimitive(it) }))
        putJsonObject("espn") { for ((i, v) in ids.ligas) put(i, v.second) }
        putJsonObject("equipos") { for (k in usados) e.equipo(k).let { q -> put(k, lista(q.nombre, q.abr, q.c1, q.c2, JsonArray((deId[k] ?: listOfNotNull(k.takeIf { it[0] == 'x' }?.substring(1)?.substringBefore('|'))).map { JsonPrimitive(it) }), (e.copas.fuerza(k) * 100).roundToInt())) } }
        // cómo le ha ido al modelo desde que se entrenó, por mes y competición: partidos, aciertos y exactos
        putJsonArray("aciertos") { for ((g, l) in e.registros.groupBy { YearMonth.from(it.partido.fechaLocal(ZONA)) to it.partido.div }) add(lista("${g.first}", g.second, l.size, l.count { it.acierto }, l.count { it.exacto })) }
    })
    println("${visibles.size} partidos en ${meses.size} meses, ${usados.size} equipos, ${detalles.size} días con detalle; ${salida.walk().filter { it.isFile }.sumOf { it.length() } / 1024} KB")
}

private val NACIONALES = (Fuentes.NACIONALES + Fuentes.SUPERCOPAS).map { it.second }.toSet()

/** Lo que muestra la pantalla de un partido. Va aparte, por día, porque pesa y casi nunca se abre. */
private fun detalle(e: Estado, p: Partido, usados: MutableSet<String>): JsonObject {
    val c = p.cruce(e); val r = predecir(e, c)
    return buildJsonObject {
        put("goles", lista(n(r.golesLocal, 3), n(r.golesVisita, 3)))
        put("matriz", JsonArray((0..5).map { i -> JsonArray((0..5).map { j -> n(r.matriz[i][j]) }) }))
        put("marcadores", JsonArray(r.marcadores.take(7).map { lista(it.local, it.visita, n(it.p)) })); put("mejor", n(r.marcador.p))
        put("medidas", JsonArray(listOf(r.suma { i, j -> i + j >= 3 }, r.suma { i, j -> i > 0 && j > 0 }, r.suma { _, j -> j == 0 }, r.suma { i, _ -> i == 0 }, r.suma { i, j -> abs(i - j) >= 2 }).map { n(it) }))
        put("titular", titular(e, r)); val av = aviso(e, c, r); if (av != null) put("aviso", av) else alcance(e, c)?.let { put("alcance", it) }
        put("porque", JsonArray(factores(e, c, r).map { lista(it.titulo, it.texto, n(it.peso, 3)) }))
        fun jugado(j: Jugado): JsonArray { usados += j.local; usados += j.visita; return lista(j.dia, j.local, j.visita, j.gl, j.gv) }
        put("forma", JsonArray(listOf(p.local, p.visita).map { k -> JsonArray(e.jugados(k).sortedBy { it.dia }.takeLast(5).reversed().map(::jugado)) }))
        put("cruces", JsonArray(e.jugados(p.local).filter { it.local == p.visita || it.visita == p.visita }.sortedByDescending { it.dia }.take(5).map(::jugado)))
    }
}
