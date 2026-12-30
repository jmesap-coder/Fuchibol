package com.fuchibol.app.datos

import kotlinx.serialization.json.*
import java.text.Normalizer
import java.time.*
import com.fuchibol.app.vivo.LectorVivo
import java.time.format.DateTimeFormatter

/** Un partido de clubes: jugado (con marcador) o por jugar. */
data class Partido(
    val div: String,
    val dia: Int,
    /** Instante de inicio en segundos, o null si la fuente no da hora. */
    val inicio: Long?,
    val local: String,
    val visita: String,
    val gl: Int? = null,
    val gv: Int? = null,
    val tirosL: Int? = null,
    val tirosV: Int? = null,
    val mercado: DoubleArray? = null,
    val aplazado: Boolean = false,
) {
    val jugado get() = gl != null && gv != null
    /** Identifica el cruce aunque lo reprogramen: liga, equipos y temporada (o fecha, en torneos cortos). */
    fun clave(temporada: Int) = "$div|$local|$visita|${if (temporada == -1) dia else temporada}"
    fun fechaLocal(zona: ZoneId): LocalDate =
        if (inicio != null) Instant.ofEpochSecond(inicio).atZone(zona).toLocalDate() else LocalDate.ofEpochDay(dia.toLong())
    fun hora(zona: ZoneId): String? = inicio?.let { Instant.ofEpochSecond(it).atZone(zona).format(HORA) }
    override fun equals(other: Any?) = other is Partido && div == other.div && dia == other.dia && local == other.local && visita == other.visita && gl == other.gl && gv == other.gv
    override fun hashCode() = (div + dia + local + visita).hashCode()

    companion object { private val HORA = DateTimeFormatter.ofPattern("HH:mm") }
}

/** Partido ya jugado, para fichas y cara a cara. comp: división o torneo. */
class Jugado(val comp: String, val dia: Int, val local: String, val visita: String, val gl: Int, val gv: Int, val eloL: Int, val eloV: Int)

fun normal(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

/** Lectores de los formatos que publican las fuentes. Una fila dañada se salta; nunca tumba el archivo entero. */
class Lector(private val pais: (String) -> String, private val conocidos: (String) -> Collection<String>, alias: Map<String, String>) {
    private val alias = HashMap(alias)
    private val zonas = mapOf(
        "ENG" to "Europe/London", "SCO" to "Europe/London", "ESP" to "Europe/Madrid", "ITA" to "Europe/Rome", "GER" to "Europe/Berlin",
        "FRA" to "Europe/Paris", "NED" to "Europe/Amsterdam", "POR" to "Europe/Lisbon", "BRA" to "America/Sao_Paulo",
        "ARG" to "America/Argentina/Buenos_Aires", "COL" to "America/Bogota",
    )
    private val vieja = Regex(""",\d\d/\d\d/(201\d|202[0-3]),""")
    private val londres = ZoneId.of("Europe/London")

    private fun instante(f: LocalDate, hora: String?, z: ZoneId?): Long? {
        val t = hora?.trim()?.take(5)?.split(':')?.mapNotNull { it.toIntOrNull() } ?: return null
        if (t.size != 2 || z == null) return null
        return runCatching { f.atTime(t[0], t[1]).atZone(z).toEpochSecond() }.getOrNull()
    }

    private val sobra = Regex("\\b(fc|cf|afc|sc|ac|as|cd|ca|ec|ud|sv|club|de|do|da|the)\\b|[^a-z0-9 ]")

    /** Nombre de otra fuente -> clave del modelo. Si es un equipo nuevo, conserva su nombre. */
    private fun clave(pais: String, nombre: String): String = alias.getOrPut("$pais|$nombre") {
        val q = normal(nombre).replace(sobra, " ").split(' ').filter { it.isNotBlank() }.joinToString(" ")
        conocidos(pais).firstOrNull { normal(it.substringAfter('|')).replace(sobra, " ").split(' ').filter { x -> x.isNotBlank() }.joinToString(" ") == q }
            ?: "$pais|$nombre"
    }

    fun openfootball(texto: String, div: String): List<Partido> {
        val p = pais(div)
        return Json.parseToJsonElement(texto).jsonObject.getValue("matches").jsonArray.mapNotNull { e ->
            runCatching {
                val m = e.jsonObject; val s = m["score"]
                val ft = when (s) { is JsonObject -> s["ft"]?.jsonArray; is JsonArray -> s; else -> null }
                val aplazado = ft == null && m["status"] != null
                val f = LocalDate.parse(m.getValue("date").jsonPrimitive.content)
                val l = m.getValue("team1").jsonPrimitive.content; val v = m.getValue("team2").jsonPrimitive.content
                if (l == "N.N." || v == "N.N.") return@runCatching null
                Partido(div, f.toEpochDay().toInt(), instante(f, m["time"]?.jsonPrimitive?.contentOrNull, zonas[p]?.let(ZoneId::of)),
                    clave(p, l), clave(p, v), ft?.get(0)?.jsonPrimitive?.int, ft?.get(1)?.jsonPrimitive?.int, aplazado = aplazado)
            }.getOrNull()
        }
    }

    fun semilla(texto: String): List<Partido> = texto.lineSequence().filter { it.isNotBlank() }.map { l ->
        val c = l.split('\t'); val f = LocalDate.parse(c[1]); val p = pais(c[0])
        Partido(c[0], f.toEpochDay().toInt(), instante(f, c[2], zonas[p]?.let(ZoneId::of)), "$p|${c[3]}", "$p|${c[4]}", c[5].toInt(), c[6].toInt())
    }.toList()

    /**
     * Los formatos de football-data.co.uk: liga principal, liga "extra" y próximos partidos. Las horas son de Londres.
     * También su copia diaria en datahub, que no trae la división (se pasa en [division]) y escribe la fecha al revés.
     */
    fun footballData(texto: String, division: String? = null): List<Partido> {
        val lineas = texto.removePrefix("\uFEFF").removePrefix("ï»¿").lineSequence().filter { it.isNotBlank() }.iterator()
        if (!lineas.hasNext()) return emptyList()
        val cab = csv(lineas.next()).withIndex().associate { it.value.trim() to it.index }
        require("Date" in cab && ("HomeTeam" in cab || "Home" in cab)) { "formato desconocido" }
        val out = ArrayList<Partido>()
        while (lineas.hasNext()) {
            val linea = lineas.next()
            // los archivos de ligas pequeñas empiezan en 2012, y todo eso ya está dentro del modelo
            if (vieja.containsMatchIn(linea)) continue
            val c = csv(linea)
            fun g(vararg k: String) = k.firstNotNullOfOrNull { n -> cab[n]?.let { c.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() } }
            runCatching {
                val div = division ?: g("Div") ?: EXTRA.getValue(g("Country")!!)
                val f = g("Date")!!.let { if ('-' in it) it.split('-').reversed().joinToString("/") else it }.split('/').map { it.toInt() }.let { (d, m, a) -> LocalDate.of(if (a < 100) 2000 + a else a, m, d) }
                val p = pais(div)
                fun cuota(vararg k: String) = g(*k)?.toDoubleOrNull()?.takeIf { it > 1 }
                val o = listOf(cuota("B365H", "B365CH", "AvgH", "AvgCH", "PSCH"), cuota("B365D", "B365CD", "AvgD", "AvgCD", "PSCD"),
                    cuota("B365A", "B365CA", "AvgA", "AvgCA", "PSCA"))
                val mk = if (o.all { it != null }) { val inv = o.map { 1 / it!! }; val s = inv.sum(); DoubleArray(3) { inv[it] / s } } else null
                out += Partido(div, f.toEpochDay().toInt(), instante(f, g("Time"), londres), club(p, g("HomeTeam", "Home")!!), club(p, g("AwayTeam", "Away")!!),
                    g("FTHG", "HG")?.toDouble()?.toInt(), g("FTAG", "AG")?.toDouble()?.toInt(), g("HST")?.toDouble()?.toInt(), g("AST")?.toDouble()?.toInt(), mk)
            }
        }
        return out
    }

    /** Un mes de una liga en los marcadores de ESPN: resultados y también los partidos por jugar. */
    fun espn(texto: String, div: String, ids: Map<String, String>): List<Partido> = LectorVivo.lista(texto).mapNotNull { x ->
        // un recién ascendido que la app no conoce entra con el nombre de la fuente
        val a = ids[x.local.id] ?: "${pais(div)}|${x.local.nombre}"; val b = ids[x.visita.id] ?: "${pais(div)}|${x.visita.nombre}"
        if (x.estado == "post" && !x.terminado) return@mapNotNull null
        val dia = Instant.ofEpochSecond(x.inicio).atZone(ZoneId.of(zonas.getValue(pais(div)))).toLocalDate().toEpochDay().toInt()
        Partido(div, dia, x.inicio, a, b, x.local.goles.takeIf { x.terminado }, x.visita.goles.takeIf { x.terminado })
    }

    private fun club(p: String, n: String) = "$p|$n".let { RENOMBRADOS[it] ?: it }

    companion object {
        /** Equipos que football-data.co.uk cambió de nombre después de entrenar el modelo. */
        private val RENOMBRADOS = mapOf("MEX|Tigres UANL" to "MEX|U.A.N.L.- Tigres", "MEX|UNAM Pumas" to "MEX|U.N.A.M.- Pumas", "ROU|Dinamo Bucuresti" to "ROU|Din. Bucuresti")
        val EXTRA = mapOf("Argentina" to "ARG", "Brazil" to "BRA", "Austria" to "AUT", "China" to "CHN", "Denmark" to "DEN", "Finland" to "FIN",
            "Ireland" to "IRL", "Japan" to "JAP", "Mexico" to "MEX", "Norway" to "NOR", "Poland" to "POL", "Romania" to "ROM", "Russia" to "RUS",
            "Switzerland" to "SUI", "Sweden" to "SWE", "USA" to "USA")

        fun csv(l: String): List<String> {
            if ('"' !in l) return l.split(',')
            val out = ArrayList<String>(); val sb = StringBuilder(); var q = false
            for (ch in l) when { ch == '"' -> q = !q; ch == ',' && !q -> { out += sb.toString(); sb.clear() }; else -> sb.append(ch) }
            out += sb.toString(); return out
        }
    }
}

/** Une varias fuentes. Van de mayor a menor prioridad: gana la primera que traiga el marcador, y se conserva la hora que alguna conozca. */
fun unir(fuentes: List<List<Partido>>, temporada: (Partido) -> Int): List<Partido> {
    val mapa = LinkedHashMap<String, Partido>()
    for (f in fuentes) for (p in f) {
        val t = temporada(p)
        // en torneos cortos el mismo cruce se repite en el año: solo es el mismo partido si las fechas casi coinciden
        val k = if (t != -1) p.clave(t) else (p.dia - 3..p.dia + 3).map { p.clave(-1).substringBeforeLast('|') + "|" + it }.firstOrNull { it in mapa } ?: p.clave(t)
        val q = mapa[k]
        mapa[k] = when {
            q == null -> p
            !q.jugado && p.jugado -> p.copy(inicio = p.inicio ?: q.inicio.takeIf { q.dia == p.dia })
            q.inicio == null && p.dia == q.dia -> q.copy(inicio = p.inicio)
            else -> q
        }
    }
    return mapa.values.sortedWith(compareBy({ it.dia }, { it.inicio ?: 0L }, { it.div }))
}
