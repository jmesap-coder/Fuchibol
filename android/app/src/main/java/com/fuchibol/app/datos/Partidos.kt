package com.fuchibol.app.datos

import kotlinx.serialization.json.*
import java.text.Normalizer
import java.time.*
import com.fuchibol.app.motor.Torneo
import com.fuchibol.app.vivo.*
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
    /** Tiros totales y córners de local y visitante. */
    val remates: Pair<Int, Int>? = null,
    val corners: Pair<Int, Int>? = null,
    val aplazado: Boolean = false,
    /** Solo en copas internacionales. Los goles de [gl] y [gv] son los de los 90 minutos. */
    val copa: DeCopa? = null,
) {
    val jugado get() = gl != null && gv != null
    /** Identifica el cruce aunque lo reprogramen: liga, equipos y temporada (o fecha, en torneos cortos). */
    fun clave(temporada: Int) = if (copa != null) "$div|$local|$visita|#${copa.id}" else "$div|$local|$visita|${if (temporada == -1) dia else temporada}"
    fun fechaLocal(zona: ZoneId): LocalDate =
        if (inicio != null) Instant.ofEpochSecond(inicio).atZone(zona).toLocalDate() else LocalDate.ofEpochDay(dia.toLong())
    fun hora(zona: ZoneId): String? = inicio?.let { Instant.ofEpochSecond(it).atZone(zona).format(HORA) }
    override fun equals(other: Any?) = other is Partido && div == other.div && dia == other.dia && local == other.local && visita == other.visita && gl == other.gl && gv == other.gv
    override fun hashCode() = (div + dia + local + visita).hashCode()

    companion object { private val HORA = DateTimeFormatter.ofPattern("HH:mm") }
}

/** Lo propio de un partido de copa: su id en la fuente, la edición, la ronda, el grupo y cómo terminó si hubo alargue. */
class DeCopa(val id: String, val edicion: Int, val etapa: String, val grupo: String, val alargue: Pair<Int, Int>? = null, val penales: Pair<Int, Int>? = null) {
    /** 0 pasa el local, 2 el visitante, null si no se definió ahí. */
    val gana: Int? get() = (penales ?: alargue)?.let { (a, b) -> if (a > b) 0 else if (a < b) 2 else null }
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
        // las de Colombia traen además tiros al arco, tiros totales y córners
        fun par(i: Int) = c.getOrNull(i)?.toIntOrNull()?.let { a -> c.getOrNull(i + 1)?.toIntOrNull()?.let { a to it } }
        val tiros = par(7)
        Partido(c[0], f.toEpochDay().toInt(), instante(f, c[2], zonas[p]?.let(ZoneId::of)), "$p|${c[3]}", "$p|${c[4]}", c[5].toInt(), c[6].toInt(), tiros?.first, tiros?.second, par(9), par(11))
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
                fun par(a: String, b: String) = g(a)?.toDoubleOrNull()?.let { x -> g(b)?.toDoubleOrNull()?.let { x.toInt() to it.toInt() } }
                out += Partido(div, f.toEpochDay().toInt(), instante(f, g("Time"), londres), club(p, g("HomeTeam", "Home")!!), club(p, g("AwayTeam", "Away")!!),
                    g("FTHG", "HG")?.toDouble()?.toInt(), g("FTAG", "AG")?.toDouble()?.toInt(), g("HST")?.toDouble()?.toInt(), g("AST")?.toDouble()?.toInt(), par("HS", "AS"), par("HC", "AC"))
            }
        }
        return out
    }

    /** Un mes de una liga en los marcadores de ESPN: resultados y también los partidos por jugar. */
    fun espn(texto: String, div: String, ids: Map<String, String>): List<Partido> {
        val raiz = Json.parseToJsonElement(texto).jsonObject; val cuentas = cuentas(raiz)
        return LectorVivo.lista(raiz).mapNotNull { x -> espn(x, div, ids, if (x.terminado) CUENTAS.map { par(cuentas[x.id], it) } else listOf(null, null, null)) }
    }

    private fun espn(x: EnVivo, div: String, ids: Map<String, String>, n: List<Pair<Int, Int>?>): Partido? {
        // un recién ascendido que la app no conoce entra con el nombre de la fuente
        val a = ids[x.local.id] ?: "${pais(div)}|${x.local.nombre}"; val b = ids[x.visita.id] ?: "${pais(div)}|${x.visita.nombre}"
        if (x.estado == "post" && !x.terminado) return null
        val dia = Instant.ofEpochSecond(x.inicio).atZone(ZoneId.of(zonas.getValue(pais(div)))).toLocalDate().toEpochDay().toInt()
        return Partido(div, dia, x.inicio, a, b, x.local.goles.takeIf { x.terminado }, x.visita.goles.takeIf { x.terminado }, n[0]?.first, n[0]?.second, n[1], n[2])
    }

    /** Un mes de una liga resumido por [resumirLiga]: los terminados, con goles, tiros al arco, tiros totales y córners, y los que ya tienen hora confirmada. */
    fun liga(resumen: String, div: String, ids: Map<String, String>): List<Partido> = resumen.lineSequence().filter { it.isNotEmpty() }.mapNotNull { l ->
        runCatching {
            val c = l.split('\t'); val s = c[0].toLong(); fun n(i: Int) = c.getOrNull(i)?.toIntOrNull()
            // solo en las ligas donde se probó que mejoran el pronóstico: las que publica football-data.co.uk y las de [Fuentes.TIROS_DE_ESPN]
            fun par(i: Int) = if (div in Fuentes.PRINCIPALES || div in Fuentes.TIROS_DE_ESPN) n(i)?.let { a -> n(i + 1)?.let { a to it } } else null
            val tiros = par(5)
            Partido(div, Instant.ofEpochSecond(s).atZone(zonas[pais(div)]?.let(ZoneId::of) ?: londres).toLocalDate().toEpochDay().toInt(), s, ids.getValue(c[1]), ids.getValue(c[2]),
                n(3), n(4), tiros?.first, tiros?.second, par(7), par(9))
        }.getOrNull()
    }.toList()

    /** Un mes de una copa, ya resumido por [resumirCopa]. El marcador que cuenta para el modelo es el de los 90 minutos. */
    fun copa(resumen: String, copa: String, ids: Map<String, String>): List<Partido> = resumen.lineSequence().filter { it.isNotEmpty() }.mapNotNull { l ->
        runCatching {
            val c = l.split('\t'); val t = c[4].toLong(); val final = c[11].takeIf { it.isNotEmpty() }?.split(':')
            // a partido único, si hubo alargue los 90 minutos terminaron iguales aunque la fuente no traiga los minutos de los goles
            var gl = c[9].toIntOrNull(); var gv = c[10].toIntOrNull()
            if (final != null && gl != null && gv != null && copa in NACIONALES && !Torneo.idaYVuelta(copa, c[2])) { gl = minOf(gl, gv); gv = gl }
            Partido(copa, Math.floorDiv(t, 86400L).toInt(), t, ids[c[5]] ?: "x${c[5]}|${c[6]}", ids[c[7]] ?: "x${c[7]}|${c[8]}", gl, gv,
                copa = DeCopa(c[0], c[1].toInt(), c[2], c[3], final?.get(0)?.let(::par), final?.getOrNull(1)?.let(::par)))
        }.getOrNull()
    }.toList()

    private fun par(s: String) = s.split('-').let { it[0].toInt() to it[1].toInt() }

    /** copas.tsv: id, copa, edición, etapa, grupo, inicio, local, visita, goles a los 90, marcador final si hubo alargue o penales, fuerzas. */
    fun copasSemilla(texto: String): List<Pair<Partido, Pair<Int?, Int?>>> = texto.lineSequence().filter { it.isNotEmpty() }.map { l ->
        val c = l.split('\t'); val t = c[5].toLong()
        val final = c[10].takeIf { it.isNotEmpty() }?.split(':')
        Partido(c[1], Math.floorDiv(t, 86400L).toInt(), t, c[6], c[7], c[8].toIntOrNull(), c[9].toIntOrNull(),
            copa = DeCopa(c[0], c[2].toInt(), c[3], c[4], final?.get(0)?.let(::par), final?.getOrNull(1)?.let(::par))) to (c[11].toIntOrNull() to c[12].toIntOrNull())
    }.toList()

    private fun club(p: String, n: String) = "$p|$n".let { RENOMBRADOS[it] ?: it }

    /**
     * Los finales que se vieron en vivo. En una liga cuenta solo si terminó en 90 minutos; en una copa completa el partido ya conocido
     * ([copas], por id), porque la ronda y el grupo no vienen con el marcador.
     */
    fun finales(texto: String, ids: Map<String, String>, ligas: Map<String, String>, copas: Map<String, Partido>): List<Partido> = texto.lineSequence().filter { it.isNotEmpty() }.mapNotNull { l ->
        runCatching {
            val c = l.split('\t'); val t = c[2].toLong(); val gl = c[5].toInt(); val gv = c[6].toInt(); val div = ligas[c[1]]
            if (div != null) {
                if (c[7].isNotEmpty()) return@runCatching null
                val dia = Instant.ofEpochSecond(t).atZone(zonas[pais(div)]?.let(ZoneId::of) ?: londres).toLocalDate().toEpochDay().toInt()
                Partido(div, dia, t, ids.getValue(c[3]), ids.getValue(c[4]), gl, gv)
            } else copas[c[0]]?.let { p -> conFinal(p, gl, gv, c[7]) }
        }.getOrNull()
    }.toList()

    private fun conFinal(p: Partido, gl: Int, gv: Int, final: String): Partido {
        val k = p.copa!!; val f = final.takeIf { it.isNotEmpty() }?.split(':'); val unico = f != null && p.div in NACIONALES && !Torneo.idaYVuelta(p.div, k.etapa)
        return p.copy(gl = if (unico) minOf(gl, gv) else gl, gv = if (unico) minOf(gl, gv) else gv, copa = DeCopa(k.id, k.edicion, k.etapa, k.grupo, f?.get(0)?.let(::par), f?.getOrNull(1)?.let(::par)))
    }

    companion object {
        /** Goles a los 90 minutos y, si hubo alargue o penales, cómo terminó. */
        fun noventa(x: EnVivo): Triple<Int, Int, String> {
            var a = x.local.goles; var b = x.visita.goles; val largo = x.detalle == "STATUS_FINAL_AET" || x.detalle == "STATUS_FINAL_PEN"
            if (largo) for (s in x.sucesos) if (s.seg > 5400 && s.tipo in GOLES) { if (s.lado == 0) a-- else if (s.lado == 1) b-- }
            return Triple(maxOf(a, 0), maxOf(b, 0), if (largo) "${x.local.goles}-${x.visita.goles}" + (if (x.detalle == "STATUS_FINAL_PEN") ":${x.local.penales ?: 0}-${x.visita.penales ?: 0}" else "") else "")
        }

        /**
         * Los marcadores de una copa en la fuente pesan cien veces más que lo que usa la app. Se resumen al bajarlos para que abrir la app
         * no sea más lento cada mes: id, edición, etapa, grupo, inicio, id y nombre de cada equipo, goles a los 90 y final con alargue o penales.
         */
        fun resumirCopa(texto: String): String {
            val raiz = Json.parseToJsonElement(texto).jsonObject
            val datos = raiz.getValue("events").jsonArray.associate { e ->
                val o = e.jsonObject; val s = o["season"]?.jsonObject
                val nota = (o["competitions"]?.jsonArray?.firstOrNull()?.jsonObject?.get("altGameNote") as? JsonPrimitive)?.contentOrNull.orEmpty()
                o["id"]!!.jsonPrimitive.content to listOf(s?.get("year")?.jsonPrimitive?.contentOrNull ?: "0", s?.get("slug")?.jsonPrimitive?.contentOrNull.orEmpty(), GRUPO.find(nota)?.value ?: nota.substringAfterLast(", ", ""))
            }
            return LectorVivo.lista(raiz).mapNotNull { x ->
                if ("TBD" in x.local.nombre || "TBD" in x.visita.nombre || (x.estado == "post" && !x.terminado)) return@mapNotNull null
                val (a, b, final) = noventa(x)
                (listOf(x.id) + (datos[x.id] ?: return@mapNotNull null) + listOf(x.inicio, x.local.id, x.local.nombre, x.visita.id, x.visita.nombre, if (x.terminado) a else "", if (x.terminado) b else "", final)).joinToString("\t")
            }.joinToString("\n")
        }
        /**
         * De una lista de la fuente deja los partidos terminados (inicio, equipos, goles, tiros al arco, tiros totales y córners) y los que faltan por jugar con hora
         * definitiva (inicio y equipos): las horas provisionales vienen marcadas.
         */
        fun resumirLiga(texto: String): String {
            val raiz = Json.parseToJsonElement(texto).jsonObject
            val datos = raiz.getValue("events").jsonArray.map { it.jsonObject }
            val firmes = datos.filter { o -> (o["competitions"].lista().firstOrNull().obj()?.get("timeValid") as? JsonPrimitive)?.booleanOrNull == true }.mapNotNull { it.s("id") }.toSet()
            val cuentas = cuentas(raiz)
            return LectorVivo.lista(raiz).mapNotNull { x ->
                if (x.detalle == "STATUS_FULL_TIME") {
                    listOf(x.inicio, x.local.id, x.visita.id, x.local.goles, x.visita.goles) + CUENTAS.flatMap { k -> par(cuentas[x.id], k)?.toList() ?: listOf("", "") }
                } else if (x.id in firmes && x.estado == "pre" && x.detalle == "STATUS_SCHEDULED") listOf(x.inicio, x.local.id, x.visita.id) else null
            }.joinToString("\n") { it.joinToString("\t") }
        }
        private val CUENTAS = listOf("shotsOnTarget", "totalShots", "wonCorners")
        /** Estadísticas de cada partido de una lista de la fuente: id, lado, nombre. */
        private fun cuentas(raiz: JsonObject): Map<String?, Map<String?, Map<String?, Int?>>> = raiz["events"].lista().mapNotNull { it.obj() }.associate { o ->
            o.s("id") to o["competitions"].lista().firstOrNull().obj()?.get("competitors").lista().mapNotNull { it.obj() }.associate { b ->
                b.s("homeAway") to b["statistics"].lista().mapNotNull { it.obj() }.associate { it.s("name") to it.s("displayValue")?.toIntOrNull() } }
        }
        /** Donde no los cuentan, vienen los dos en cero. */
        private fun par(c: Map<String?, Map<String?, Int?>>?, k: String): Pair<Int, Int>? { val a = c?.get("home")?.get(k); val b = c?.get("away")?.get(k); return if (a != null && b != null && a + b > 0) a to b else null }
        private val NACIONALES = Fuentes.NACIONALES.map { it.second }.toSet() + Fuentes.SUPERCOPAS.map { it.second }
        private val GRUPO = Regex("Group [A-L]$")
        private val GOLES = setOf(Tipo.GOL, Tipo.GOL_PENAL, Tipo.AUTOGOL)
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

/**
 * Pone día y hora confirmados a los partidos por jugar, y agrega los que el calendario no traía. No toca los ya jugados.
 * Donde el mismo cruce se repite en el año, es el mismo partido si las fechas distan menos de diez días.
 */
fun conHoras(l: List<Partido>, horas: List<Partido>, hoy: Int, temporada: (Partido) -> Int): List<Partido> {
    if (horas.isEmpty()) return l
    val porCruce = l.withIndex().groupBy { (_, p) -> Triple(p.div, p.local, p.visita) }; val out = l.toMutableList(); val vistos = HashSet<Partido>()
    for (h in horas) {
        if (h.dia < hoy - 1 || !vistos.add(h)) continue
        val t = temporada(h); val mismos = porCruce[Triple(h.div, h.local, h.visita)].orEmpty().filter { (_, p) -> if (t != -1) temporada(p) == t else kotlin.math.abs(p.dia - h.dia) < 10 }
        if (mismos.any { it.value.jugado }) continue
        val q = mismos.minByOrNull { kotlin.math.abs(it.value.dia - h.dia) }
        if (q == null) out += h else out[q.index] = q.value.copy(dia = h.dia, inicio = h.inicio, aplazado = false)
    }
    return out.sortedWith(compareBy({ it.dia }, { it.inicio ?: 0L }, { it.div }))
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
            // el marcador llegó primero de una fuente sin tiros, y otra los tiene
            p.div in Fuentes.TIROS_DE_ESPN && q.jugado && q.tirosL == null && q.remates == null && q.corners == null && p.gl == q.gl && p.gv == q.gv ->
                q.copy(inicio = q.inicio ?: p.inicio.takeIf { p.dia == q.dia }, tirosL = p.tirosL, tirosV = p.tirosV, remates = p.remates, corners = p.corners)
            !q.jugado && p.jugado -> p.copy(inicio = p.inicio ?: q.inicio.takeIf { q.dia == p.dia })
            q.inicio == null && p.dia == q.dia -> q.copy(inicio = p.inicio)
            else -> q
        }
    }
    return mapa.values.sortedWith(compareBy({ it.dia }, { it.inicio ?: 0L }, { it.div }))
}
