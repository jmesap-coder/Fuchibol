package com.fuchibol.app.vivo

import android.content.Context
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Partido
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.File

data class Jugador(val id: String, val nombre: String, val corto: String, val numero: String, val puesto: String)

/** El once confirmado de un equipo y su banco. */
data class Once(val formacion: String, val titulares: List<Jugador>, val banco: List<Jugador>) {
    /** Los titulares en las líneas del dibujo, del arquero al ataque y de izquierda a derecha. */
    val lineas: List<List<Jugador>> get() {
        val l = titulares.sortedBy { hondura(it.puesto) }; val f = formacion.split('-').mapNotNull { it.toIntOrNull() }
        val tam = if (f.sum() == l.size - 1) listOf(1) + f else l.groupBy { hondura(it.puesto).toInt() }.toSortedMap().values.map { it.size }
        var i = 0; return tam.map { n -> l.subList(i, i + n).sortedBy { lado(it.puesto) }.also { i += n } }
    }

    private fun hondura(p: String): Double = when (val b = p.substringBefore('-')) { "G" -> 0.0; "SW" -> .9; "CD", "LB", "RB" -> 1.0; "LWB", "RWB", "WB" -> 1.5; "DM" -> 2.0; "CM", "LM", "RM", "M" -> 3.0; "AM" -> 4.0; "CF" -> 5.0; "LF", "RF" -> 5.1; "F", "S" -> if (b == p) 5.5 else 5.4; else -> 3.0 }
    private fun lado(p: String) = if (p.endsWith("-L")) -1 else if (p.endsWith("-R")) 1 else when (p) { "LB", "LWB", "LM", "LF" -> -2; "RB", "RWB", "RM", "RF" -> 2; else -> 0 }
}

/** Probabilidades que salen de las cuotas de una casa, ya sin su margen: local, empate y visitante. */
data class Cuotas(val casa: String, val ahora: List<Double>, val abrio: List<Double>?)

/** Cuántas veces arrancó un jugador en los últimos partidos de liga de su equipo. */
data class Habitual(val id: String, val nombre: String, val veces: Int)
data class Costumbre(val partidos: Int, val jugadores: List<Habitual>) {
    /** Habitual es quien arrancó al menos en seis de cada diez. */
    val habituales get() = jugadores.filter { it.veces * 10 >= partidos * 6 }.take(11)
    fun ausentes(o: Once): List<Habitual> { val si = o.titulares.map { it.id }.toSet(); return habituales.filter { it.id !in si } }
}

object LectorOnces {
    /** Deja solo lo que usa la app de las alineaciones, que son la mitad de lo que manda la fuente. */
    fun recortar(o: JsonObject) = JsonArray(o["rosters"].lista().map { r -> buildJsonObject {
        val x = r.obj(); put("homeAway", x.s("homeAway")); put("formation", x.s("formation")); putJsonObject("team") { put("id", x?.get("team").obj().s("id")) }
        put("roster", JsonArray(x?.get("roster").lista().map { j -> buildJsonObject {
            val a = j.obj()?.get("athlete").obj(); put("starter", j.obj().b("starter")); put("jersey", j.obj().s("jersey")); putJsonObject("position") { put("abbreviation", j.obj()?.get("position").obj().s("abbreviation")) }
            putJsonObject("athlete") { put("id", a.s("id")); put("displayName", a.s("displayName")); put("lastName", a.s("lastName")) }
        } }))
    } })

    /** De las cuotas solo quedan los números. */
    fun recortarCuotas(o: JsonObject) = JsonArray(o["pickcenter"].lista().mapNotNull { it.obj() }.map { p -> buildJsonObject {
        p["provider"].obj()?.s("name")?.let { putJsonObject("provider") { put("name", it) } }; p["moneyline"]?.let { m -> put("moneyline", JsonObject(m.obj().orEmpty().filterKeys { it in setOf("home", "away", "draw") }.mapValues { (_, v) -> JsonObject(v.obj().orEmpty().mapValues { (_, w) -> buildJsonObject { put("odds", w.obj().s("odds")) } }) })) }
        for (k in listOf("homeTeamOdds", "drawOdds", "awayTeamOdds")) p[k].obj().s("moneyLine")?.let { v -> putJsonObject(k) { put("moneyLine", v) } }
    } })

    /** Onces por id de equipo en la fuente. Un equipo sin los once completos no cuenta. */
    fun onces(o: JsonObject): Map<String, Once> = o["rosters"].lista().mapNotNull { r ->
        val id = r.obj()?.get("team").obj().s("id") ?: return@mapNotNull null
        val l = r.obj()?.get("roster").lista().mapNotNull { j ->
            val a = j.obj()?.get("athlete").obj(); val n = a.s("displayName") ?: return@mapNotNull null
            j.obj().b("starter") to Jugador(a.s("id") ?: n, n, a.s("lastName")?.takeIf { it.isNotBlank() } ?: n, j.obj().s("jersey").orEmpty(), j.obj()?.get("position").obj().s("abbreviation").orEmpty())
        }
        val t = l.filter { it.first }.map { it.second }; if (t.size != 11) null else id to Once(r.obj().s("formation").orEmpty(), t, l.filter { !it.first }.map { it.second })
    }.toMap()

    /** De cuota americana a probabilidad, con el margen de la casa todavía adentro. */
    internal fun implicita(t: String?): Double? { if (t.equals("EVEN", true)) return .5; val x = t?.toDoubleOrNull() ?: return null; return if (x <= -100) -x / (100 - x) else if (x >= 100) 100 / (100 + x) else null }

    /** Reparte el margen en proporción. Si la suma no parece la de tres resultados, no sirve. */
    private fun limpiar(l: List<Double?>): List<Double>? { val p = l.filterNotNull(); val s = p.sum(); return if (p.size != 3 || s !in .98..1.4) null else p.map { it / s } }

    fun cuotas(o: JsonObject): Cuotas? = o["pickcenter"].lista().firstNotNullOfOrNull { x ->
        val p = x.obj() ?: return@firstNotNullOfOrNull null; val m = p["moneyline"].obj()
        val ahora = limpiar(listOf("homeTeamOdds", "drawOdds", "awayTeamOdds").map { implicita(p[it].obj().s("moneyLine")) }) ?: return@firstNotNullOfOrNull null
        Cuotas(p["provider"].obj().s("name") ?: "la casa", ahora, limpiar(listOf("home", "draw", "away").map { implicita(m?.get(it).obj()?.get("open").obj().s("odds")) }))
    }

    /** Partidos jugados de un equipo antes de [antes], del más reciente al más viejo. Los amistosos no cuentan. */
    fun anteriores(texto: String, antes: Long, n: Int): List<String> = Json.parseToJsonElement(texto).jsonObject["events"].lista().mapNotNull { x ->
        val o = x.obj(); val c = o?.get("competitions").lista().firstOrNull().obj(); val t = runCatching { java.time.OffsetDateTime.parse(o.s("date")).toEpochSecond() }.getOrNull() ?: return@mapNotNull null
        if (c?.get("status").obj()?.get("type").obj().s("state") != "post" || t >= antes || o?.get("league").obj().s("slug")?.contains("friendly") == true) null else t to o.s("id")!!
    }.sortedByDescending { it.first }.take(n).map { it.second }

    fun costumbre(onces: List<Once>): Costumbre? {
        if (onces.size < 4) return null
        val m = LinkedHashMap<String, Pair<String, Int>>(); for (o in onces) for (j in o.titulares) m[j.id] = j.nombre to (m[j.id]?.second ?: 0) + 1
        return Costumbre(onces.size, m.map { (k, v) -> Habitual(k, v.first, v.second) }.sortedByDescending { it.veces })
    }
}

/** Trae los onces de los últimos partidos de liga de un equipo. Cada partido se pide una sola vez y queda guardado. */
object Costumbres {
    private const val PARTIDOS = 8
    private val hechas = java.util.concurrent.ConcurrentHashMap<String, Costumbre>()
    @OptIn(ExperimentalCoroutinesApi::class) private val cola = Dispatchers.IO.limitedParallelism(4)

    suspend fun de(c: Context, e: Estado, clave: String, id: String, antes: Long): Costumbre? = hechas["$id>$antes"] ?: withContext(cola) {
        val liga = e.ligaDe(clave)?.let { Vivos.equivalencias(c).ruta(it.codigo) } ?: "all"
        val ids = LectorOnces.anteriores(Vivos.pedir("teams/$id/schedule", liga), antes, PARTIDOS)
        LectorOnces.costumbre(ids.map { p -> async { guardado(c, p)[id] } }.awaitAll().filterNotNull())?.also { hechas["$id>$antes"] = it }
    }

    private fun guardado(c: Context, partido: String): Map<String, Once> {
        val d = File(c.cacheDir, "onces"); val f = File(d, "$partido.json")
        fun leer(t: String) = LectorOnces.onces(Json.parseToJsonElement(t).jsonObject)
        if (f.exists()) runCatching { return leer(f.readText()) }
        val o = Json.parseToJsonElement(Vivos.pedir("summary?event=$partido")).jsonObject; val t = buildJsonObject { put("rosters", LectorOnces.recortar(o)) }.toString()
        runCatching { d.mkdirs(); d.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(300).forEach { it.delete() }; val y = File.createTempFile("o", ".tmp", d); y.writeText(t); y.renameTo(f) }
        return leer(t)
    }
}

/** Lo que decían las cuotas la última vez que se miró el partido sin alineaciones, para compararlo con lo de después. */
object Previas {
    private fun m(c: Context) = c.getSharedPreferences("previas", Context.MODE_PRIVATE)
    fun anotar(c: Context, k: String, q: Cuotas) = m(c).edit().apply { if (m(c).all.size > 150) clear(); putString(k, q.ahora.joinToString(",")) }.apply()
    fun de(c: Context, k: String): List<Double>? = m(c).getString(k, null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 3 }
}
